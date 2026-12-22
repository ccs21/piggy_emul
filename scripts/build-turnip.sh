#!/bin/bash
# 앱에 넣는 Turnip(app/src/main/assets/drivers/turnip-piggy.zip)을 공식 Mesa 소스로 다시 만든다.
# 저사양 Adreno(610 등)용: release -O3, NDEBUG, Cortex-A53/A73 튜닝, KGSL, Vulkan만.
# 필요: ANDROID_NDK_HOME(source ~/android/env.sh), pip install meson mako pyyaml packaging, ninja
set -e
MESA_TAG="${MESA_TAG:-mesa-26.3.3}"
work="${WORK:-/tmp/turnip-build}"
repo="$(cd "$(dirname "$0")/.." && pwd)"
T="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
mkdir -p "$work"
[ -d "$work/mesa" ] || git clone -q --depth 1 -b "$MESA_TAG" https://github.com/chaotic-cx/mesa-mirror "$work/mesa"
cat > "$work/cross.txt" <<C
[binaries]
ar = '$T/llvm-ar'
c = ['$T/aarch64-linux-android30-clang']
cpp = ['$T/aarch64-linux-android30-clang++','-fno-exceptions','-fno-unwind-tables','-fno-asynchronous-unwind-tables']
c_ld = 'lld'
cpp_ld = 'lld'
strip = '$T/llvm-strip'
pkg-config = ['/usr/bin/false']
[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'armv8'
endian = 'little'
C
rm -rf "$work/out"
(cd "$work/mesa" && meson setup "$work/out" --cross-file "$work/cross.txt" \
 -Dbuildtype=release -Db_ndebug=true -Doptimization=3 \
 -Dc_args="-mcpu=cortex-a53 -mtune=cortex-a73" -Dcpp_args="-mcpu=cortex-a53 -mtune=cortex-a73" -Dcpp_link_args="-static-libstdc++" \
 -Dplatforms=android -Dplatform-sdk-version=30 -Dandroid-stub=true \
 -Dgallium-drivers= -Dvulkan-drivers=freedreno -Dfreedreno-kmds=kgsl \
 -Degl=disabled -Dopengl=false -Dgles1=disabled -Dgles2=disabled -Dglx=disabled -Dgbm=disabled \
 -Dllvm=disabled -Dzstd=disabled -Dvalgrind=disabled -Dlibunwind=disabled -Dperfetto=false \
 -Dandroid-libbacktrace=disabled -Dstrip=true)
ninja -C "$work/out" src/freedreno/vulkan/libvulkan_freedreno.so
version="${MESA_TAG#mesa-}"
pkg="$work/pkg"; rm -rf "$pkg"; mkdir -p "$pkg"
cp "$work/out/src/freedreno/vulkan/libvulkan_freedreno.so" "$pkg/"
cat > "$pkg/meta.json" <<J
{
  "schemaVersion": 1,
  "name": "Mesa Turnip",
  "description": "Official Mesa $version Turnip, unmodified source, built by Piggy for low-end Adreno (release -O3, Cortex-A53/A73 tuning, KGSL).",
  "author": "Mesa / Piggy build",
  "packageVersion": "1",
  "vendor": "Mesa",
  "driverVersion": "$version",
  "minApi": 30,
  "libraryName": "libvulkan_freedreno.so"
}
J
rm -f "$repo/app/src/main/assets/drivers/turnip-piggy.zip"
(cd "$pkg" && zip -q -9 "$repo/app/src/main/assets/drivers/turnip-piggy.zip" meta.json libvulkan_freedreno.so)
echo "완료: app/src/main/assets/drivers/turnip-piggy.zip ($version)"
