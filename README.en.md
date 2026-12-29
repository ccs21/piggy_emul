# Piggy DDDS

[한국어](README.md) | **English** | [日本語](README.ja.md)

A 3DS emulator for low-end Android devices. You choose how each game runs.

- **Standard mode** (default): starts right away with no recompiling. It carries a slimmed-down
  [Azahar](https://github.com/azahar-emu/azahar) (GPL-3.0) core, and uses the
  [Azahar-RF](https://github.com/rfandango/azahar-rf) core on Adreno GPUs. Pick the graphics driver from the
  device default or the built-in Turnip (Azahar v53), or add your own.
- **Recompiled mode**: the first time you start a ROM, its game code is recompiled on this device, and from
  then on the game runs fast from that code. Engine: [Pocket Native](https://github.com/ccs21/pocket-native-w-dlc)
  (Zakuro + 3dsrecomp, MIT)

Both modes share game saves, the virtual pad layout, button mapping and shortcuts, cheats and amiibo.
Save states are separate for each mode.

The app is available in Korean, English and Japanese. It follows the device language, and you can also pick
one in Settings › System › App language.

## Install

Download `PiggyDDDS-X.Y.Z.apk` from [Releases](https://github.com/ccs21/piggy_emul/releases/latest) and install it.
It runs on Android 11 or later, 64-bit (arm64) devices. On first launch you set region and language, screen,
graphics, ROM folders and permissions step by step. After that the app checks GitHub Releases and tells you about
updates (Settings › Updates · About).

Only use ROMs you dumped yourself from games you own. This app contains no games, system files or firmware.

### Changing the Vulkan driver in Standard mode

Leave the driver ZIP for your GPU intact. Open the app’s **Settings › Graphics › Install driver** and pick
the ZIP. This selects it for all games unless a game has its own driver setting. If something goes wrong,
tap **GPU driver** until **Device default** appears, then restart the game.

If you compare builds, [Driver Driver](https://github.com/chosen-man/driver-driver/blob/main/docs/start/en.md) can help you
organize the ZIPs and record which version worked for each game.

## Launcher integration (ES-DE etc.)

```
%EMULATOR_PIGGY% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%
```
`com.piggyemul.n3ds/.PlayActivity` accepts `content://` URIs and file paths. It checks for updates before starting
the game (up to 2 seconds, skipped when offline).

## Build

Requires: Rust (`aarch64-linux-android` target), Android SDK 34, NDK r27c, JDK 17.

```bash
git submodule update --init --recursive
export ANDROID_NDK_HOME=/path/to/ndk
AZAHAR_DIR=engine-az bash scripts/build-azahar.sh          # standard mode core
AZ_VARIANT=rf AZAHAR_DIR=engine-azrf bash scripts/build-azahar.sh
LLVM_ZIP=/path/to/llvm-18.1.8-android.zip bash scripts/build-native.sh   # recompile engine
./gradlew assembleRelease
bash scripts/check-apk.sh
```

Release signing uses `PIGGY_KEYSTORE`, `PIGGY_KEYSTORE_PASS` and `PIGGY_KEY_ALIAS` from `keystore.properties`
(not in the repository). Without it the build is signed with the debug key.

Releases: push `release/PiggyDDDS-X.Y.Z.apk` and `release/notes-X.Y.Z.md` and GitHub Actions creates release `vX.Y.Z`.

Translations: the app's texts are in `tools/i18n/app.tsv` (Korean, English, Japanese), and
`python3 tools/i18n/build.py` generates `app/src/main/assets/i18n/`.

## License

GPL-3.0. Licenses for the bundled open source software and fonts are in the app under Settings › Updates · About ›
Open source licenses. Nintendo 3DS is a trademark of Nintendo. This project is not affiliated with Nintendo.
