#!/bin/bash
# scripts/build-native.sh: 엔진(engine/ = 포켓네이티브 서브모듈)을 안드로이드용으로 빌드해
# app/build/native(.so)와 app/build/native-assets(게임 프로필, 리컴파일러용 LLVM)에 둔다.
# 필요: Rust(aarch64-linux-android 타깃), Android NDK r27c (ANDROID_NDK_HOME).
# LLVM_ZIP: engine/kit/build-llvm.sh android 가 만든 llvm-18.1.8-android.zip (기기에서 리컴파일할 때 씀).
set -euo pipefail
repo="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_NDK_HOME:?ANDROID_NDK_HOME에 NDK 경로}"
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$bin/aarch64-linux-android30-clang"
export CC_aarch64_linux_android="$bin/aarch64-linux-android30-clang"
export AR_aarch64_linux_android="$bin/llvm-ar"
target="${CARGO_TARGET_DIR:-$repo/engine/target}"
# Piggy 쪽 엔진 수정(patches/engine-*.patch)을 서브모듈에 얹는다. 이미 얹혀 있으면 건너뜀.
for p in "$repo"/patches/engine-*.patch; do
    [ -f "$p" ] || continue
    if git -C "$repo/engine" apply --check "$p" 2>/dev/null; then
        git -C "$repo/engine" apply "$p"
    elif ! git -C "$repo/engine" apply --reverse --check "$p" 2>/dev/null; then
        echo "패치를 얹을 수 없음: $p" >&2; exit 1
    fi
done
(cd "$repo/engine" && cargo build --release --target aarch64-linux-android -p pocket-native-android)
out="$repo/app/build/native/arm64-v8a"
assets="$repo/app/build/native-assets"
mkdir -p "$out"
rm -rf "$assets/titles" "$assets/llvm-18.1.8-android.zip" "$assets/llvm.sha256" && mkdir -p "$assets"
"$bin/llvm-strip" -o "$out/libpocketnative.so" "$target/aarch64-linux-android/release/libpocketnative.so"
cp -r "$repo/engine/titles" "$assets/"
# 엔진 0.7의 Vulkan 렌더러가 Turnip을 쓰도록: 앱에 든 Turnip과 adrenotools 훅을 엔진이 찾는 자리에
rm -rf "$assets/drivers" "$assets/adrenotools" && mkdir -p "$assets/drivers/turnip" "$assets/drivers/turnip-azahar" "$assets/adrenotools"
unzip -q -o "$repo/drivers/turnip-piggy.zip" meta.json libvulkan_freedreno.so -d "$assets/drivers/turnip"
# RF 코어 제작자가 공개한 Turnip(github.com/rfandango/azahar-rf 릴리스 turnip-v53, MIT). 일반 실행에서 고를 수 있게 따로 넣는다.
unzip -q -o "$repo/drivers/turnip-azahar-v53.zip" meta.json libvulkan_freedreno.so -d "$assets/drivers/turnip-azahar"
# 엔진은 libadrenotools.so를 dlopen 한다(없으면 Turnip이 libhardware.so를 못 찾아 기기 드라이버로 넘어감 → 검은 화면).
# Azahar 빌드의 정적 라이브러리를 공유 라이브러리로 묶어 앱에 넣는다.
azb="${AZ_BUILD:-$HOME/android/azbuild}/externals/libadrenotools"
if [ -f "$azb/libadrenotools.a" ]; then
    "$bin/aarch64-linux-android30-clang++" -shared -o "$out/libadrenotools.so" -Wl,-soname,libadrenotools.so \
        -Wl,--whole-archive "$azb/libadrenotools.a" -Wl,--no-whole-archive "$azb/lib/linkernsbypass/liblinkernsbypass.a" \
        -static-libstdc++ -ldl -llog -landroid
    "$bin/llvm-strip" --strip-unneeded "$out/libadrenotools.so"
else
    echo "경고: libadrenotools.a 없음 - 리컴파일 모드 Turnip 불가"
fi
for h in libhook_impl.so libmain_hook.so libfile_redirect_hook.so libgsl_alloc_hook.so; do
    if [ -f "$out/$h" ]; then cp "$out/$h" "$assets/adrenotools/"; else echo "경고: $h 없음 - 리컴파일 모드 Turnip 불가"; fi
done
cp "$repo/engine/LICENSE" "$assets/POCKET-NATIVE-LICENSE.txt"
# 엔진의 출처·글꼴·외부 라이브러리 라이선스
python3 "$repo/tools/rust_licenses.py" "$repo/engine" pocket-native-android "$assets/POCKET-NATIVE-THIRD_PARTY_LICENSES.txt"
for f in CREDITS.md assets/fonts/OFL-GowunDodum.txt; do
    [ -f "$repo/engine/$f" ] && cp "$repo/engine/$f" "$assets/POCKET-NATIVE-$(basename "$f")"
done
if [ -n "${LLVM_ZIP:-}" ] && [ -f "$LLVM_ZIP" ]; then
    cp "$LLVM_ZIP" "$assets/llvm-18.1.8-android.zip"
    sha256sum "$LLVM_ZIP" | cut -c1-64 > "$assets/llvm.sha256"
else
    echo "경고: LLVM_ZIP 없음 - 이 APK는 기기에서 리컴파일할 수 없습니다"
fi
ls -l "$out"
