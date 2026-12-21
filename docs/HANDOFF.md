# 이어서 작업하기 (2026-12-21 기준)

브랜치: `claude/project-thread-favsyj` (ccs21/piggy_emul). 최신 테스트 APK는 항상
`test-builds/Piggy3DS-latest-test.apk` (Git LFS, 지금 0.2.9).
기기에서 받기: https://github.com/ccs21/piggy_emul/raw/claude/project-thread-favsyj/test-builds/Piggy3DS-latest-test.apk

## 지금 하던 일: 리컴파일 속도 (clang → Cranelift)
- 목표(사용자): 듀오 라이트에서 MHXX가 **길어도 10~20분 안에** 리컴파일 끝나고 실행.
- 현재(0.2.7, clang -O1, 6000명령 파일, clang 8개 동시): 30분에 140/409 파일, 전체 약 1시간 25분 추정.
- 거절된 안: "실행된 부분만 나중에 컴파일"(2회차에만 효과). PC 리컴파일 안 함.
- 엔진(engine/recompiler/src/codegen)은 이미 ARM→AArch64 직접 번역(a64.rs, RECOMP_A64=1)이 있고,
  못 하는 함수(Thumb, 모듈, 8000명령 초과, 커버리지 50% 미만)만 C(arm.rs/thumb.rs/vfp.rs)→clang.
- 시제품 `tools/cranelift-spike`: 비슷한 모양 6000명령, Cranelift ~0.05s vs clang -O1 ~0.63s (x86 호스트, 약 12배).
  실행: `cd tools/cranelift-spike && cargo run --release -- 60 speed` → /tmp/cl.o, /tmp/syn.c 생성.
- 0.2.8부터 코드 생성 통계 한 줄(`piggy-stats ...`)과 빌드 로그가
  `/sdcard/Android/data/com.piggyemul.n3ds/files/build.log` 에 남음(adb로 확인).
- **미확인**: 듀오 라이트에서 코드 생성 단계(롬 읽기+분석+C 생성)만 5분 넘게 걸림(build.log가
  "recompiling the game for the handheld"에서 5분 넘게 멈춤). 이 단계 시간과 piggy-stats를 먼저 받아야 함.
  이 단계도 20분 예산에 들어가므로 Cranelift와 별도로 줄여야 할 수 있음.

### 기기 통계 (MHXX, 듀오 라이트, 0.2.8)
```
wrote 1217 files, 1314 MiB of C
piggy-stats functions=102377 instr=5283908 asm_only=2863004(54%) asm+c=1807937(34%) arm_c=157826(2%) thumb_c=136491(2%) module_c=318650(6%) c_files=323 asm_files=782
compiling 1106 files, 8 at a time
```
- clang이 받는 C 약 242만 명령 중 **75%(181만)가 "asm+c"**: 이미 어셈블리로 번역된 함수의
  나머지 블록용 대비 C인데, 함수 전체를 C로 다시 씀. → 번역 안 된 블록만 C로 쓰면 clang 일이 약 1/4로 줆.
  Cranelift 전에 먼저 해볼 만한 가장 싼 개선.
- 진짜 C만 필요한 건 약 61만 명령(ARM 2%, Thumb 2%, 모듈 6%). 이 부분이 Cranelift 대상.
- C가 1.3GB나 됨: 생성·디스크 쓰기 자체도 수 분 걸림(코드 생성 단계 5분+의 원인 후보).
- 어셈블리 파일 782개도 컴파일 대상(clang 어셈블러). 이건 빠른 편이나 시간 확인 필요.

### 다음 순서
1. 기기에서 build.log의 piggy-stats와 코드 생성 시간 확인(최대 15분, 끝나면 force-stop).
2. codegen의 C 경로(arm.rs/thumb.rs/vfp.rs 대응)를 Cranelift IR 생성으로 옮김. 함수 ABI는 C와 같게
   `void f(Context*)`, 결과는 cranelift-object로 .o → 기존처럼 ld.lld로 .so.
3. 듀오 라이트 MHXX로 전체 리컴파일 시간 측정 → 20분 안이면 아래 프레임 비교.
4. 사용자 요청 테스트: 해상도 2배로 (기본 드라이버 / Turnip / 리컴파일) 3종 프레임 비교, 세이브스테이트로 같은 장면.
5. GitHub Actions: push 시 APK 빌드 + 프리릴리스(클라우드 세션은 gh 릴리스 API가 403이라 워크플로로).

## 빌드 방법 (새 환경)
- 필요: Android SDK/NDK r27c, Rust(aarch64-linux-android), JDK 17.
- 엔진: `LLVM_ZIP=<llvm-18.1.8-android.zip> bash scripts/build-native.sh` (patches/engine-*.patch 자동 적용)
- Azahar 코어: `AZAHAR_DIR=engine-az AZ_BUILD=<빌드폴더> JOBS=3 bash scripts/build-azahar.sh`
- APK: `./gradlew assembleRelease`
- LLVM zip(35MB)은 engine/kit/build-llvm.sh android 로 만들거나, Claude 프로젝트 파일
  piggy/build-cache/llvm-18.1.8-android.zip 사용.
- Maven Central이 429를 내면 piggy/build-cache/gradle-init-mirror.gradle 을 ~/.gradle/init.d/ 에.

## 지켜야 할 것
- 키·시스템 파일·롬·닌텐도 폰트는 앱/저장소에 넣지 않음(사용자가 가져오기).
- Azahar 이름·로고를 앱 이름/아이콘에 쓰지 않음. 판정 코드 건드리지 않음.
- 기기에서 앱 삭제/데이터 삭제 금지. C:\asdasd\skull backups 는 읽기 전용.
