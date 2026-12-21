# Piggy 3DS

저사양 안드로이드 기기용 3DS 에뮬레이터. 게임마다 실행 방식을 고를 수 있습니다.

- **리컴파일 실행**: 롬을 처음 실행할 때 이 기기에서 게임 코드를 리컴파일해 내장 저장소에 두고,
  다음부터는 그 코드로 빠르게 실행합니다. 셰이더도 기록해 두었다가 시작할 때 미리 만듭니다.
  엔진: [Pocket Native](https://github.com/ccs21/pocket-native-w-dlc)(Zakuro + 3dsrecomp, MIT)
- **일반 실행**: 리컴파일 없이 바로 실행합니다. (예정: Azahar 엔진 + 커스텀 그래픽 드라이버)

롬은 SD카드에 그대로 두고 복사하지 않습니다. 롬은 본인이 가진 게임에서 직접 덤프한 것만 쓰세요.

## 런처 연동 (피기런쳐A, ES-DE)

```
%EMULATOR_PIGGY% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%
```
`com.piggyemul.n3ds/.PlayActivity`가 `content://` URI와 파일 경로를 받습니다. 게임을 켜기 전에
GitHub 릴리스 업데이트를 확인합니다(최대 2초, 오프라인이면 건너뜀).

## 업데이트

Play 스토어에는 내지 않습니다. 이 저장소의 GitHub 릴리스에서 받습니다.
릴리스 규칙: 태그 `vX.Y.Z`, APK 자산 하나, 같은 이름 + `.sha256` 자산(선택).
새 APK는 지금 앱과 같은 키로 서명돼 있어야 설치됩니다.

## 빌드

필요: Rust(`aarch64-linux-android` 타깃), Android SDK 34, NDK r27c, JDK 17.

```bash
git submodule update --init
export ANDROID_NDK_HOME=/path/to/ndk
# 기기에서 리컴파일하려면: engine/kit/build-llvm.sh <out> android 로 만든 zip
export LLVM_ZIP=/path/to/llvm-18.1.8-android.zip
scripts/build-native.sh
./gradlew assembleRelease
```

릴리스 서명은 `keystore.properties`(저장소에 올리지 않음) 또는 환경 변수
`PIGGY_KEYSTORE`, `PIGGY_KEYSTORE_PASS`, `PIGGY_KEY_ALIAS`로 합니다. 없으면 디버그 키로 서명합니다.

## 라이선스

GPL-3.0. 엔진(Pocket Native)은 MIT이며 `engine/LICENSE`에 있습니다.
