# Piggy 3DS "일반 실행" 엔진: Azahar 코어 + Piggy 전용 경량 JNI 글루.
# scripts/build-azahar.sh 가 Azahar 안드로이드 jni CMakeLists 끝에 이 디렉터리를 붙여 빌드한다.
set(AZ_JNI ${CMAKE_SOURCE_DIR}/src/android/app/src/main/jni)

add_library(piggyaz SHARED
    piggy_az.cpp
    ${AZ_JNI}/android_common/android_common.cpp
    ${AZ_JNI}/config.cpp
    ${AZ_JNI}/emu_window/emu_window.cpp
    ${AZ_JNI}/input_manager.cpp
    ${AZ_JNI}/ndk_motion.cpp
    ${AZ_JNI}/performance_hint.cpp
)
target_include_directories(piggyaz PRIVATE ${AZ_JNI}/.. ${AZ_JNI})
target_link_libraries(piggyaz PRIVATE audio_core citra_common citra_core input_common network)
target_link_libraries(piggyaz PRIVATE android inih log)
if (ENABLE_OPENGL)
    target_sources(piggyaz PRIVATE ${AZ_JNI}/emu_window/emu_window_gl.cpp)
    target_link_libraries(piggyaz PRIVATE EGL glad)
endif()
if (ENABLE_VULKAN)
    target_sources(piggyaz PRIVATE ${AZ_JNI}/emu_window/emu_window_vk.cpp)
    target_link_libraries(piggyaz PRIVATE adrenotools)
endif()
# 아드레노용 RF 코어로 빌드할 때(scripts/build-azahar.sh AZ_VARIANT=rf)
if (PIGGY_RF)
    target_compile_definitions(piggyaz PRIVATE PIGGY_RF)
endif()
