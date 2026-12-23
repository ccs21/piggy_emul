// Piggy 3DS "일반 실행" 엔진 글루.
// Azahar 안드로이드 프론트엔드(src/android/app/src/main/jni/native.cpp)에서 필요한 부분만 남긴 경량판.
// Copyright 2019-2026 Citra Emulator Project / Azahar Emulator Project
// Copyright 2026 Piggy Emul
// Licensed under GPLv3 or any later version. Refer to the LICENSE file included.
//
// 빠진 것: 넷플레이, 카메라, 치트, CIA 설치/압축, 아미보, 세이브스테이트 UI, 플레이타임, 미 선택기/키보드 애플릿(기본 애플릿 사용).

#include <vector>
#include <atomic>
#include <condition_variable>
#include <mutex>
#include <thread>
#include <dlfcn.h>

#include <android/log.h>
#include <android/native_window_jni.h>
#include <vulkan/vulkan_core.h>

#include "audio_core/dsp_interface.h"
#include "common/android_utils.h"
#include "common/arch.h"
#include "common/dynamic_library.h"
#include "common/file_util.h"
#ifdef PIGGY_RF
#include "common/checked.h"
#endif
#include "common/logging/backend.h"
#include "common/logging/log.h"
#include "common/scope_exit.h"
#include "common/settings.h"
#include "core/cheats/cheats.h"
#include "core/cheats/gateway_cheat.h"
#include "core/core.h"
#include "core/hle/service/am/am.h"
#include "core/hle/service/cfg/cfg.h"
#include "core/hle/service/nfc/nfc.h"
#include "core/hle/service/sm/sm.h"
#include "network/network.h"
#include "core/hw/aes/key.h"
#include "common/string_util.h"
#include "core/frontend/applets/default_applets.h"
#include "core/frontend/applets/mii_selector.h"
#include "core/frontend/applets/swkbd.h"
#include "core/hle/applets/mii_selector.h"
#include "core/loader/loader.h"
#include "core/movie.h"
#include "core/savestate.h"
#include "jni/android_common/android_common.h"
#include "jni/config.h"
#include "jni/input_manager.h"
#include "jni/ndk_motion.h"
#include <android/sensor.h>
#include <cmath>
#include "common/vector_math.h"
#include "video_core/gpu.h"
#include "video_core/renderer_base.h"

#ifdef ENABLE_OPENGL
#include "jni/emu_window/emu_window_gl.h"
#endif
#ifdef ENABLE_VULKAN
#include "jni/emu_window/emu_window_vk.h"
#if CITRA_ARCH(arm64)
#include <adrenotools/driver.h>
#endif
#endif

#define JNI_FN(name) Java_com_piggyemul_n3ds_az_AzNative_##name

// Piggy: 앱 설정의 본체 언어·사용자 이름(게임을 켤 때 CFG 세이브에 넣는다). -1/빈 값이면 그대로.
static int s_language = -1;
static std::u16string s_username;
static jmethodID s_on_cia{};

namespace {

JavaVM* s_vm{};
jclass s_class{};
jmethodID s_on_exit{};
jmethodID s_on_progress{};

ANativeWindow* s_surface{};
ANativeWindow* s_secondary_surface{};

std::shared_ptr<Common::DynamicLibrary> vulkan_library{};
std::unique_ptr<EmuWindow_Android> window;
std::unique_ptr<EmuWindow_Android> secondary_window;

std::atomic<bool> stop_run{true};
std::atomic<bool> pause_emulation{false};

std::mutex paused_mutex;
std::mutex running_mutex;
std::condition_variable running_cv;
std::recursive_mutex surface_mutex;
std::condition_variable_any surface_cv;

std::jthread present_thread;

JNIEnv* Env() {
    thread_local struct Owned {
        Owned() {
            status = s_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
            if (status == JNI_EDETACHED)
                s_vm->AttachCurrentThread(&env, nullptr);
        }
        ~Owned() {
            if (status == JNI_EDETACHED)
                s_vm->DetachCurrentThread();
        }
        int status{};
        JNIEnv* env{};
    } owned;
    return owned.env;
}

// ── 게임이 부르는 본체 글자 입력 창·Mii 선택: 앱(AzNative)의 창을 띄우고 답이 올 때까지 기다린다 ──
jmethodID s_keyboard{};
jmethodID s_mii{};

jobjectArray Strings(JNIEnv* env, const std::vector<std::string>& list) {
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray array = env->NewObjectArray(static_cast<jsize>(list.size()), string_class, nullptr);
    for (std::size_t i = 0; i < list.size(); ++i)
        env->SetObjectArrayElement(array, static_cast<jsize>(i), ToJString(env, list[i]));
    return array;
}

class PiggyKeyboard final : public Frontend::SoftwareKeyboard {
public:
    void Execute(const Frontend::KeyboardConfig& config_) override {
        SoftwareKeyboard::Execute(config_);
        JNIEnv* env = Env();
        std::string error;
        std::string text;
        for (int tries = 0; tries < 20; ++tries) {
            // 답: "<버튼 번호>\n<글자>"
            const auto answer = reinterpret_cast<jstring>(env->CallStaticObjectMethod(
                s_class, s_keyboard, static_cast<jint>(config.button_config),
                static_cast<jint>(config.type == Frontend::KeyboardType::NumPad ? config.max_digits : config.max_text_length),
                static_cast<jboolean>(config.multiline_mode),
                static_cast<jboolean>(config.type == Frontend::KeyboardType::NumPad),
                ToJString(env, config.hint_text), Strings(env, config.button_text),
                ToJString(env, text), ToJString(env, error)));
            const std::string reply = answer ? GetJString(env, answer) : std::string("0\n");
            const auto cut = reply.find('\n');
            const u8 button = static_cast<u8>(std::atoi(reply.substr(0, cut).c_str()));
            text = cut == std::string::npos ? std::string() : reply.substr(cut + 1);
            // 취소(확인이 아닌 버튼)는 글자 검사 없이
            const bool ok_button = config.button_config == Frontend::ButtonConfig::None ||
                                   button == static_cast<u8>(config.button_config);
            const auto result = ok_button ? ValidateInput(text) : Frontend::ValidationError::None;
            if (result == Frontend::ValidationError::None) {
                Finalize(text, button);
                return;
            }
            error = Message(result);
        }
        Finalize(text, 0);
    }

    void ShowError(const std::string& message) override {
        LOG_ERROR(Frontend, "swkbd: {}", message);
    }

private:
    static std::string Message(Frontend::ValidationError e) {
        using E = Frontend::ValidationError;
        switch (e) {
        case E::MaxDigitsExceeded: return "숫자를 너무 많이 넣었어요.";
        case E::AtSignNotAllowed: return "@ 는 쓸 수 없어요.";
        case E::PercentNotAllowed: return "% 는 쓸 수 없어요.";
        case E::BackslashNotAllowed: return "\\ 는 쓸 수 없어요.";
        case E::ProfanityNotAllowed: return "쓸 수 없는 말이 들어 있어요.";
        case E::FixedLengthRequired: return "정해진 글자 수를 모두 채워 주세요.";
        case E::MaxLengthExceeded: return "글자가 너무 길어요.";
        case E::BlankInputNotAllowed:
        case E::EmptyInputNotAllowed: return "비워 둘 수 없어요.";
        default: return "이 글자는 쓸 수 없어요.";
        }
    }
};

// ── 자이로·가속도 ──
// 게임이 센서 값을 읽을 때만 기기 센서를 켜고, 2초 동안 읽지 않으면 끈다(안 쓰는 게임은 센서를 전혀 안 씀).
// 값 읽기·켜기는 에뮬 스레드(게임이 읽는 곳), 끄기는 켜져 있는 동안만 사는 감시 스레드.
std::atomic<bool> s_mic_allowed{false};

class PiggyMotion final : public Input::MotionDevice {
    using Vec3f = Common::Vec3<float>;
    mutable std::mutex lock;
    mutable ASensorManager* manager{};
    mutable ASensorEventQueue* queue{};
    mutable bool on = false;
    mutable std::atomic<s64> last{0};
    mutable std::thread watch;
    mutable Vec3f accel{}, rot{};

    static s64 Now() {
        return std::chrono::duration_cast<std::chrono::milliseconds>(
                   std::chrono::steady_clock::now().time_since_epoch()).count();
    }

    static Vec3f Axes(Vec3f in) {
        // Azahar ndk_motion.cpp와 같은 변환: 기기 세로 기준 → 3DS 축, 화면 회전(0~3) 반영
        Vec3f out;
        out.y = in.z;
        switch (InputManager::screen_rotation.load()) {
        case 1: out.x = in.y; out.z = in.x; break;
        case 2: out.x = in.x; out.z = -in.y; break;
        case 3: out.x = -in.y; out.z = -in.x; break;
        default: out.x = -in.x; out.z = in.y; break;
        }
        return out;
    }

    void Enable() const {
        if (!queue) {
            manager = ASensorManager_getInstanceForPackage("com.piggyemul.n3ds");
            ALooper* looper = ALooper_prepare(ALOOPER_PREPARE_ALLOW_NON_CALLBACKS);
            if (!manager || !looper) return;
            queue = ASensorManager_createEventQueue(manager, looper, 0, nullptr, nullptr);
            if (!queue) return;
        }
        for (int type : {ASENSOR_TYPE_ACCELEROMETER, ASENSOR_TYPE_GYROSCOPE}) {
            if (ASensorRef sensor = ASensorManager_getDefaultSensor(manager, type)) {
                ASensorEventQueue_registerSensor(queue, sensor, std::max(ASensor_getMinDelay(sensor), 10000), 0);
            }
        }
        on = true;
        if (watch.joinable()) watch.join();
        watch = std::thread([this] {
            while (true) {
                std::this_thread::sleep_for(std::chrono::milliseconds(500));
                std::lock_guard guard{lock};
                if (!on) return;
                if (Now() - last.load() > 2000) {
                    DisableLocked();
                    return;
                }
            }
        });
    }

    void DisableLocked() const {
        if (!on || !queue) return;
        for (int type : {ASENSOR_TYPE_ACCELEROMETER, ASENSOR_TYPE_GYROSCOPE}) {
            if (ASensorRef sensor = ASensorManager_getDefaultSensor(manager, type)) {
                ASensorEventQueue_disableSensor(queue, sensor);
            }
        }
        on = false;
    }

public:
    ~PiggyMotion() override {
        {
            std::lock_guard guard{lock};
            DisableLocked();
        }
        if (watch.joinable()) watch.join();
        if (queue) ASensorManager_destroyEventQueue(manager, queue);
    }

    std::tuple<Vec3f, Vec3f> GetStatus() const override {
        std::lock_guard guard{lock};
        last = Now();
        if (!on) Enable();
        if (queue) {
            ALooper_pollOnce(0, nullptr, nullptr, nullptr);
            ASensorEvent event{};
            while (ASensorEventQueue_getEvents(queue, &event, 1) > 0) {
                if (event.type == ASENSOR_TYPE_ACCELEROMETER) {
                    // m/s² → g, 방향 반대(Azahar와 같음)
                    accel = Axes(Vec3f(event.vector.x, event.vector.y, event.vector.z)) / -ASENSOR_STANDARD_GRAVITY;
                } else if (event.type == ASENSOR_TYPE_GYROSCOPE) {
                    rot = Axes(Vec3f(event.vector.x, event.vector.y, event.vector.z)) * 180.0f / static_cast<float>(M_PI);
                }
            }
        }
        return {accel, rot};
    }
};

// ── 와이파이 통신(Azahar 방, 리컴파일 엔진·Azahar와 같은 방식) ──
// Network::Init은 소켓·스레드를 만들지 않는다(방에 들어갈 때만 생김). 로컬 통신 서비스가 부팅 때 붙어야 해서 게임 켜기 전에 부른다.
jmethodID s_net_event{};
std::atomic<int> s_net_error{-1};
Network::RoomMember::CallbackHandle<Network::RoomMember::Error> s_net_on_error;
Network::RoomMember::CallbackHandle<Network::StatusMessageEntry> s_net_on_status;
Network::RoomMember::CallbackHandle<Network::RoomMember::State> s_net_on_state;

void NetEvent(int type, const std::string& text) {
    if (!s_net_event) return;
    JNIEnv* env = Env();
    jstring s = ToJString(env, text);
    env->CallStaticVoidMethod(s_class, s_net_event, static_cast<jint>(type), s);
    env->DeleteLocalRef(s);
}

void NetInit() {
    if (!Network::Init()) return;
    auto member = Network::GetRoomMember().lock();
    if (!member) return;
    s_net_on_error = member->BindOnError([](const Network::RoomMember::Error& error) {
        s_net_error = static_cast<int>(error);
        // 들어간 뒤 끊김·강퇴만 알린다(참가 실패는 netJoin 결과로)
        if (error == Network::RoomMember::Error::LostConnection) NetEvent(3, "");
        if (error == Network::RoomMember::Error::HostKicked) NetEvent(4, "");
    });
    s_net_on_status = member->BindOnStatusMessageReceived([](const Network::StatusMessageEntry& m) {
        if (m.type == Network::IdMemberJoin) NetEvent(1, m.nickname);
        else if (m.type == Network::IdMemberLeave || m.type == Network::IdMemberKicked || m.type == Network::IdMemberBanned) NetEvent(2, m.nickname);
    });
}

/// 참가 결과: 0 성공, 100+오류 번호(RoomMember::Error), 4 시간 초과
int NetWaitJoined(Network::RoomMember& member) {
    for (int i = 0; i < 40; i++) {
        std::this_thread::sleep_for(std::chrono::milliseconds(100));
        const auto state = member.GetState();
        if (state == Network::RoomMember::State::Joined || state == Network::RoomMember::State::Moderator) return 0;
        if (s_net_error.load() >= 0) return 100 + s_net_error.load();
    }
    return 4;
}

class PiggyMotionFactory final : public Input::Factory<Input::MotionDevice> {
public:
    std::unique_ptr<Input::MotionDevice> Create(const Common::ParamPackage&) override {
        return std::make_unique<PiggyMotion>();
    }
};

class PiggyMiiSelector final : public Frontend::MiiSelector {
public:
    void Setup(const Frontend::MiiSelectorConfig& config_) override {
        MiiSelector::Setup(config_);
        JNIEnv* env = Env();
        const auto miis = Frontend::LoadMiis();
        std::vector<std::string> names;
        for (const auto& mii : miis) names.push_back(Common::UTF16BufferToUTF8(mii.mii_name));
        // 답: -1 = 취소, 0 = 기본 Mii, 1.. = 본체 Mii
        const int index = env->CallStaticIntMethod(s_class, s_mii, static_cast<jboolean>(config.enable_cancel_button),
                                                   ToJString(env, config.title), Strings(env, names),
                                                   static_cast<jint>(config.initially_selected_mii_index));
        if (index < 0 && config.enable_cancel_button) {
            Finalize(1, Mii::MiiData{});
            return;
        }
        const std::size_t pick = index <= 0 || static_cast<std::size_t>(index) > miis.size() ? 0 : static_cast<std::size_t>(index);
        Finalize(0, pick == 0 ? HLE::Applets::MiiSelector::GetStandardMiiResult().selected_mii_data : miis[pick - 1]);
    }
};

void Progress(VideoCore::LoadCallbackStage stage, int value, int max, const std::string&) {
    Env()->CallStaticVoidMethod(s_class, s_on_progress, static_cast<jint>(stage),
                                static_cast<jint>(value), static_cast<jint>(max));
}

void PresentLoop(std::stop_token stop_token) {
    Common::SetCurrentThreadName("GLPresent");
    while (!stop_token.stop_requested()) {
        if (!window->WaitForFrame(std::chrono::milliseconds(100))) {
            continue;
        }
        std::scoped_lock lock(surface_mutex);
        if (stop_run || pause_emulation) {
            continue;
        }
        window->TryPresenting();
        if (secondary_window) {
            secondary_window->TryPresenting();
        }
    }
    window->DonePresenting();
    if (secondary_window) {
        secondary_window->DonePresenting();
    }
}

void TryShutdown() {
    if (present_thread.joinable()) {
        present_thread.request_stop();
        present_thread.join();
    }
    std::scoped_lock surface_lock(surface_mutex);
    if (!window) {
        return;
    }
    window->DoneCurrent();
    if (secondary_window) {
        secondary_window->DoneCurrent();
    }
    Core::System& system{Core::System::GetInstance()};
    system.Shutdown();
    window.reset();
    secondary_window.reset();
    InputManager::Shutdown();
}

// Vulkan으로 실제 GPU가 잡히는지 미리 본다. 0개면(드라이버 훅 실패, 구형 드라이버 등) 크래시 대신
// 시스템 드라이버로 다시 시도하고, 그래도 없으면 OpenGL ES로 바꾼다.
#if defined(ENABLE_VULKAN)
uint32_t CountVulkanDevices(PFN_vkGetInstanceProcAddr get_proc) {
    if (!get_proc) {
        return 0;
    }
    auto create = reinterpret_cast<PFN_vkCreateInstance>(get_proc(nullptr, "vkCreateInstance"));
    if (!create) {
        return 0;
    }
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "Piggy";
    app.apiVersion = VK_API_VERSION_1_1;
    VkInstanceCreateInfo info{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    info.pApplicationInfo = &app;
    VkInstance instance{};
    VkResult r = create(&info, nullptr, &instance);
    if (r != VK_SUCCESS) {
        __android_log_print(ANDROID_LOG_ERROR, "PiggyAz", "vkCreateInstance(1.1) failed: %d", r);
        app.apiVersion = VK_API_VERSION_1_0;
        if (create(&info, nullptr, &instance) != VK_SUCCESS) {
            return 0;
        }
    }
    auto enumerate = reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(
        get_proc(instance, "vkEnumeratePhysicalDevices"));
    auto destroy = reinterpret_cast<PFN_vkDestroyInstance>(get_proc(instance, "vkDestroyInstance"));
    uint32_t count = 0;
    if (enumerate) {
        r = enumerate(instance, &count, nullptr);
        __android_log_print(ANDROID_LOG_ERROR, "PiggyAz", "vkEnumeratePhysicalDevices: %d, %u devices",
                            r, count);
        // 코어는 Vulkan 1.1 이상이 필요하다: 1.0만 알리는 장치(예: 일부 Turnip 빌드)는 못 쓰는 것으로 센다
        auto props = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(
            get_proc(instance, "vkGetPhysicalDeviceProperties"));
        if (count > 0 && props) {
            std::vector<VkPhysicalDevice> devices(count);
            uint32_t n = count;
            enumerate(instance, &n, devices.data());
            uint32_t usable = 0;
            for (uint32_t i = 0; i < n; i++) {
                VkPhysicalDeviceProperties p{};
                props(devices[i], &p);
                __android_log_print(ANDROID_LOG_ERROR, "PiggyAz", "device %u: %s api %u.%u", i, p.deviceName,
                                    VK_VERSION_MAJOR(p.apiVersion), VK_VERSION_MINOR(p.apiVersion));
                if (p.apiVersion >= VK_API_VERSION_1_1) usable++;
            }
            count = usable;
        }
    }
    if (destroy) {
        destroy(instance, nullptr);
    }
    return count;
}
#endif

void EnsureWorkingRenderer() {
#if defined(ENABLE_VULKAN)
    if (Settings::values.graphics_api.GetValue() != Settings::GraphicsAPI::Vulkan) {
        return;
    }
    if (vulkan_library && vulkan_library->IsLoaded() &&
        CountVulkanDevices(vulkan_library->GetSymbol<PFN_vkGetInstanceProcAddr>(
            "vkGetInstanceProcAddr")) > 0) {
        return;
    }
    __android_log_print(ANDROID_LOG_ERROR, "PiggyAz", "no Vulkan GPU via driver hook, trying system libvulkan");
    void* system = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (system && CountVulkanDevices(reinterpret_cast<PFN_vkGetInstanceProcAddr>(
                      dlsym(system, "vkGetInstanceProcAddr"))) > 0) {
        vulkan_library = std::make_shared<Common::DynamicLibrary>(system);
        return;
    }
    __android_log_print(ANDROID_LOG_ERROR, "PiggyAz", "no Vulkan GPU at all, using OpenGL ES");
    Settings::values.graphics_api = Settings::GraphicsAPI::OpenGL;
#endif
}

Core::System::ResultStatus Run(const std::string& filepath) {
#ifdef PIGGY_RF
    Common::Checked::SetRole(Common::Checked::Role::Emulation);
#endif
    std::scoped_lock lock(running_mutex);
    LOG_INFO(Frontend, "Piggy (Azahar core) starting: {}", filepath);

    Core::System& system{Core::System::GetInstance()};
    std::unique_lock<std::recursive_mutex> surface_lock(surface_mutex);

    // 두 번째 화면은 있으면 쓰고(최대 2초 대기), 첫 화면은 반드시 기다린다.
    surface_cv.wait_for(surface_lock, std::chrono::seconds(2),
                        [] { return s_secondary_surface != nullptr; });
    surface_cv.wait(surface_lock, [] { return s_surface != nullptr; });

    system.RegisterOnInitCallback([](bool init_start) {
        if (init_start) {
            surface_mutex.lock();
            if (!s_surface) {
                std::unique_lock<std::recursive_mutex> wait_lock(surface_mutex, std::adopt_lock);
                surface_cv.wait(wait_lock, [] { return s_surface != nullptr; });
                wait_lock.release();
            }
        } else {
            surface_mutex.unlock();
        }
    });

    u64 program_id{};
    FileUtil::SetCurrentRomPath(filepath);
    auto app_loader = Loader::GetLoader(filepath);
    if (app_loader) {
        app_loader->ReadProgramId(program_id);
        system.RegisterAppLoaderEarly(app_loader);
    }

    Config game_config(program_id);
    EnsureWorkingRenderer();
    system.ApplySettings();
    Settings::LogSettings();

    bool opengl_windows = false;
    switch (Settings::GetWorkingGraphicsAPI()) {
#ifdef ENABLE_VULKAN
    case Settings::GraphicsAPI::Vulkan:
        window = std::make_unique<EmuWindow_Android_Vulkan>(s_surface, vulkan_library, false);
        secondary_window = std::make_unique<EmuWindow_Android_Vulkan>(s_secondary_surface,
                                                                      vulkan_library, true);
        break;
#endif
    default: {
#ifdef ENABLE_OPENGL
        window = std::make_unique<EmuWindow_Android_OpenGL>(system, s_surface, false);
        opengl_windows = true;
        EGLContext* shared_context = window->GetEGLContext();
        secondary_window = std::make_unique<EmuWindow_Android_OpenGL>(
            system, s_secondary_surface, true, shared_context);
#endif
        break;
    }
    }

    Frontend::RegisterDefaultApplets(system);
    system.RegisterSoftwareKeyboard(std::make_shared<PiggyKeyboard>());
    system.RegisterMiiSelector(std::make_shared<PiggyMiiSelector>());
    InputManager::Init();
    // 기본 센서 장치(켜자마자 센서를 계속 켜 둠) 대신 게임이 읽을 때만 켜는 장치
    Input::UnregisterFactory<Input::MotionDevice>("motion_emu");
    Input::RegisterFactory<Input::MotionDevice>("motion_emu", std::make_shared<PiggyMotionFactory>());
    // 마이크: 권한이 없으면 무음 입력. 마이크는 게임이 녹음을 시작할 때만 열린다(코어 기본 동작).
    system.RegisterMicPermissionCheck([] { return s_mic_allowed.load(); });
    NetInit();
    window->MakeCurrent();

    const auto load_result = system.Load(*window, filepath, secondary_window.get());
    surface_lock.unlock();
    if (load_result != Core::System::ResultStatus::Success) {
        return load_result;
    }

    // Piggy: 본체 언어·사용자 이름 (게임 코드가 돌기 전에)
    if (auto cfg = Service::CFG::GetModule(system); cfg && (s_language >= 0 || !s_username.empty())) {
        if (s_language >= 0) {
            cfg->SetSystemLanguage(static_cast<Service::CFG::SystemLanguage>(s_language));
        }
        if (!s_username.empty()) {
            cfg->SetUsername(s_username);
        }
        cfg->UpdateConfigNANDSavegame();
    }

    stop_run = false;
    pause_emulation = false;

    Progress(VideoCore::LoadCallbackStage::Prepare, 0, 0, "");
    system.GPU().ApplyPerProgramSettings(program_id);
    system.GPU().Renderer().Rasterizer()->LoadDefaultDiskResources(stop_run, &Progress);
    Progress(VideoCore::LoadCallbackStage::Complete, 0, 0, "");

    SCOPE_EXIT({ TryShutdown(); });

    if (opengl_windows) {
        present_thread = std::jthread(PresentLoop);
    }
    system.RegisterCoreLoopThreadId();

    while (!stop_run) {
        if (!pause_emulation) {
            const auto result = system.RunLoop();
            if (result == Core::System::ResultStatus::Success) {
                continue;
            }
            if (result == Core::System::ResultStatus::ShutdownRequested) {
                return result;
            }
            LOG_CRITICAL(Frontend, "Core error {}: {}", static_cast<int>(result),
                         system.GetStatusDetails());
            return result;
        }
#ifdef PIGGY_RF
        {
            // 멈춘 동안 소리가 새지 않게 (RF 코어엔 SetOutputPaused가 없음)
            const float volume = Settings::values.volume.GetValue();
            SCOPE_EXIT({ Settings::values.volume = volume; });
            Settings::values.volume = 0;
            std::unique_lock pause_lock{paused_mutex};
            running_cv.wait(pause_lock, [] { return !pause_emulation || stop_run; });
        }
#else
        system.DSP().SetOutputPaused(true);
        {
            std::unique_lock pause_lock{paused_mutex};
            running_cv.wait(pause_lock, [] { return !pause_emulation || stop_run; });
        }
        system.DSP().SetOutputPaused(false);
#endif
        window->PollEvents();
    }
    return Core::System::ResultStatus::Success;
}

void SetSurface(JNIEnv* env, jobject surf, bool secondary) {
    std::scoped_lock lock(surface_mutex);
    ANativeWindow*& slot = secondary ? s_secondary_surface : s_surface;
    auto& win = secondary ? secondary_window : window;
    if (slot) {
        if (!surf && win) {
            win->OnSurfaceChanged(nullptr);
        }
        ANativeWindow_release(slot);
        slot = nullptr;
    }
    if (!surf) {
        return;
    }
    slot = ANativeWindow_fromSurface(env, surf);
    if (!slot) {
        return;
    }
    surface_cv.notify_all();
    bool notify = win && win->OnSurfaceChanged(slot);
    auto& system = Core::System::GetInstance();
    if (notify && system.IsPoweredOn()) {
        system.GPU().Renderer().NotifySurfaceChanged(secondary);
    }
}

} // namespace

extern "C" {

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*) {
    s_vm = vm;
    JNIEnv* env;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK)
        return JNI_ERR;
    jclass cls = env->FindClass("com/piggyemul/n3ds/az/AzNative");
    s_class = reinterpret_cast<jclass>(env->NewGlobalRef(cls));
    s_on_exit = env->GetStaticMethodID(s_class, "onExit", "(I)V");
    s_on_progress = env->GetStaticMethodID(s_class, "onProgress", "(III)V");
    s_on_cia = env->GetStaticMethodID(s_class, "onCiaProgress", "(JJ)V");
    s_keyboard = env->GetStaticMethodID(s_class, "keyboard",
        "(IIZZLjava/lang/String;[Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;");
    s_mii = env->GetStaticMethodID(s_class, "miiSelect", "(ZLjava/lang/String;[Ljava/lang/String;I)I");
    s_net_event = env->GetStaticMethodID(s_class, "netEvent", "(ILjava/lang/String;)V");
    // 파일 입출력 콜백(사용자 폴더, 빌드 종류 등)은 같은 클래스의 정적 메서드로 받는다.
    AndroidUtils::InitJNI(env, s_class);
    return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL JNI_FN(init)(JNIEnv*, jclass) {
    Common::Log::Initialize();
    Common::Log::Start();
    Config{};
#ifdef PIGGY_RF
    // RF 코어는 세이브스테이트 형식이 달라서 기존 코어 것과 섞이지 않게 따로 둔다.
    const std::string states = FileUtil::GetUserPath(FileUtil::UserPath::UserDir) + "states-rf/";
    FileUtil::CreateFullPath(states);
    FileUtil::UpdateUserPath(FileUtil::UserPath::StatesDir, states);
#endif
}

JNIEXPORT void JNICALL JNI_FN(setTextureDirs)(JNIEnv* env, jclass, jstring dump, jstring load) {
    FileUtil::UpdateUserPath(FileUtil::UserPath::DumpDir, GetJString(env, dump));
    FileUtil::UpdateUserPath(FileUtil::UserPath::LoadDir, GetJString(env, load));
}

JNIEXPORT void JNICALL JNI_FN(setMicAllowed)(JNIEnv*, jclass, jboolean allowed) {
    s_mic_allowed = allowed;
}

// 화면 회전(Surface.ROTATION_0~270): 센서 축을 3DS 축으로 바꿀 때 쓴다.
JNIEXPORT void JNICALL JNI_FN(setRotation)(JNIEnv*, jclass, jint rotation) {
    InputManager::screen_rotation = rotation & 3;
}

// 방 만들기: 이 기기에 방을 열고 바로 들어간다. 0 성공, 2 이미 방에 있음, 3 방을 못 엶(포트 사용 중 등), 그 외 참가 결과.
JNIEXPORT jint JNICALL JNI_FN(netCreate)(JNIEnv* env, jclass, jint port, jstring name, jstring password,
                                          jint max_players, jstring nickname, jstring game, jlong game_id) {
    auto member = Network::GetRoomMember().lock();
    auto room = Network::GetRoom().lock();
    if (!member || !room) return 1;
    if (member->IsConnected() || member->GetState() == Network::RoomMember::State::Joining) return 2;
    const std::string pass = GetJString(env, password);
    const std::string nick = GetJString(env, nickname);
    if (!room->Create(GetJString(env, name), "", "", static_cast<u16>(port), pass,
                      static_cast<u32>(std::clamp(max_players, 2, 16)), nick, GetJString(env, game),
                      static_cast<u64>(game_id), std::make_unique<Network::VerifyUser::NullBackend>(), {})) {
        return 3;
    }
    s_net_error = -1;
    member->Join(nick, Service::CFG::GetConsoleIdHash(Core::System::GetInstance()), "127.0.0.1",
                 static_cast<u16>(port), 0, Network::NoPreferredMac, pass);
    const int result = NetWaitJoined(*member);
    if (result != 0) {
        member->Leave();
        room->Destroy();
    }
    return result;
}

JNIEXPORT jint JNICALL JNI_FN(netJoin)(JNIEnv* env, jclass, jstring address, jint port, jstring nickname, jstring password) {
    auto member = Network::GetRoomMember().lock();
    if (!member) return 1;
    if (member->IsConnected() || member->GetState() == Network::RoomMember::State::Joining) return 2;
    s_net_error = -1;
    const std::string host = GetJString(env, address);
    member->Join(GetJString(env, nickname), Service::CFG::GetConsoleIdHash(Core::System::GetInstance()),
                 host.c_str(), static_cast<u16>(port), 0, Network::NoPreferredMac, GetJString(env, password));
    const int result = NetWaitJoined(*member);
    if (result != 0 && member->IsConnected()) member->Leave();
    return result;
}

/// 방에서 나가기. 내가 연 방이면 방도 닫는다(스레드·소켓 모두 정리).
JNIEXPORT void JNICALL JNI_FN(netLeave)(JNIEnv*, jclass) {
    if (auto member = Network::GetRoomMember().lock()) {
        if (member->IsConnected()) member->Leave();
    }
    if (auto room = Network::GetRoom().lock()) {
        if (room->GetState() == Network::Room::State::Open) room->Destroy();
    }
}

/// 0 방 밖, 1 들어가는 중, 2 참가 중, 3 내가 연 방
JNIEXPORT jint JNICALL JNI_FN(netState)(JNIEnv*, jclass) {
    auto member = Network::GetRoomMember().lock();
    if (!member) return 0;
    auto room = Network::GetRoom().lock();
    if (room && room->GetState() == Network::Room::State::Open && member->IsConnected()) return 3;
    switch (member->GetState()) {
    case Network::RoomMember::State::Joining: return 1;
    case Network::RoomMember::State::Joined:
    case Network::RoomMember::State::Moderator: return 2;
    default: return 0;
    }
}

/// 방 사람들: "닉네임\t게임 이름"
JNIEXPORT jobjectArray JNICALL JNI_FN(netMembers)(JNIEnv* env, jclass) {
    std::vector<std::string> rows;
    if (auto member = Network::GetRoomMember().lock()) {
        if (member->IsConnected()) {
            for (const auto& m : member->GetMemberInformation()) rows.push_back(m.nickname + "\t" + m.game_info.name);
        }
    }
    jobjectArray out = env->NewObjectArray(static_cast<jsize>(rows.size()), env->FindClass("java/lang/String"), nullptr);
    for (jsize i = 0; i < static_cast<jsize>(rows.size()); i++) {
        jstring s = ToJString(env, rows[i]);
        env->SetObjectArrayElement(out, i, s);
        env->DeleteLocalRef(s);
    }
    return out;
}

// amiibo: 게임이 amiibo를 찾는 중일 때만 올라간다(아니면 false).
JNIEXPORT jboolean JNICALL JNI_FN(loadAmiibo)(JNIEnv* env, jclass, jstring path) {
    auto& system = Core::System::GetInstance();
    if (!system.IsPoweredOn()) {
        return false;
    }
    auto nfc = system.ServiceManager().GetService<Service::NFC::Module::Interface>("nfc:u");
    return nfc != nullptr && nfc->LoadAmiibo(GetJString(env, path));
}

JNIEXPORT void JNICALL JNI_FN(removeAmiibo)(JNIEnv*, jclass) {
    auto& system = Core::System::GetInstance();
    if (!system.IsPoweredOn()) {
        return;
    }
    if (auto nfc = system.ServiceManager().GetService<Service::NFC::Module::Interface>("nfc:u")) {
        nfc->RemoveAmiibo();
    }
}

// 치트: 리컴파일 엔진과 같은 폴더(files/cheats/<TID>.txt, Citra 형식)를 쓴다.
JNIEXPORT void JNICALL JNI_FN(setCheatsDir)(JNIEnv* env, jclass, jstring dir) {
    FileUtil::UpdateUserPath(FileUtil::UserPath::CheatsDir, GetJString(env, dir));
}

// 게임 중 치트 파일이 바뀌면 목록을 다시 읽는다(코어의 LoadCheatFile은 같은 게임이면 건너뜀).
JNIEXPORT void JNICALL JNI_FN(reloadCheats)(JNIEnv* env, jclass, jstring path) {
    auto& system = Core::System::GetInstance();
    if (!system.IsPoweredOn()) {
        return;
    }
    auto& cheats = system.CheatEngine();
    auto list = Cheats::GatewayCheat::LoadFile(GetJString(env, path));
    for (std::size_t n = cheats.GetCheats().size(); n > 0; --n) {
        cheats.RemoveCheat(n - 1);
    }
    for (auto& cheat : list) {
        cheats.AddCheat(std::move(cheat));
    }
}

JNIEXPORT jboolean JNICALL JNI_FN(initializeGpuDriver)(JNIEnv* env, jclass, jstring hook_lib_dir,
                                                   jstring custom_driver_dir,
                                                   jstring custom_driver_name) {
#if defined(ENABLE_VULKAN) && CITRA_ARCH(arm64)
    const std::string hook = GetJString(env, hook_lib_dir);
    const std::string dir = GetJString(env, custom_driver_dir);
    const std::string name = GetJString(env, custom_driver_name);
    void* handle{};
    if (!name.empty()) {
        handle = adrenotools_open_libvulkan(RTLD_NOW, ADRENOTOOLS_DRIVER_CUSTOM, nullptr,
                                            hook.c_str(), dir.c_str(), name.c_str(), nullptr,
                                            nullptr);
        if (!handle) {
            __android_log_print(ANDROID_LOG_ERROR, "PiggyAz", "custom driver %s failed: %s",
                                name.c_str(), dlerror());
        }
    }
    const bool custom = handle != nullptr;
    if (!handle) {
        handle = adrenotools_open_libvulkan(RTLD_NOW, 0, nullptr, hook.c_str(), nullptr, nullptr,
                                            nullptr, nullptr);
    }
    // 릴리스 기기 로그는 Error만 남는 경우가 있어 드라이버 결과는 Error 레벨로 남긴다.
    __android_log_print(ANDROID_LOG_ERROR, "PiggyAz", "GPU driver: %s (handle %p)",
                        custom ? name.c_str() : "system", handle);
    vulkan_library = std::make_shared<Common::DynamicLibrary>(handle);
    return custom ? JNI_TRUE : JNI_FALSE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jboolean JNICALL JNI_FN(supportsCustomDriver)(JNIEnv*, jclass) {
#if defined(ENABLE_VULKAN) && CITRA_ARCH(arm64)
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT void JNICALL JNI_FN(surfaceChanged)(JNIEnv* env, jclass, jobject surf) {
    SetSurface(env, surf, false);
}

JNIEXPORT void JNICALL JNI_FN(secondarySurfaceChanged)(JNIEnv* env, jclass, jobject surf) {
    SetSurface(env, surf, true);
}

JNIEXPORT void JNICALL JNI_FN(updateLayout)(JNIEnv*, jclass, jint layout, jboolean portrait) {
    Settings::values.layout_option = static_cast<Settings::LayoutOption>(layout);
    auto& system = Core::System::GetInstance();
    if (system.IsPoweredOn()) {
        system.GPU().Renderer().UpdateCurrentFramebufferLayout(portrait);
    }
}

// 단축키: 위아래 화면 바꾸기, 빨리 감기(속도 제한 없음)
JNIEXPORT void JNICALL JNI_FN(swapScreens)(JNIEnv*, jclass, jboolean swap, jboolean portrait) {
    Settings::values.swap_screen = swap;
    auto& system = Core::System::GetInstance();
    if (system.IsPoweredOn()) {
        system.GPU().Renderer().UpdateCurrentFramebufferLayout(portrait);
    }
}

JNIEXPORT void JNICALL JNI_FN(fastForward)(JNIEnv*, jclass, jboolean on) {
    Settings::is_temporary_frame_limit = on;
    Settings::temporary_frame_limit = 0;
}

JNIEXPORT void JNICALL JNI_FN(run)(JNIEnv* env, jclass, jstring j_path) {
    const std::string path = GetJString(env, j_path);
    if (!stop_run) {
        stop_run = true;
        running_cv.notify_all();
    }
    const auto result = Run(path);
    env->CallStaticVoidMethod(s_class, s_on_exit, static_cast<jint>(result));
}

JNIEXPORT void JNICALL JNI_FN(pause)(JNIEnv*, jclass, jboolean paused) {
    pause_emulation = paused;
    running_cv.notify_all();
}

JNIEXPORT void JNICALL JNI_FN(stop)(JNIEnv*, jclass) {
    if (stop_run.exchange(true)) {
        return;
    }
    pause_emulation = false;
    if (window) {
        window->StopPresenting();
    }
    if (secondary_window) {
        secondary_window->StopPresenting();
    }
    running_cv.notify_all();
}

JNIEXPORT void JNICALL JNI_FN(reloadSettings)(JNIEnv*, jclass) {
    Core::System& system{Core::System::GetInstance()};
    u64 program_id{};
    if (system.IsPoweredOn()) {
        system.GetAppLoader().ReadProgramId(program_id);
    }
    Config cfg(program_id);
    system.ApplySettings();
}

JNIEXPORT jboolean JNICALL JNI_FN(button)(JNIEnv*, jclass, jint button, jboolean pressed) {
    if (!InputManager::ButtonHandler()) {
        return JNI_FALSE;
    }
    return pressed ? InputManager::ButtonHandler()->PressKey(button)
                   : InputManager::ButtonHandler()->ReleaseKey(button);
}

JNIEXPORT jboolean JNICALL JNI_FN(stick)(JNIEnv*, jclass, jint axis, jfloat x, jfloat y) {
    if (!InputManager::AnalogHandler()) {
        return JNI_FALSE;
    }
    x = std::clamp(x, -1.f, 1.f);
    y = std::clamp(-y, -1.f, 1.f);
    float r = x * x + y * y;
    if (r > 1.0f) {
        r = std::sqrt(r);
        x /= r;
        y /= r;
    }
    return InputManager::AnalogHandler()->MoveJoystick(axis, x, y);
}

JNIEXPORT jboolean JNICALL JNI_FN(touch)(JNIEnv*, jclass, jboolean secondary, jfloat x, jfloat y,
                                         jint action) {
    std::scoped_lock lock(surface_mutex);
    auto& win = secondary ? secondary_window : window;
    if (!win) {
        return JNI_FALSE;
    }
    const int ix = static_cast<int>(x + 0.5f);
    const int iy = static_cast<int>(y + 0.5f);
    if (action == 2) {
        win->OnTouchMoved(ix, iy);
        return JNI_TRUE;
    }
    return win->OnTouchEvent(ix, iy, action == 0);
}

JNIEXPORT jdoubleArray JNICALL JNI_FN(perfStats)(JNIEnv* env, jclass) {
    auto& core = Core::System::GetInstance();
    jdoubleArray out = env->NewDoubleArray(3);
    if (core.IsPoweredOn()) {
        auto r = core.GetAndResetPerfStats();
        double s[3] = {r.system_fps, r.game_fps, r.emulation_speed};
        env->SetDoubleArrayRegion(out, 0, 3, s);
    }
    return out;
}

// 게임 리셋: 에뮬 스레드가 다음 프레임에 처리한다.
JNIEXPORT void JNICALL JNI_FN(reset)(JNIEnv*, jclass) {
    Core::System::GetInstance().RequestReset();
}

// ---- 세이브스테이트 (슬롯 1~N). 실제 저장/불러오기는 에뮬 스레드가 다음 프레임에 처리한다. ----
JNIEXPORT void JNICALL JNI_FN(saveState)(JNIEnv*, jclass, jint slot) {
    Core::System::GetInstance().SendSignal(Core::System::Signal::Save, static_cast<u32>(slot));
}

JNIEXPORT void JNICALL JNI_FN(loadState)(JNIEnv*, jclass, jint slot) {
    Core::System::GetInstance().SendSignal(Core::System::Signal::Load, static_cast<u32>(slot));
}

/** 슬롯 1..count 각각 저장 시각(유닉스 초), 비어 있으면 0. */
JNIEXPORT jlongArray JNICALL JNI_FN(saveStateTimes)(JNIEnv* env, jclass, jint count) {
    jlongArray out = env->NewLongArray(count);
    auto& system = Core::System::GetInstance();
    if (!system.IsPoweredOn()) {
        return out;
    }
    u64 title_id{};
    if (system.GetAppLoader().ReadProgramId(title_id) != Loader::ResultStatus::Success) {
        return out;
    }
    std::vector<jlong> times(count, 0);
    for (const auto& info : Core::ListSaveStates(title_id, system.Movie().GetCurrentMovieID())) {
        if (info.slot >= 1 && info.slot <= static_cast<u32>(count)) {
            times[info.slot - 1] = static_cast<jlong>(info.time);
        }
    }
    env->SetLongArrayRegion(out, 0, count, times.data());
    return out;
}

JNIEXPORT void JNICALL JNI_FN(setSystemInfo)(JNIEnv* env, jclass, jint language, jstring name) {
    s_language = language;
    s_username = Common::UTF8ToUTF16(GetJString(env, name)).substr(0, 10);
}

/** CIA(업데이트·DLC·게임) 설치. 돌려주는 값은 Service::AM::InstallStatus. */
JNIEXPORT jint JNICALL JNI_FN(installCia)(JNIEnv* env, jclass, jstring j_path) {
    const std::string path = GetJString(env, j_path);
    HW::AES::InitKeys();
    const auto result = Service::AM::InstallCIA(path, [env](std::size_t done, std::size_t total) {
        env->CallStaticVoidMethod(s_class, s_on_cia, static_cast<jlong>(done), static_cast<jlong>(total));
    });
    return static_cast<jint>(result);
}

} // extern "C"
