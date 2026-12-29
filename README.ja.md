# Piggy DDDS

[한국어](README.md) | [English](README.en.md) | **日本語**

低スペックのAndroid端末向けの3DSエミュレーターです。ゲームごとに実行方式を選べます。

- **通常実行**(標準): リコンパイルせずにすぐ起動します。[Azahar](https://github.com/azahar-emu/azahar)(GPL-3.0)
  のコアを軽量化して内蔵し、Adreno GPUでは[Azahar-RF](https://github.com/rfandango/azahar-rf)のコアを使います。
  グラフィックドライバは端末標準と内蔵のTurnip(Azahar v53)から選べ、ドライバを追加することもできます。
- **リコンパイル実行**: ROMを初めて起動するときにこの端末でゲームのコードをリコンパイルしておき、次からはその
  コードで高速に動かします。エンジン: [Pocket Native](https://github.com/ccs21/pocket-native-w-dlc)(Zakuro + 3dsrecomp、MIT)

2つの方式で、ゲームのセーブ、仮想パッドの配置、ボタン割り当て・ショートカット、チート、amiiboを共有します。
ステートセーブは方式ごとに別です。

アプリは韓国語・英語・日本語に対応しています。端末の言語に合わせて表示され、設定 › システム › アプリの言語で
選ぶこともできます。

## インストール

[リリース](https://github.com/ccs21/piggy_emul/releases/latest)から `PiggyDDDS-X.Y.Z.apk` をダウンロードして
インストールしてください。Android 11以降、64ビット(arm64)の端末で動きます。初回起動時に地域・言語、画面、
グラフィック、ROMフォルダ、権限を順番に設定します。その後のアップデートは、アプリがGitHubのリリースを確認して
お知らせします(設定 › アップデート・情報)。

ROMは自分が持っているゲームから自分でダンプしたものだけを使ってください。このアプリにはゲーム、システム
ファイル、ファームウェアは含まれていません。

### 通常実行でVulkanドライバを切り替える

端末に合うドライバのZIPを解凍せず、アプリの「設定 › グラフィック › ドライバをインストール」で選びます。
インストールすると共通のドライバに設定されます。ゲームごとに指定したドライバがあれば、そちらが優先されます。
不具合が出たら「GPUドライバ」をタップして「端末標準」に戻し、ゲームを再起動してください。

複数のバージョンを試すときは、[Driver Driver](https://github.com/chosen-man/driver-driver/blob/main/docs/start/ja.md)でZIPを整理し、ゲームごとに動作結果を記録できます。

## ランチャー連携(ES-DEなど)

```
%EMULATOR_PIGGY% %ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%
```
`com.piggyemul.n3ds/.PlayActivity` が `content://` URIとファイルパスを受け取ります。ゲームを起動する前に
アップデートを確認します(最大2秒、オフラインなら省略)。

## ビルド

必要なもの: Rust(`aarch64-linux-android` ターゲット)、Android SDK 34、NDK r27c、JDK 17。

```bash
git submodule update --init --recursive
export ANDROID_NDK_HOME=/path/to/ndk
AZAHAR_DIR=engine-az bash scripts/build-azahar.sh          # 通常実行のコア
AZ_VARIANT=rf AZAHAR_DIR=engine-azrf bash scripts/build-azahar.sh
LLVM_ZIP=/path/to/llvm-18.1.8-android.zip bash scripts/build-native.sh   # リコンパイルエンジン
./gradlew assembleRelease
bash scripts/check-apk.sh
```

リリース署名は `keystore.properties`(リポジトリには含めません)の `PIGGY_KEYSTORE`、`PIGGY_KEYSTORE_PASS`、
`PIGGY_KEY_ALIAS` で行います。ない場合はデバッグキーで署名されます。

リリース: `release/PiggyDDDS-X.Y.Z.apk` と `release/notes-X.Y.Z.md` をプッシュすると、GitHub Actionsが
リリース `vX.Y.Z` を作ります。

翻訳: アプリの文言は `tools/i18n/app.tsv`(韓国語・英語・日本語)にあり、`python3 tools/i18n/build.py` が
`app/src/main/assets/i18n/` を生成します。

## ライセンス

GPL-3.0。同梱しているオープンソースとフォントのライセンスは、アプリの 設定 › アップデート・情報 ›
オープンソースライセンス で確認できます。Nintendo 3DSは任天堂の商標であり、このプロジェクトは任天堂とは
関係ありません。
