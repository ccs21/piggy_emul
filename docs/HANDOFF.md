# 이어서 작업하기 (2026-12-23 16:20 KST 기준, 회사 → 집)

브랜치 `claude/project-thread-favsyj`(이 저장소의 유일한 브랜치, 공개). 최신 테스트 APK **0.9.2** (커밋 ce5b74c, 정식 키 서명):
`https://github.com/ccs21/piggy_emul/raw/ce5b74c/test-builds/PiggyDDDS-latest-test.apk`.
듀오 라이트에는 0.9.2가 깔려 있음(16:10쯤 덮어쓰기). **집에서는 듀오 라이트가 JW-Home에 연결 → RC는 JW-Home "E:\클로드 작업" 폴더로.**

⚠ 12/23 저장소 기록을 다시 썼음(게임 화면 캡처 test-screens 삭제, 사용자 승인). 그 전 커밋 번호는 바뀜.
다른 PC의 예전 복제본은 `git fetch && git reset --hard origin/claude/project-thread-favsyj`로 맞출 것(로컬 변경 없을 때).

## 현황 (2026-12-30 새벽 KST): 시험판 1.3.10 (bc66e23)
- **캐슬바니아 리컴파일이 비교 앱을 넘음** (2배, 속도 100%): 불 앞 32.7장(비교 앱 31), 걷기 34(32), 이벤트 31.5(27). 비교 앱 속도는 39~63%.
- 한 일: 1.3.5 드라이버 정리(26.3.3 삭제, v53만 내장, 마법사 안내). 1.3.7~1.3.8 Vulkan 빛 계산 반정밀도·안 닿는 빛 건너뛰기(profile의 lit_half, lit_skip). 1.3.9 Vulkan에서 밀린 지우기를 다른 작업 앞에서 따로 실행하지 않고 그 그림의 패스 loadOp=CLEAR로(gles.rs의 keeps_clears). 1.3.10 profile의 turnip = { TU_... }(드라이버 스위치).
- LRZ(가려진 픽셀 버리기)는 이 GPU에서 셋이 다 있어야 켜져 효과가 남: 깊이를 clear로 시작하는 패스, TU_AZAHAR_SYSMEM_LRZ=1, 타일로 그리기(TU_AUTOTUNE_ALGO=prefer_gmem). 무거운 패스 20.3 → 16.2ms. TU_DEBUG=gmem은 작은 패스가 느려져 손해. big_gmem은 차이 없음.
- 드라이버 진단: TU_AZAHAR_DIAG, MESA_GPU_TRACES(env.txt에 넣음).
- 섬란 카구라(1.3.10, 저장된 설정 OpenGL ES): 깜빡임 0번, 30장/100%(원래 30장짜리). v53은 비슷하고 GPU를 더 씀, TU 스위치 둘은 느려짐(25.6장) → 기본값 그대로. 소리 버퍼가 비는 일이 있음(대화 60초에 17~21번, 원인 모름).
- 못 본 것: 캐슬바니아 지도 화면.
- 남은 것: 미라이는 사용자가 직접 확인, 릴리스(1.4.0) 승인과 3개 언어 노트(이전 리컴파일 상태 저장은 못 불러옴), 일반 실행 기본 드라이버 묻기.

## 여기서 이어서 (2026-12-30 11:10 KST, 회사 → 집)
- **기기:** 시험판 1.3.11(e42faa1, sha256 abecda83…)이 듀오 라이트에 설치됨. 집 PC는 JW-Home `E:\ClaudeWork`(측정 도구 `piggy_시험도구`).
- **순서(사용자 10:29):** 섬란 카구라를 끊김·깜빡임 없이 풀프레임으로 먼저 → 몬스터헌터 더블크로스 → 사용자의 미쿠 확인 → 1.4.0 승인.
- **섬란 소리:** 원인 확인. 보통 소리 경로는 쌓인 소리가 100 → 40ms대로 4~5분에 걸쳐 줄어도 안 채워 10초에 약 3번, 1~4ms씩 빔(전투로 넘어갈 때 한 번 약 40ms). 1.3.11에서 80% 아래면 110%까지 다시 채움(sound.rs Pacer.filling, 시험 sound_worn_down_is_filled_up_again). 저지연(steady) 경로는 그대로라 미쿠 프로필에는 안 걸림. 합격 기준(사용자): 사람이 못 느낄 만큼 짧은 끊김은 통과.
- **섬란 소리 1.3.11 결과:** 대화 10분 동안 빈 시간 0ms(behind 74~131ms를 오르내림). 전투 첫 1분에만 11ms + 27ms, 다음 1분은 0.
- **섬란 프레임:** 게임 자체가 초당 30장(300프레임을 거의 다 처리하는데 윗화면 그림 약 150장, DRAW_STATS에 SKIPPED 없음). 풀프레임 = 흔들림 없는 30장. 제목·대화·한가한 전투는 30장, 바쁜 전투는 프레임 스킵이 300 중 최대 18개를 건너뛰어 26~29장(그 값은 녹화 중).
- **섬란 다음 일:** 바쁜 전투의 멈칫. 50ms 넘는 것이 약 7분에 14번(최대 80ms, 9번은 녹화 중). 셰이더·롬 읽기는 0ms, "present 12~18%, gpu on panel 37~54%"와 겹침 → **화면 출력 쪽(present, 화면이 그림을 가져가기를 기다림)부터.** 먼저 녹화 없이 전투 3분을 다시 재서 녹화 영향을 뺄 것.
- **⚠ 기기 시험 중지(2027-01-01 15:40 KST):** 1.3.18 섬란 시험 중 듀오 라이트의 위 화면이 안 나오게 됨(켤 때 로고부터 안 나옴, 재부팅·전원 끄기·덮개·밝기·화면 모드로 안 돌아옴, 부품 고장으로 보임, 원인 미확인). 사용자가 다시 하라고 할 때까지 기기에서 설치·시험하지 말 것. PC 스크린샷은 액정이 켜졌다는 증거가 아님.
- **기기 확인이 남은 것(1.3.20, 커밋 caaa0c6):** ① 섬란 고급 설정 "기본값으로" 뒤 2배·gles·"capped along y only"로 시작하는지 ② 메뉴를 연 채 화면을 껐다 켜면 메뉴가 다시 그려지는지(원인: 메뉴는 바뀔 때만 그려서 새 창이 빈 채였음 → gles/display.rs windows(), frontend/lib.rs menu_windows) ③ 세이브 백업용 files/backup.txt(SaveShare.backup, 시험용, 릴리스 전에 남길지 결정) ④ 몬헌 더블크로스는 시작 전(지금 "일반 실행", 리컴파일부터 필요).
- **섬란 전투 멈칫 해결(2027-01-01, 1.3.12~1.3.18):** 게임이 위 화면을 480x800으로 그려 2x2로 줄여 보냄(2배면 960x1600). 아래 화면은 같은 버퍼(1F000000 512x800)에 240x320을 그려 1:1로 보냄. aa_cap이 버퍼 단위라 매번 풀렸음 → gles.rs aa_choose: 지우거나 보낸 뒤 첫 그리기의 뷰포트로 화면마다 크기를 정하고, 크기별 텍스처(spare)와 프레임버퍼(parked)를 남겨 거의 공짜로 오감. 17번 넘게 어긋나면 풀고 600번 전송 뒤 다시 시도.
  - 바쁜 전투 4판씩(끔/y): 33ms 멈칫 18/0, GPU 82/60%, 소리 50ms 2/0, 최저 28.8/29.6장. x는 얇은 가로선이 끊김, 둘 다(1)는 GPU 40%지만 계단이 많음 → y. 도입부 멈칫(45~99ms)은 그대로.
  - 기본값: titles/000400000009F600/profile.toml(aa_cap, aa_cap_axis = "y", shown_only·dynamic_resolution 끔). 예전에 저장한 게임별 고급 설정이 있으면 그것이 먼저라 메뉴에서 "기본값으로"를 눌러야 들어감.
- **GPU 검사:** 이 컨테이너에는 EGL이 없어 GL 시험이 건너뛰어졌음. `apt-get install libegl1 libgles2 libgl1-mesa-dri libegl-mesa0` 뒤 EGL_PLATFORM=surfaceless로 돌리면 실제로 돎(소프트웨어 GL에서 7개는 반올림 차이로 원래 실패).
- **기기 GPU 상한:** 듀오 라이트 "정상 모드"는 GPU를 745MHz로 묶음(칩 950MHz). 기기 설정이라 건드리지 않음.
- **안 한 확인:** 캐슬바니아 플레이 중 소리(제목 3분은 0번), 전투 깜빡임 의심 약 290건(큰 42건은 모두 타격 효과, 검은 프레임 0).
- **재는 법:** 빈 시간은 `adb shell dumpsys media.audio_flinger`의 48000 Hz, FrmCnt 9600 활성 트랙 Underruns ÷ 48 = ms(5초마다). 로그는 files/logs/<게임 ID>-log.txt, 같은 게임을 다시 켜야 직전 실행분이 들어옴. 버튼: 켜고 25초 → A(続きから) → A(読み込み) → A(첫 칸) → 위, A(はい) → A(現代少女忍法帖) → A(半蔵編) → 18초 뒤 대화, Start → 20초 뒤 전투. 터치는 `input -d 0 swipe x y x y 120`: A 1814,520 / 위 202,715 / Start 1814,1022 / 메뉴 202,1022. 메뉴 → 끝내기 두 번.
- **몬헌(시작 전):** 세이브를 먼저 PC에 백업, 게임 안 저장 금지. 지금 설정과 속도 → env.txt로 Vulkan+v53, LIT 둘, TU 둘을 차례로 비교. 비교 앱에는 몬헌 세이브가 없어 비교 방법은 사용자에게 물을 것.
- **미쿠:** "일단 안내만". 새 엔진으로 켜 본 기록 없음. 후보 목록은 스레드에 안내함(소리 끊김, Vulkan+v53 비교, 한글 입력, 새 기본값).
- **릴리스 노트:** 최적화한 리컴파일 게임 목록을 누적해서 안내(미쿠, 캐슬바니아, 섬란 카구라 버스트, 몬헌 더블크로스 — 끝난 것만).

## (지난) 여기서 이어서 (2026-12-29 16:43 KST, 회사 → 집)

최신 시험판 **1.3.5** = 커밋 ccf8b2c, sha256 52107da12c38383df681e15d383ec0d6865428e153443a7edf843aa615528f7d (versionCode 10301).
engine 폴더에는 patches/engine-piggy.patch가 적용된 상태(`git status`의 ` m engine`은 정상).

- 1.3.4 측정(캐슬바니아 리컴파일 2배): 세 장면 모두 속도 약 100%, 소리 끊김 0, 걸음 되돌아감 없음.
  보이는 그림/초: 걷기 26(비교 앱 31, 속도 55~62%), 불 앞 28(23), 숲길 이벤트 21(약 26).
  - 걸음 원인: 건너뛴 그림의 명령 묶음이 바로 끝나 4~5ms짜리 프레임이 생김 → profile의 `gpu_least = 4000`(µs, 묶음마다 최소 시간) + 프레임 스킵 3.
  - 오른쪽 눈: 아래 화면 전송의 읽는 크기를 잘못 계산해 안 걸리던 것을 고침(gpu/src/lib.rs `transfer_read`).
- **다음 할 일 1:** 걷기를 막는 것은 최소 시간 자체(그림 한 장에 묶음 약 9개 × 4ms = 36ms). 2000이면 걷기 31, 불 앞 23, 이벤트 22.
  → 건너뛴 그림의 묶음에만 최소 시간을 길게 주고 그린 그림에는 짧게 주는 방식 시험(core/src/lib.rs `submit_command_list`). 목표: 속도 100%, 31장 이상, 비교 앱보다 나을 것.
- **다음 할 일 2:** 1.3.5 기기 확인: 드라이버 목록에 26.3.3 없음, 저장된 "turnip" → v53, 마법사 드라이버 단계 안내, 리컴파일 공통은 OpenGL ES 그대로. 자동 선택은 새로 설치한 상태에서만 동작(앱 데이터를 지워 시험하지 말 것).
- **다음 할 일 3:** 일반 실행 v53을 비교 앱과 같은 세 장면으로 직접 비교. 그다음 섬란 카구라(깜빡임, 프레임, aa_cap, v53).
- 미쿠 값은 사용자가 직접 시험해 정함. 릴리스는 승인 카드 뒤에.

## 2026-12-29 캐슬바니아(0004000000096600) 진행 상황

- 기기 확인됨(3beda68): 리컴파일 빛 표시(HILO8 노멀맵 채널 순서), 상태 저장·불러오기.
- 걸음이 처음으로 돌아가는 문제는 남음. 게임 안의 한 프레임이 길어지면 생긴다. `ZAKURO_GPU_LATE`는 "실시간 GPU"가 꺼져 있을 때만 쓰이는데(core/src/lib.rs `step`), 이 게임의 저장된 설정은 켜짐이라 `never` 시험은 효과가 없었다.
  다음 시험: "실시간 GPU"를 끄고 `ZAKURO_GPU_LATE=never`(빌드 필요 없음). 끝나면 설정 되돌리고 env.txt 지우기. env.txt는 chmod 666, 엔진 log.txt의 "switches from env.txt" 줄로 읽혔는지 확인.
- 일반 실행에서 처음 보는 장면의 물체가 비는 문제: 빠진 물체가 있는 동안 셰이더 빌드를 모든 코어로 돌리게 고침. 시간은 아직 안 잼. 엔진 로그는 다음 실행 때 files/logs/general-log.txt로 복사된다.
- 원인(엔진 로그로 확인): 26.3.3에는 VK_KHR_pipeline_library가 없어 임시 셰이더(stand-in)가 안 켜진다. 우리 빌드가 `platform-sdk-version=30` + Mesa 기본 `android-strict=true`라 API 31 확장이 숨겨진 것(vk_extensions.py). `-Dandroid-strict=false`면 풀리지만 turnip-piggy.zip은 미쿠도 쓰므로 바꾸지 말 것. 일반 실행에는 v53을 쓰는 쪽으로.
- 걸음: 시간을 세워도(실시간 GPU 끔 + never) 그대로 → 그림 건너뛰기(Frame skip 등) 자체를 의심, 설정별로 재는 중.
- v53 드라이버: 조작 장면 44→51fps, 숲길 이벤트 35→32fps. 기본값은 바꾸지 않음.
- 릴리스 전: 미쿠 확인은 먼저 말하고(노멀맵 수정이 공통 엔진), 노트에 0.7.1 상태 저장이 0.7.5에서 안 열린다고 적기.

## 엔진 0.7.5 업그레이드 (2026-12-29, 기기 확인 전)
- 사용자 결정: 엔진은 하나만(미쿠용 옛 엔진을 따로 두지 않음). 미쿠 설정·튜닝 값은 그대로.
- 0.7.5는 기기에서 C 컴파일러 없이 바로 ARM64로 번역 → 앱에서 LLVM zip 제거, Builder.build 경로 7개 → 6개. 예전에 리컴파일한 .so(ABI 8)도 그대로 열림.
- 코드 옆에 <id>.whole, <id>.code, 플레이 중 더 번역한 <id>.so.1… 이 생길 수 있음(Library.codeExtras).
- SD카드 롬을 다시 리컴파일할 때도 title.hints·shaders.txt를 이어 씀(Builder.keepLearned).
- 새 설정: aa_cap(게임이 직접 하는 안티앨리어싱을 더 키우지 않음, 섬란용 후보), dynamic_resolution(기본 켬). 예전에 저장한 게임별 고급 설정과 리듬게임 프로필에서는 dynamic_resolution 꺼짐.
- 일부러 뺀 것: 원본 앱의 관리 화면(manage.rs), 터치 버튼 투명도(우리 설정과 겹침).
- frontend 시험 10개는 우리 기본값·메뉴가 달라 실패(기본 드라이버 "기기 기본", 오른쪽 스틱 C스틱, 메뉴 구성 등). zakuro-gpu 124개는 통과.
- 리컴파일 모드 상태 저장은 0.7.1 것을 0.7.5에서 못 불러옴 → 릴리스 노트에 적을 것.
- 합격 기준(사용자 12/29): 일반 실행 ≥ 비교 앱, 리컴파일 ≥ 일반 실행(그래픽·움직임 포함).

## 다음 할 일 (2026-12-26 12:52 KST, 밤에 기기 연결되면): 1.3.1 미쿠(Project Mirai DX) 리컴파일 기본 설정
사용자 요청: 기기의 지금 미쿠 리컴파일 설정을, 다른 사용자가 리컴파일할 때 처음 값으로. 소리 타이밍(sound_sync, 소리 출력 지연)도 지금 값 그대로. 빌드해서 릴리스하기로 함(기기 확인 뒤, 릴리스 직전 승인 카드).
1. 기기에서 미쿠를 리컴파일 실행으로 켜고 게임 중 메뉴의 값을 읽기만(설정 › 바로 적용·화면·속도, 고급 › 속도 핵·그래픽·CPU·불러오기·시스템). 값은 바꾸지 말 것.
2. engine/titles/0004000000153100/profile.toml(사용자 롬)과 000400000014A800(일본판)의 [advanced]에 적기. 미국판 ID는 못 찾음(있으면 추가). frame_cap = 60, newest_picture = true는 153100에 이미 있음(일본판엔 newest_picture 없음).
   - 이 파일에 [advanced]는 [[probe]]보다 앞에 둘 것. probe(판정 기록)는 건드리지 말 것.
   - 기본값(Advanced::default)과 다른 항목만 적기: 안 적은 항목은 기기 성능(strong/small)에 따라 정해짐. skip_bottom, quick_checks, half_precision, plain_math, trust_meshes, trust_textures, small_cache, stand_ins는 성능에 따라 기본값이 다르므로 듀오 라이트 값이 저사양 기본값과 같으면 적지 않는다.
   - 메뉴 › engine 필드: 저지연 소리 low_latency_sound, 최신 그림 newest_picture, 소리 타이밍 sound_sync, 프레임 풀기 unlock_frame_rate, 프레임 건너뛰기 frame_skip.
3. 게임별로 정할 수 없는 값(해상도, 화면 비율, 렌더러, 드라이버, 배속 등 Settings 구조체)은 모든 게임 공통이라 프로필에 못 넣음. 기본값과 다르면 사용자에게 알릴 것.
4. 적용 순서: 사용자가 바꾼 값(saves/<id>/settings.toml의 advanced) → 프로필 → 기본값. 이미 고급 설정을 바꾼 사용자는 자기 값 유지. 프로필은 앱 버전이 바뀌면 다시 풀림(Titles.ensure). 리컴파일을 다시 할 필요 없음.
5. engine 수정은 patches/engine-piggy.patch로 저장(engine은 끝나면 reset·clean). build-native.sh가 titles를 app/build/native-assets에 복사.
6. 확인: 미쿠 고급 설정이 비어 있는 상태(메뉴의 기본값으로)에서 새 값이 나오는지. 기기의 원래 값은 먼저 적어 두고 끝나면 되돌릴 것.

1.3.1 노트 초안: [한국어] Project Mirai DX를 리컴파일하면 알맞은 설정으로 시작해요. 소리가 화면과 안 맞으면 게임 중 메뉴 › 설정 › 소리 타이밍에서 조절해 주세요. 직접 바꾼 설정은 그대로예요. / [English]·[日本語] 같은 내용.

## 섬란 카구라 버스트 리컴파일 깜빡임 (2026-12-27, 1.3.1에 같이 넣음, 기기 확인 중)
- 게임: 000400000009F600(일본판 Rev 1). 제목 위 화면이 20초에 147번 검게, 대화 장면은 옛 그림이 끼어듦. '오른쪽 눈 건너뛰기'를 끄면 0번.
- 원인: engine/gpu/src/lib.rs display_transfer가 출력 크기를 줄이기 전(480x800, flags의 2x2 downscale)으로 계산 → 옆 버퍼까지 걸친 것으로 보고 왼쪽 눈 버퍼를 오른쪽 눈 것으로 착각해 건너뜀. downscale만큼 나누게 고침(engine-piggy.patch, 시험 a_picture_shrunk_on_its_way_reaches_its_own_buffer_alone).
- 캐릭터 몸이 잠깐 사라짐·전투의 검은 면(대화 60초에 13~20번): lib.rs memory_fill이 프레임 스킵 중에 화면 버퍼를 지우는 fill을 버리는데, 1바이트만 겹쳐도 화면 지우기로 봄. 이 게임의 깊이 지우기(1F300000-1F490000) 끝이 옛 화면 버퍼에 걸쳐 버려져 다음 왼눈이 앞 그림의 깊이에 가려짐. 겹침 절반 기준만으로는 안 고쳐짐(기기 90초에 29번). 최근 그리기가 색·깊이 버퍼로 쓴 주소에서 시작하는 fill은 화면 지우기로 안 봄(fills_screen, drawn_into). 기기 확인 전. 버린 지우기는 로그 "a skipped picture leaves out the clear"에 주소가 남음.
- 찾는 중에 고친 별개 문제: gles.rs Ring::holds(조명 표 링 버퍼 덮어쓰기). 껌벅임의 원인은 아니었음.
- 위 화면을 480x800(높이 두 배)으로 그려 오른쪽 눈 건너뛰기가 안 걸리던 것: skips()가 높이 800도 위 화면으로 봄. 그리는 양만 줄고 대화 장면 장수(초당 약 20장)는 그대로. 이 게임은 초당 30장짜리.
- FPS 표시를 켜면 미쿠 소리가 끊김(70초에 113번, 끄면 11~19번): 1초마다 표시를 새로 만들 때 글자판 이미지(한글·일본어 포함 1024x5279, 21 MB)를 게임 스레드에서 통째로 복사, 온도 파일(pmi632-tz) 읽기 1~15 ms. 이미지는 Arc로 나눠 쓰고(overlay.rs, font.rs) 온도는 따로 스레드에서 읽음(menu.rs). 기기 확인함.
- 일반 실행 전투는 아래 화면이 50초에 1프레임 검정(원인 모름).

## 현황 (2026-12-26 KST): v1.3.0 릴리스 완료(1c508d6)
- 게임 설정 "세이브·업데이트·DLC": 게임별 지우기(GameSettingsActivity, SaveShare.saveTargets). 세이브는 롬 확장 헤더의 extdata ID만 지움. user/extdata 링크 이름은 모든 게임 것이라 쓰면 안 됨(1.2.1·1.2.2에서 미라이 확장 세이브가 지워짐).
- 업데이트를 합쳐 리컴파일한 게임은 업데이트를 지울 때 다시 리컴파일 안내. DLC는 다시 리컴파일 불필요.
- 글자 입력 창(일반 실행): 칸 색 지정, 취소는 원래 글자 유지(patches/azahar-piggy.patch의 swkbd.cpp, 두 코어 모두).
- 리컴파일 안내 화면: 버튼 한 줄, 스크롤 막대, 패드로 버튼 선택.
- 못 본 것: 버튼 하나짜리 글자 입력 창, 한글 입력이 게임에 들어가는지.
- Azahar 다시 빌드: 정식 AZAHAR_DIR=/root/azahar AZ_BUILD=~/android/azbuild, RF AZAHAR_DIR=/tmp/azrf AZ_VARIANT=rf AZ_BUILD=~/android/azrfbuild.

## 현황 (2026-12-24 19:10 KST): v1.2.0 릴리스 완료(38fba31). 피쉬아이즈 리컴파일은 원본 엔진도 같은 증상 → 알려진 문제. 목록: docs/known-issues.md

## (지난) 현황 (2026-12-24 16:10 KST, 퇴근 후 이어서) — 기기 시험 세부: docs/test-1.2.0.md
- 1.2.0(업데이트·DLC 리컴파일 반영) 작업 중, 릴리스 보류: 사용자 "피쉬아이즈도 잘 나오게 해서 릴리스". 시험판 1.1.7까지 브랜치에 있음(build.gradle 기본값은 아직 1.1.0, 릴리스 때 1.2.0으로). 릴리스 노트 초안은 아래 "1.2.0 노트" 참고(세 언어, 이전 세션의 /tmp/release-1.2.0은 사라질 수 있음).
- 된 것: CIA 설치 때 업데이트·DLC 보관(Extras.kt, files/extras/<TID>), 리컴파일 때 업데이트 합침(game.update.3ds → files/roms/<id>.update.3ds 링크), 리컴파일 뒤 업데이트 바뀌면 다시 리컴파일 묻기, DLC는 games/<id>/dlc/에 풀고 ZAKURO_DLC(BX 엔진 로드 확인), 게임 설정에 리컴파일용 업데이트·DLC 지우기, 암호화 표시만 남은 롬은 엔진 fs Title::open이 내용(ExeFS 첫 이름/IVFC)으로 판단 → 사본 없이 SD 원본(BX 해결), 진짜 암호화 롬 안내 문구(사용자 문구 그대로), 리컴파일 알림 아이콘 칩/체크, 엔진 시작 때 DLC 로그, 시험용 env.txt(Android/data/<앱>/files/env.txt, 엔진 전달 여부 미확인).
- 남은 것: 피쉬아이즈(일본판, 0004000000049600) 리컴파일 실행 화면 안 나옴(검정→A 누르면 흰 단색). 그래픽(소프트웨어도 같음)·리컴파일 코드(인터프리터도 같음)·업데이트·타이밍·언어 아님. 포켓네이티브 호환 목록에 없음(아무도 안 해 봄). 다음 단계: 원본 포켓네이티브 0.7.2 키트(EeCS08 C:\asdasd\test\pn072에 받아 둠)로 피쉬아이즈 게임 폴더 빌드 → 공식 앱 pocket-native.apk 0.7.2를 기기에 설치해 실행(사용자 승인 아직 안 받음: 공식 앱 설치·파일 접근 권한) → 화면 나오면 Piggy 쪽 차이, 안 나오면 엔진 문제(0.7.2 업그레이드 여부는 사용자에게 물을 것).
- 원본 pocket-native 0.7.2 나옴(현재 엔진 0.7.1). 사용자는 주기적 엔진 업데이트 반영(주 1회 확인 작업) 고민 중.

### 1.2.0 노트(초안)
[한국어] 업데이트·DLC를 리컴파일 실행에서도 쓸 수 있어요. / CIA 업데이트 리컴파일 반영(깐 뒤 리컴파일=합침, 리컴파일 뒤 깔면 다시 리컴파일 물음) / CIA DLC도 리컴파일 실행에서 읽음(다시 리컴파일 불필요) / 이 버전 전에 설치한 것은 CIA 한 번 더 설치 / 게임 설정에서 보관본 지우기 / 암호화 표시만 남은 .3ds가 리컴파일 실행에서 튕기거나 화면 안 나오던 문제 수정(한 번 더 리컴파일) / 암호화 롬 리컴파일 안내 / 리컴파일 알림 아이콘 변경. [English]/[日本語] 같은 내용.

## 현황 (2026-12-24 11시 KST)
- v1.1.0 릴리스: 한국어·영어·일본어. 앱 문구는 코드에 한국어 그대로 L.t/L.f, 번역표 tools/i18n/app.tsv → `python3 tools/i18n/build.py` → assets/i18n/{en,ja}.json(빠진 문구도 알려 줌). 앱 언어 설정 = prefs ui_language(auto/ko/en/ja), 바꾸면 앱 재시작. 본체 지역·언어 기본값은 앱 언어를 따름. 리컴파일 메뉴 일본어 = 엔진 frontend/src/ja.rs(+bake_font가 ja.rs의 가나·한자를 MPLUS로 굽기).
- 릴리스 노트는 "[한국어]"/"[English]"/"[日本語]" 줄로 나눔(L.section).
- 업데이터: 릴리스 목록에서 PiggyDDDS-X.Y.Z.apk 든 것만 고름. 다른 에뮬 릴리스는 make_latest=false·다른 태그로(1.0.x 앱 보호).
- 업데이트 설치 = 기본 설치 관리자(끝나면 열기). 1.0.10→1.1.0 기기 확인 완료.

## 현황 (2026-12-24 09시 KST)
- 전체 점검 끝 → v1.0.0 릴리스 → 업데이터 점검에서 문제 2개(설치 뒤 재실행을 안드로이드가 막음, 앱 안 안내 없음) → 1.0.1로 고쳐 릴리스(사용자 승인). 0.9.8 → 1.0.1 기기 확인 완료: 앱 안 "새 버전" 창, 설치 뒤 "업데이트했어요" 알림, 해시 일치.
- 기기: 1.0.1 기본 설정(데이터 초기화됨).
- 다음: 출시 후 기획(다국어 영어·일본어, 잘 안 되는 게임 목록으로 최적화, 16KB 페이지 리컴파일). 남은 작은 것: 리컴파일 게임 끝낼 때 FORTIFY 로그(사용자: 무시 가능), 리컴파일 필터 폴더, 설정 중 리컴파일 끝나면 게임 자동 시작.

## 배포 순서 (사용자 지시 12/23 16:10, 꼭 이 순서)
1. **전체 점검 끝내기** → 나온 문제 고치고 기기에서 확인 (← 지금 여기)
2. **1.0.0 릴리스**
3. **업데이터 점검**: 기기에 1.0.0보다 낮은 버전(0.9.x, 정식 키)을 둔 상태에서 1.0.0 자동 업데이트가 되는지
- 릴리스 전 "문제 없는 완벽한 상태" 확인 필수. 사소한 표시 깨짐·남은 영어도 고칠 대상(사용자 "배포할 거니까 완벽해야지").

### 점검에서 고친 것 (0.9.0~0.9.2, 기기 확인은 0.9.1 처음 설치까지)
- 업데이터 마무리: versionCode 자동(1.2.3→10203), 앱 설치 허용 안 돼 있으면 안내 후 설정 화면 → 돌아오면 다시 확인,
  Android 12+ `USER_ACTION_NOT_REQUIRED`(다음부터 확인 창 없이), 설치 후 MY_PACKAGE_REPLACED로 앱 다시 열기(10분 안).
- 정식 서명 키 생성(아래 "서명"). 0.9.1부터 정식 키 → 기기 앱은 지우고 새로 설치함(사용자 허락, 세이브 날아가도 됨).
- 0.9.1 새 설치 + 처음 설정 11쪽: 막힘·영어·깨짐 없음, 권한 허용(마이크·알림·앱 설치·배터리), 롬 20개 인식(기기 확인).
- 텍스처 교체: 코어가 덤프 폴더에 pack.json을 못 만듦(게임 폴더가 아직 없을 때) → 앱이 게임 끝날 때 dump/textures/*/pack.json(use_new_hash) 생성. 설정 안내 추가. (0.9.2 기기 확인 전)
- 설정 › 업데이트·정보에 "소스 코드"(GitHub), "오픈 소스 라이선스"(Azahar, Azahar-RF, 코어 외부 라이브러리 모음, Pocket Native+CREDITS, Turnip, M PLUS, 고운돋움). build-azahar.sh/build-native.sh가 라이선스 파일을 APK에 넣음.
- 리컴파일 화면 남은 영어 번역(터치 편집, 치트, 키보드 안내줄, 상태 저장 오류 등), 터치 편집 "Reset"(=재시작으로 보이던 것) → "기본 배치".
- 메뉴 여는 버튼 안내가 SELECT+START로 틀려 있던 것 → "FN 또는 L3+R2"(처음 설정, 설정 › 오디오).
- 앱 설치 허용 문구에 기기별 이름("이 소스에서 가져온 앱 설치 허용") 병기. README 새로 씀.
- 공개 저장소 기록에서 게임 화면 캡처 삭제(예전 커밋 주소로는 GitHub 정리 전까지 열릴 수 있음, 예: 408e8f1 → 원하면 GitHub 지원팀 요청).

### 점검에서 남은 것 (다음에 할 일)
1. **0.9.2 기기 점검**(16:16 사용자 대기 지시로 중단). 확인됨: 텍스처 덤프→pack.json→폴더째 교체 적용(역전재판6),
   설정 › 오디오 메뉴 버튼 안내, 일반 실행 FN·L3+R2로 메뉴, 라이선스 8개 전문·소스 코드 링크, 튕김 없음.
   **남음**: 작은 게임 하나 리컴파일 → 리컴파일 터치 편집·치트·키보드 한글, 상태 저장·불러오기, 리컴파일 FN·L3+R2, 처음 설정 마지막 쪽 안내.
   **새로 찾음**: 라이선스 목록에 "리컴파일 실행이 쓰는 라이브러리"(POCKET-NATIVE-THIRD_PARTY_LICENSES.txt) 없음 —
   build-native.sh가 engine/bin/aarch64/THIRD_PARTY_LICENSES.txt를 찾는데 그 파일이 없음. 엔진 Rust 의존성 라이선스(cargo-about 등)로 만들어 넣어야 함.
   기기에 덤프 그림 약 11MB가 남아 있음(Android/data/com.piggyemul.n3ds/files/dump/textures, 지워도 됨).
2. **치트 이름 OK 뒤 멈춘 것처럼 보임**(리컴파일, 치트는 추가되지만 다른 버튼 누를 때까지 화면 그대로) — 원인 못 찾음.
   lib.rs 키보드 Answer(Typing::CheatName) → menu.adding 후 메뉴 다시 그리기 경로 의심. 기기에서 재현 + logcat 필요.
3. 리컴파일 상태 저장이 몬헌 XX에서 "2·3번째 코어 켜짐"으로 막힘(이제 한글 안내). 전역 기본값은 꺼짐인데 몬헌은 켜져 있었음(게임 프로필일 수 있음) — 확인.
3-1. **인터넷 없으면 리컴파일이 안 됨**(사용자 12/23 16:21 지적, 배포 전 고칠 것): 리컴파일 키트(engine recompiler/src/kit.rs `Kit::get`)가
   GitHub(raw.githubusercontent.com, 실패 시 jsDelivr)에서 Azahar의 오픈 소스 대체 데이터 2개를 받음 —
   `shared_font.app.romfs.h`(약 6.8MB, 시스템 글꼴 대체, kit.rs:408) · `mii.app.romfs.h`(약 0.45MB, Mii 데이터 대체, kit.rs:1125).
   Kit::get은 work 폴더에 같은 이름 파일이 있으면 그걸 씀 → 앱이 이 두 파일(Azahar externals/open_source_archives, 무료 대체본)을
   APK에 넣어 두고 리컴파일 전에 work 폴더로 복사하면 오프라인에서도 됨. 닌텐도 파일 아님.
4. 작은 것(사용자에게 아직 안 물음): 권한 쪽 "모두 허용하기"가 맨 아래(위로 올리면 편함), 사용자 이름 기본값이 "Piggy"(다른 사람이 깔아도 Piggy) — 어떻게 할지 사용자에게 묻기.
5. 리컴파일 필터(RetroArch 셰이더)는 "filters 폴더"에 넣으라고 하는데 앱 내부 폴더라 사용자가 못 넣음 — 배포 후 개선 후보.
6. 아직 실기 확인 안 된 기능: 마이크·자이로 게임, 와이파이 통신(기기 2대), amiibo(파일), 배속 중 소리, 실제 플레이 느낌.
7. 위가 끝나면 → 1.0.0 빌드(`PIGGY_VERSION=1.0.0`) → release/PiggyDDDS-1.0.0.apk 교체 + release/notes-1.0.0.md 확인 → 푸시하면 Actions가 릴리스 → 기기(0.9.x)에서 자동 업데이트 확인.
   (지금 release/PiggyDDDS-1.0.0.apk는 0.9.1 시점 코드라 **반드시 다시 빌드**. notes 파일이 이미 있으므로 APK만 바꿔 푸시하면
   워크플로가 안 돌 수 있음 → notes 파일도 수정해서 같이 푸시하거나 Actions에서 workflow_dispatch.)

## 서명·릴리스
- 정식 키: 프로젝트 파일 `piggy/signing/piggy-release.jks` + `piggy-release.password`(사용법 README.md). 별칭 piggy, SHA-256 6C:35:29:7B…F2:25.
  **저장소에 절대 올리지 말 것. 잃으면 기존 사용자에게 업데이트 불가.** 새 컨테이너: 저장소 루트에 keystore.properties
  (`PIGGY_KEYSTORE=/mnt/project-files/piggy/signing/piggy-release.jks`, `PIGGY_KEYSTORE_PASS=<password 파일>`, `PIGGY_KEY_ALIAS=piggy`) 만들고 빌드.
- 릴리스: `release/PiggyDDDS-X.Y.Z.apk`(LFS) + `release/notes-X.Y.Z.md`를 브랜치에 푸시 → `.github/workflows/release.yml`이 릴리스 vX.Y.Z(+ .sha256) 생성.
  클라우드 세션에서 태그 직접 푸시는 403이라 이 방식. 업데이터는 releases/latest의 .apk와 .apk.sha256을 읽음.

## 출시 후 할 일 (사용자 12/23 16:16 기획)
1. **다국어 지원**: 영어·일본어 우선(앱 화면, 처음 설정, 리컴파일 메뉴 ko.rs와 같은 방식의 표, 메뉴 글꼴에 일본어 글자 굽기).
2. **최적화 단계**: 사용자가 "잘 안 된다는 게임" 목록을 받아 오면 게임별로 원인 찾고 최적화(일반 실행 / 리컴파일 각각).
3. 16KB 메모리 페이지 기기에서 리컴파일 실행(사용자 결정 12/23: 배포 후): libpocketnative·libadrenotools 16KB 정렬
   (`-Wl,-z,max-page-size=16384`), 기기에서 링크하는 게임 코드(recompiler compile.rs link_command, RECOMP_LD 경로)에도 `-z max-page-size=16384`.

## 오늘(12/23) 한 기능 요약
0.8.17 키보드·Mii, 0.8.18 버튼 맵핑·단축키, 0.8.19 치트, 0.8.20 자이로·마이크, 0.8.21 amiibo, 0.8.22 와이파이 통신,
0.8.23 자이로 유지, 0.8.24 배속(토글·누르는 동안, 2/3/4/무제한), 0.8.25~26 다크/라이트 배색, 0.8.27 텍스처 필터,
0.8.28 드라이버 지우기(공통 드라이버 = 내장 Turnip), 0.8.29~32 작은 문제들(FPS 위치, A/B 배치 없앰, 한글화, 화살표),
0.9.0~0.9.2 업데이터·정식 키·배포 점검.

---

# 이어서 작업하기 (2026-12-23 08:10 KST 기준, 회사 PC에서 이어 하기)

브랜치 `claude/project-thread-favsyj`. 최신 테스트 APK **0.8.13** (커밋 4fe5ca1, 기기엔 0.8.10이 설치돼 있음):
`https://github.com/ccs21/piggy_emul/raw/4fe5ca1/test-builds/PiggyDDDS-latest-test.apk` (sha256 앞 fdced84360586d3e).
회사 PC(EeCS08)에 듀오 라이트를 연결하면 RC는 그 PC 폴더로 띄우기.

## 지금 진행 중: 일반 실행 성능을 비교 앱 이상으로 (사용자 요청 12/23 00:48~)
- 기준: 내부 해상도 **2배 고정**. 목표: 비교 앱 일반 기동과 같거나 더 나은 성능("후발주자니까").
- 비교 게임: Fish Eyes 3D, 미쿠 Project Mirai DX, 몬스터헌터 XX, 캐슬바니아.
- 비교 앱은 Azahar RF(rfandango/azahar-rf, GPL-3.0, 아드레노 전용 실험판) 코어를 쓴 앱.
- 사용자 결정: 일반 실행 코어를 RF로. 아드레노가 아닌 GPU는 정식 코어(자동 선택).
  기본 드라이버는 **기기 기본 유지**. RF 코어는 **내장 Turnip + Vulkan을 고른 게임에서만** 켜짐
  (RF + 기기 기본 Adreno 드라이버는 캐슬바니아 성 초록 깨짐, 미쿠 흰 화면).
- 결과(듀오 라이트, 내장 Turnip, 같은 장면):

  | 장면 | 비교 앱 | 0.8.5 | 0.8.10 |
  |---|---|---|---|
  | 캐슬바니아 오프닝 | 85% (1.5배) | 11% | 100% |
  | 캐슬바니아 제목 | 82% (1.5배) | 45% | 98~100% |
  | Fish Eyes 대화 | 84% (2배) | 70% | 100% |
  | 미쿠 켠 직후 | 88% (1.5배, 장면 다름) | 67~74% | 98~100% |

  화면 표시는 위아래 모두 44~46장/초. 기기가 두 화면을 GPU로 합성하는 게 한계로 보임
  (채도 1.1 색상 설정 추정). 사용자 결정: 기기 설정은 건드리지 말 것(앱 쪽에서만 해결).
- 남은 일:
  1. 사용자 점심시간 실플레이 확인(매끄러움, 아래 화면 튐, 입력 지연) — 결과 듣고 대응.
  2. 몬헌: 비교 앱에 세이브가 없어 못 잼. 비교 앱에 새 데이터 만들어도 되는지 사용자 답 대기.
  3. 실제 플레이 장면, 오래 켜 두기, 단일 화면 기기는 아직 안 봄.

## 0.8.11 (55e5186): 텍스처 교체/덤프 (사용자 요청 12/23 08:09)
- 설정 › 텍스처(게임별 가능): 텍스처 교체(custom_textures), 미리 불러오기(preload_textures), 덤프(dump_textures). 일반 실행만.
- 폴더는 Azahar와 같은 구조(사용자 지시): `Android/data/com.piggyemul.n3ds/files/load/textures/<게임 ID>/`, `.../dump/textures/<게임 ID>/`.
  AzActivity가 `AzNative.setTextureDirs("!"+경로)`로 넘김("!" = 사용자 폴더 기준이 아닌 실제 경로).
- 기기 미확인.

## 0.8.12~0.8.13 (사용자 요청 12/23 08:18~22)
- FPS 표시 두 모드 통일: 오른쪽 위, "60 fps · 100% · 45°C", 글꼴 MPLUS Rounded 1c(앱은 assets/fonts/status.ttf 부분 글꼴), 크기·위치는 엔진의
  640x480 판 기준(오른쪽 위 8px, 높이 24, 글자 15). 색만 다름: 일반 실행 초록(#7EE0B5), 리컴파일 흰색. 엔진 쪽은 engine-piggy.patch(menu.rs Status::draw, lib.rs speed 항상).
- 리컴파일 배터리·시계 표시 기본 끔(settings.rs show_clock false).
- 기기 미확인.

## RF 코어 빌드
- 서브모듈 `engine-azrf`(rfandango/azahar-rf c6b535d). 받기:
  `git submodule update --init engine-azrf && cd engine-azrf && git config submodule.active . && git submodule update --init --recursive`
  (`--depth`로는 안 받아짐)
- `AZ_VARIANT=rf AZAHAR_DIR=<RF 소스> AZ_BUILD=<빌드 폴더> bash scripts/build-azahar.sh` → `libpiggyazrf.so`
  (ENABLE_OPENGL=OFF, PIGGY_RF 정의). 정식 코어(`libpiggyaz.so`)도 따로 빌드해야 함.
  패치 둘 다 자동 적용: `patches/azahar-piggy.patch`(암호화 롬, 두 코어 공통),
  `patches/azahar-rf-piggy.patch`(RF 전용: 아래 화면은 따로 그려 표시 스레드가 복사, 밀린 프레임은
  DropFrame으로 건너뜀 → 게임이 아래 화면 vsync를 안 기다림).
- 코어 선택: `AzNative.load(dir, allowRf)` — EGL GL_RENDERER에 "Adreno"가 있고 allowRf면 RF.
  AzActivity: allowRf = 렌더러가 OpenGL ES가 아니고 드라이버가 `Drivers.BUNDLED`(내장 Turnip). CIA 설치는 항상 정식.
- RF 세이브스테이트는 `<사용자 폴더>/states-rf/`(형식이 달라 기존 states/와 분리). 게임 안 세이브는 공유.
- `scripts/check-apk.sh` 18개.
- 0.8.6~0.8.10 이력: 0.8.6 RF 첫 적용 / 0.8.7 Turnip일 때만 RF / 0.8.8 아래 화면 mailbox(속도 100%, 아래 25장/초로 기각) /
  0.8.9 아래 화면 FIFO+따로 그리기(아래 49장/초, 속도 76%로 기각) / 0.8.10 + 밀린 프레임 건너뛰기(채택).

## 같은 날 끝낸 것(0.8.3~0.8.5)
- 3D 배너(듀얼 화면 아래 화면), 아래 화면 배경 그림, 버전 표시, 게임 카드 정리, 롬 폴더 관리,
  마법사 버튼 고정, 일반 실행 끝내기 두 번 누르기, 아래 화면 터치 시 키 안 먹던 문제(목록·게임·게임 메뉴, 882f54d에서 확인).
- Vulkan 1.1 미만 드라이버(R8 on 610)는 기기 기본으로 폴백.

---

# (이전) 이어서 작업하기 (2026-12-22 16:20 KST 기준)

브랜치 `claude/project-thread-favsyj` (ccs21/piggy_emul). 최신 테스트 APK **0.7.4** (커밋 0b4f393):
`test-builds/PiggyDDDS-latest-test.apk` (Git LFS). 푸시 직후엔 캐시 때문에 옛 파일이 올 수 있으니
`https://github.com/ccs21/piggy_emul/raw/<커밋>/test-builds/PiggyDDDS-latest-test.apk` 처럼 커밋을 지정해서 받기.

## 빌드
- 리컴파일 엔진: 서브모듈 `engine`(pocket-native 0.7.5, d16a3f8) + `patches/engine-piggy.patch`.
  패치 다시 만들기: `cd engine && git add -A <경로> && git diff --cached --binary d16a3f8 > ../patches/engine-piggy.patch`
  빌드: `source ~/android/env.sh; bash scripts/build-native.sh`
- 일반 실행 엔진(Azahar): `AZAHAR_DIR=<azahar 소스> AZ_BUILD=<빌드 폴더> bash scripts/build-azahar.sh`
  Azahar 코어 수정은 `patches/azahar-piggy.patch`(스크립트가 자동 적용): 암호화 롬 읽는 순간 복호화,
  "암호화 표시만 남은 풀린 롬" 평문 처리.
- 앱: `./gradlew assembleRelease`, 버전은 app/build.gradle.kts의 기본 versionName.
- 메뉴 글꼴: `python3 engine/tools/bake_font.py MPLUSRounded1c-Medium.ttf engine/assets/fonts/menu.font GowunDodum-Regular.ttf`
  (google/fonts에서 받음). faces 0,1 = 15/13(상태 표시 등), 2,3,4 = 40/32/48(메뉴 전용, 반 크기로 그림).

## 오늘(12/22) 끝낸 것
- 0.6.3~0.6.4: 암호화 롬 일반 실행(FE 각성, SRW BX 켜짐). 실패하면 이유 대화상자.
- 0.6.5~0.7.4: 리컴파일 게임 중 메뉴를 앱 설정 모양으로(화면 전체, 카드, 분홍 테두리, 큰 글자),
  터치 조작(누르기, 밀기, 제목/키 줄 누르면 뒤로), 상태 저장 맨 위, 차 있는 슬롯 덮어쓰기 확인.
- 0.6.8: 리컴파일 오른쪽 스틱 기본 C스틱(ZL/ZR = L2/R2).
- 0.6.9~0.7.1: 일반 실행 게임 메뉴 = 앱 설정 화면(AzMenuActivity, :az 프로세스). 상태 저장·불러오기 맨 위,
  슬롯은 하위 화면. 메뉴 닫으면 config.ini 다시 쓰고 reloadSettings.

## 다음 할 일: 리컴파일 메뉴 설정 분류 바꾸기 (사용자 요청 12/22 16:19, 계획만 세워 둠)
사용자: "리컴파일쪽 설정의 분류를 바꿀 수 있어?" → 앱 설정과 같은 카테고리로.

메인: 상태 저장, 상태 불러오기, 상태 슬롯 / 계속하기, 설정, 멀티플레이, 이 게임 / 리셋, 끝내기
설정: 디스플레이, 오디오, 게임패드, 그래픽, 시스템, 성능 (앱과 같은 이름·순서)

항목 배치 (`engine/frontend/src/menu.rs`의 `every()`; Toggle 0~38이 한 번씩만 나와야 함)
- 디스플레이
  - 바로 적용(리듬게임용 묶음은 사용자가 예전과 같은 묶음을 원함 → 디스플레이 맨 위에 그대로 두는 걸 먼저 제안):
    Toggle 0, 29, 30, 37, SoundSync, 38, FrameSkip
  - 배치와 필터: Layout, SmallCorner, SmallSize, SmallSolid, EditLayout, Open(Filters), OwnScreens, SetDefault
  - 화면: Aspect, Widescreen, Resolution, Smooth, Stretch, Interpolate, Rotation
  - 오버레이: ShowFps, ShowClock, ShowBuilding, ShowSaving
- 오디오: Toggle 37(저지연 사운드), SoundSync (바로 적용 묶음과 겹치면 어느 쪽에 둘지 사용자에게 확인)
- 게임패드(Page::Controls): Open(Buttons), Open(Sticks), Open(Shortcuts), Buttons / 터치: TouchControls,
  EditControls, TouchSpeed, Cursor / 기울기: ReverseTiltX, ReverseTiltY
- 그래픽: Renderer, GpuDriver, ImportDriver / 재시작 후 적용: Toggle 12~18, 31, 19~22, 28, 33
- 시스템: 재시작 후 적용: Language, Region, Name, Toggle 32 / 본체: PlayCoins
- 성능: 속도: FrameCap, Toggle 36, Power, FastForward / Open(Hacks)=1~11, Open(Cpu)=23,24,34,35,
  Open(Loading)=25~27 / 맨 아래: Restart, Compatible, Defaults

코드 작업
1. `Page`에 Display, Audio, Performance 추가(Device, Advanced는 정리). `parent()`, `heading()`, `label()`,
   `help()`(Field::Open 설명), `ko.rs` 번역. 새 한글이 있으면 메뉴 글꼴 다시 굽기.
2. 테스트(PAGES 목록, `parent().parent() == Main`, "Speed"/"Graphics" 직접 찾는 부분) 고치기,
   Toggle 0~38이 한 번씩 나오는지 테스트 추가.
3. 초안: `docs/wip/menu-categories-draft.diff` = 메인에 카테고리를 바로 늘어놓는 다른 안(설정 단계 없음).
   빌드는 됐지만 기기 확인 안 함. `git apply docs/wip/menu-categories-draft.diff`로 patches 파일에 얹어서 씀.
   위 계획(설정 아래 카테고리)과 다르니 쓸 부분만 가져올 것.

기기 확인: MHXX 리컴파일 모드에서 새 화면을 위 표와 하나씩 맞춰 빠진 항목 찾기, 터치·패드로
설정 › 디스플레이 › 필터까지 들어갔다 나오기, 값 하나 바꿨다 되돌리기, 다시 켜도 설정 유지.

## 남은 작은 것 (급하지 않음)
- 리컴파일 메뉴: 관성 스크롤 없음, 터치인데 "A 한 번 더" 문구, 하위 화면이 살짝 내려간 채 열림(↑ 표시),
  한글이 앱보다 가늚(굵은 한글 글꼴 필요), 게임 중 가상 Select 버튼과 온도 표시 겹침.
- 미확인: 차 있는 슬롯 "덮어쓸까요?" 확인, C스틱·ZL/ZR 게임 안 반응(사냥터 카메라), 리컴파일 끝내기 후 세이브 유지.
- 끝내기 때 리컴파일 엔진 FORTIFY(destroyed mutex) 비정상 종료: 원본 엔진에도 있음, 사용자는 신경 안 씀.
- 일반 실행 속도 최적화는 맨 뒤로(사용자 결정). 느린 게임은 리컴파일 모드로.
- 시험용 세이브스테이트: SRW BX 일반 실행 슬롯 2(테스트 때 만든 것, 지울지 사용자 확인 필요).

## 기기 연결
- 집: 듀오 라이트가 JW-Home(`E:\클로드 작업`)에 연결. 회사: EeCS08(`C:\asdasd`).
- 스크린샷은 PC 폴더에만(공개 저장소에 올리지 않음).

---
# 예전 기록 (2026-12-21)

브랜치: `claude/project-thread-favsyj` (ccs21/piggy_emul). 최신 테스트 APK는 항상
`test-builds/PiggyDDDS-latest-test.apk` (Git LFS, 지금 0.2.9).
기기에서 받기: https://github.com/ccs21/piggy_emul/raw/claude/project-thread-favsyj/test-builds/PiggyDDDS-latest-test.apk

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
- 엔진: `bash scripts/build-native.sh` (patches/engine-*.patch 자동 적용)
- Azahar 코어: `AZAHAR_DIR=engine-az AZ_BUILD=<빌드폴더> JOBS=3 bash scripts/build-azahar.sh`
- APK: `./gradlew assembleRelease`
- Maven Central이 429를 내면 piggy/build-cache/gradle-init-mirror.gradle 을 ~/.gradle/init.d/ 에.

## 지켜야 할 것
- 키·시스템 파일·롬·닌텐도 폰트는 앱/저장소에 넣지 않음(사용자가 가져오기).
- Azahar 이름·로고를 앱 이름/아이콘에 쓰지 않음. 판정 코드 건드리지 않음.
- 기기에서 앱 삭제/데이터 삭제 금지. 비교용 앱 백업 폴더는 읽기 전용.
