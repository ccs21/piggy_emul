# Piggy DDDS

**한국어** | [English](README.en.md) | [日本語](README.ja.md)

저사양 안드로이드 기기용 3DS 에뮬레이터예요. 게임마다 실행 방식을 고를 수 있어요.

- **일반 실행**(기본): 리컴파일 없이 바로 켜요. [Azahar](https://github.com/azahar-emu/azahar)(GPL-3.0) 코어를
  가볍게 줄여 넣었고, Adreno GPU에서는 [Azahar-RF](https://github.com/rfandango/azahar-rf) 코어를 써요.
  그래픽 드라이버는 기기 기본과 내장 Turnip(Azahar v53) 중에서 고르고, 드라이버를 추가할 수도 있어요.
- **리컴파일 실행**: 롬을 처음 실행할 때 이 기기에서 게임 코드를 리컴파일해 두고, 다음부터 그 코드로
  빠르게 실행해요. 엔진: [Pocket Native](https://github.com/ccs21/pocket-native-w-dlc)(Zakuro + 3dsrecomp, MIT)

두 방식이 게임 세이브, 가상 패드 배치, 버튼 맵핑·단축키, 치트, amiibo를 함께 써요.
상태 저장(세이브스테이트)은 방식마다 따로예요.

앱 화면은 한국어·영어·일본어를 지원해요. 기기 언어를 따라가고, 설정 › 시스템 › 앱 언어에서 직접 고를 수도 있어요.

## 설치

[릴리스](https://github.com/ccs21/piggy_emul/releases/latest)에서 `PiggyDDDS-X.Y.Z.apk`를 받아 설치하세요.
Android 11 이상, 64비트(arm64) 기기에서 돌아가요. 처음 켜면 국가·언어, 화면, 그래픽, 롬 폴더, 권한을
차례로 정해요. 이후 업데이트는 앱이 GitHub 릴리스를 확인해 알려 줘요(설정 › 업데이트·정보).

롬은 본인이 가진 게임에서 직접 덤프한 것만 쓰세요. 이 앱에는 게임, 시스템 파일, 펌웨어가 들어 있지 않아요.

### 일반 실행에서 Vulkan 드라이버 바꾸기

기기에 맞는 드라이버 ZIP은 압축을 풀지 말고 앱의 **설정 › 그래픽 › 드라이버 설치**에서 선택하세요.
설치하면 공통 드라이버로 바로 선택돼요. 게임별로 지정한 드라이버가 있으면 그 설정이 우선해요.
문제가 생기면 **GPU 드라이버**를 눌러 **기기 기본**으로 돌린 뒤 게임을 다시 실행하세요.

여러 버전을 비교할 때는 [Driver Driver](https://github.com/chosen-man/driver-driver/blob/main/docs/start/ko.md)로 ZIP을 정리하고 게임별 결과를 기록할 수도 있어요.

## 런처 연동 (ES-DE 등)

```
%EMULATOR_PIGGY% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%
```
`com.piggyemul.n3ds/.PlayActivity`가 `content://` URI와 파일 경로를 받아요. 게임을 켜기 전에
업데이트를 확인해요(최대 2초, 오프라인이면 건너뜀).

## 빌드

필요: Rust(`aarch64-linux-android` 타깃), Android SDK 34, NDK r27c, JDK 17.

```bash
git submodule update --init --recursive
export ANDROID_NDK_HOME=/path/to/ndk
AZAHAR_DIR=engine-az bash scripts/build-azahar.sh          # 일반 실행 코어
AZ_VARIANT=rf AZAHAR_DIR=engine-azrf bash scripts/build-azahar.sh
bash scripts/build-native.sh                               # 리컴파일 엔진
./gradlew assembleRelease
bash scripts/check-apk.sh
```

릴리스 서명은 `keystore.properties`(저장소에 올리지 않음)의 `PIGGY_KEYSTORE`, `PIGGY_KEYSTORE_PASS`,
`PIGGY_KEY_ALIAS`로 해요. 없으면 디버그 키로 서명돼요.

릴리스: `release/PiggyDDDS-X.Y.Z.apk`와 `release/notes-X.Y.Z.md`를 올리면 GitHub Actions가 릴리스 `vX.Y.Z`를 만들어요.

번역: 앱 문구는 `tools/i18n/app.tsv`(한국어·영어·일본어)에 있고 `python3 tools/i18n/build.py`가 `app/src/main/assets/i18n/`을 만들어요.

## 라이선스

GPL-3.0. 함께 들어간 오픈 소스와 글꼴의 라이선스는 앱의 설정 › 업데이트·정보 › 오픈 소스 라이선스에서 볼 수 있어요.
Nintendo 3DS는 Nintendo의 상표이고, 이 프로젝트는 Nintendo와 관련이 없어요.
