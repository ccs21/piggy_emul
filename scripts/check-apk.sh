#!/bin/bash
# 테스트 APK를 올리기 전에 꼭 있어야 하는 파일이 들어 있는지 본다. 하나라도 없으면 실패.
set -euo pipefail
apk="${1:-app/build/outputs/apk/release/app-release.apk}"
need=(
  lib/arm64-v8a/libpiggyaz.so lib/arm64-v8a/libpiggyazrf.so assets/AZAHAR-RF-LICENSE.txt
  lib/arm64-v8a/libpocketnative.so
  lib/arm64-v8a/libadrenotools.so
  lib/arm64-v8a/libhook_impl.so lib/arm64-v8a/libmain_hook.so lib/arm64-v8a/libfile_redirect_hook.so lib/arm64-v8a/libgsl_alloc_hook.so
  assets/adrenotools/libhook_impl.so assets/adrenotools/libmain_hook.so assets/adrenotools/libfile_redirect_hook.so assets/adrenotools/libgsl_alloc_hook.so
assets/drivers/turnip/meta.json assets/drivers/turnip/libvulkan_freedreno.so
assets/drivers/turnip-azahar/meta.json assets/drivers/turnip-azahar/libvulkan_freedreno.so
  assets/AZAHAR-LICENSE.txt assets/POCKET-NATIVE-LICENSE.txt assets/licenses/Mesa-Turnip-MIT.txt
  assets/kit/shared_font.app.romfs.h assets/kit/mii.app.romfs.h assets/POCKET-NATIVE-THIRD_PARTY_LICENSES.txt
)
list="$(unzip -Z1 "$apk")"
missing=0
for f in "${need[@]}"; do
  grep -qxF "$f" <<<"$list" || { echo "빠짐: $f" >&2; missing=1; }
done
[ $missing = 0 ] && echo "APK 확인 완료: ${#need[@]}개 모두 있음"
exit $missing
