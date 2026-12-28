#!/bin/bash
# scripts/build-azahar.sh: "일반 실행" 엔진(Azahar 코어 + native/az 글루)을 libpiggyaz.so로 빌드해
# app/build/native/arm64-v8a 에 둔다. 커스텀 GPU 드라이버용 adrenotools 훅 .so도 같이 복사.
# 필요: Android NDK r27c (ANDROID_NDK_HOME), cmake, ninja.
# AZAHAR_DIR: Azahar 소스(기본 engine-az 서브모듈, 하위 서브모듈까지 받아 둘 것).
# AZ_BUILD: 빌드 폴더(기본 build/az).
# AZ_VARIANT=rf: 아드레노용 Azahar RF 코어(rfandango/azahar-rf, 서브모듈 engine-azrf)로 libpiggyazrf.so를 만든다.
#   이때 adrenotools 훅 .so와 라이선스는 정식 코어 빌드 것을 그대로 쓴다.
set -euo pipefail
repo="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_NDK_HOME:?ANDROID_NDK_HOME에 NDK 경로}"
variant="${AZ_VARIANT:-}"
if [ "$variant" = rf ]; then
    az="${AZAHAR_DIR:-$repo/engine-azrf}"
    lib=piggyazrf
else
    az="${AZAHAR_DIR:-$repo/engine-az}"
    lib=piggyaz
fi
build="${AZ_BUILD:-$repo/build/az}"
jni="$az/src/android/app/src/main/jni/CMakeLists.txt"
# Piggy 코어 수정(암호화 롬 바로 풀기 등): 아직 안 들어갔으면 적용
patch="$repo/patches/azahar-piggy.patch"
if ! git -C "$az" apply --reverse --check "$patch" 2>/dev/null; then
    git -C "$az" apply "$patch"
fi
# RF 코어 전용 수정(아래 화면 표시 대기 줄이기 등)
if [ "$variant" = rf ]; then
    rfpatch="$repo/patches/azahar-rf-piggy.patch"
    if ! git -C "$az" apply --reverse --check "$rfpatch" 2>/dev/null; then
        git -C "$az" apply "$rfpatch"
    fi
fi
# 정식 코어 전용 수정(RF 코어에는 이미 있는 1.25~1.75배 해상도)
if [ "$variant" != rf ]; then
    stockpatch="$repo/patches/azahar-stock-piggy.patch"
    if ! git -C "$az" apply --reverse --check "$stockpatch" 2>/dev/null; then
        git -C "$az" apply "$stockpatch"
    fi
fi
hook="# piggy-az"
if ! grep -q "$hook" "$jni"; then
    printf '\n%s\nif (DEFINED PIGGY_AZ_DIR)\n    add_subdirectory(${PIGGY_AZ_DIR} piggy_az)\nendif()\n' "$hook" >> "$jni"
fi
cmake -S "$az" -B "$build" -G Ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-30 -DANDROID_ARM_NEON=true \
    -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
    -DENABLE_QT=0 -DENABLE_SDL2=0 -DENABLE_GDBSTUB=OFF -DENABLE_WEB_SERVICE=OFF \
    -DENABLE_SCRIPTING=OFF -DENABLE_OPENAL=OFF -DENABLE_TESTS=OFF -DENABLE_ROOM=OFF \
    -DENABLE_BUILTIN_KEYBLOB=ON -DCITRA_WARNINGS_AS_ERRORS=OFF -DENABLE_LTO=ON \
    -DPIGGY_AZ_DIR="$repo/native/az" $([ "$variant" = rf ] && echo "-DPIGGY_RF=ON -DENABLE_OPENGL=OFF" || echo "-DPIGGY_RF=OFF")
out="$repo/app/build/native/arm64-v8a"
mkdir -p "$out" "$repo/app/build/native-assets"
strip="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"
if [ "$variant" = rf ]; then
    ninja -C "$build" -j "${JOBS:-$(nproc)}" piggyaz
    "$strip" -o "$out/libpiggyazrf.so" "$(find "$build" -name libpiggyaz.so | head -1)"
    cp "$az/LICENSE.txt" "$repo/app/build/native-assets/AZAHAR-RF-LICENSE.txt" 2>/dev/null || true
    ls -l "$out/libpiggyazrf.so"
    exit 0
fi
ninja -C "$build" -j "${JOBS:-$(nproc)}" piggyaz hook_impl main_hook file_redirect_hook gsl_alloc_hook
"$strip" -o "$out/libpiggyaz.so" "$(find "$build" -name libpiggyaz.so | head -1)"
for h in hook_impl main_hook file_redirect_hook gsl_alloc_hook; do
    "$strip" -o "$out/lib$h.so" "$(find "$build" -name "lib$h.so" | head -1)"
done
mkdir -p "$repo/app/build/native-assets"
cp "$az/LICENSE.txt" "$repo/app/build/native-assets/AZAHAR-LICENSE.txt"
# 리컴파일 키트가 받는 오픈 소스 대체 데이터(시스템 글꼴·Mii)를 앱에 넣어 오프라인에서도 리컴파일되게
mkdir -p "$repo/app/build/native-assets/kit"
for f in shared_font.app.romfs.h mii.app.romfs.h; do
    cp "$az/externals/open_source_archives/include/$f" "$repo/app/build/native-assets/kit/$f"
done
# 코어가 쓰는 외부 라이브러리들의 라이선스를 한 파일로(앱 설정 › 업데이트·정보 › 오픈 소스 라이선스)
{
    for d in "$az"/externals/*/; do
        name=$(basename "$d")
        for f in "$d"LICENSE* "$d"COPYING* "$d"LICENCE*; do
            [ -f "$f" ] || continue
            printf '==== %s (%s) ====\n\n' "$name" "$(basename "$f")"
            cat "$f"
            printf '\n\n'
        done
    done
} > "$repo/app/build/native-assets/AZAHAR-THIRD-PARTY.txt"
ls -l "$out"
