package io.github.pocketnative;

import android.app.NativeActivity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.util.Log;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 게임 하나를 별도 프로세스(:game)에서 실행하는 NativeActivity. 포켓네이티브의 Game.java를
 * Piggy 3DS에 맞게 고친 것(원본 MIT, whovian64 / ccs21).
 *
 * 엔진(libpocketnative.so)은 "game" extra의 폴더에서 game.3ds를 연다. Piggy는 롬을 복사하지
 * 않고, SD카드의 롬(SAF content URI)을 이 프로세스에서 열어 둔 뒤 game.3ds를
 * /proc/self/fd/N 심볼릭 링크로 만든다. 그래서 롬은 SD카드에 그대로 있고, 세이브·설정만
 * 게임 폴더에 생긴다. JNI 이름 때문에 패키지는 io.github.pocketnative 그대로 둔다.
 */
public final class Game extends NativeActivity {
    private static final String TAG = "PiggyGame";
    /** 엔진이 게임을 다 쓸 때까지 롬을 열어 둔다(프로세스가 끝나면 함께 닫힘). */
    private static ParcelFileDescriptor rom;

    @Override
    protected void onCreate(Bundle state) {
        getIntent().putExtra("lang", com.piggyemul.n3ds.L.getLang());
        String orientation = getIntent().getStringExtra("orientation");
        if ("portrait".equals(orientation)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
        } else if ("landscape".equals(orientation)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        linkRom();
        try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "playing"))) {
            out.write(String.valueOf(getIntent().getStringExtra("game")).getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
        super.onCreate(state);
        hideBars();
    }

    /** 게임 폴더의 game.3ds를 롬으로 이어 준다: content URI면 열어 둔 fd, 파일이면 그 경로. */
    private void linkRom() {
        String game = getIntent().getStringExtra("game");
        String root = getIntent().getStringExtra("root");
        String source = getIntent().getStringExtra("rom");
        if (game == null || root == null || source == null) {
            return;
        }
        // 엔진 0.7은 롬을 <root>/roms/<id>.3ds 에서 연다
        File folder = new File(game);
        File link = new File(root, "roms/" + folder.getName() + ".3ds");
        link.getParentFile().mkdirs();
        try {
            String target;
            File decrypted = new File(folder, "game.3ds");
            Uri uri = Uri.parse(source);
            if (decrypted.isFile() && decrypted.length() > 0 && !isLink(decrypted)) {
                // 암호화된 롬은 빌드 때 복호화한 사본을 쓴다
                target = decrypted.getPath();
            } else if ("content".equals(uri.getScheme())) {
                if (rom == null) {
                    rom = getContentResolver().openFileDescriptor(uri, "r");
                }
                target = "/proc/self/fd/" + rom.getFd();
            } else {
                target = "file".equals(uri.getScheme()) ? uri.getPath() : source;
            }
            link.delete();
            Os.symlink(target, link.getPath());
        } catch (Exception e) {
            Log.e(TAG, "롬을 열 수 없음: " + source, e);
        }
        // 합쳐서 리컴파일한 업데이트: 엔진은 롬 옆의 <id>.update.3ds를 읽는다
        File update = new File(folder, "game.update.3ds");
        File updateLink = new File(root, "roms/" + folder.getName() + ".update.3ds");
        updateLink.delete();
        if (update.isFile()) {
            try {
                Os.symlink(update.getPath(), updateLink.getPath());
            } catch (Exception e) {
                Log.e(TAG, "업데이트를 이을 수 없음", e);
            }
        }
        // 시험용 엔진 스위치: adb로 Android/data/<앱>/files/env.txt 에 NAME=value 줄을 넣으면 엔진에 넘긴다(파일이 없으면 아무것도 안 함)
        File external = getExternalFilesDir(null);
        File env = external == null ? null : new File(external, "env.txt");
        if (env != null && env.isFile()) {
            try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(env))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    int eq = line.indexOf('=');
                    if (line.isEmpty() || line.startsWith("#") || eq <= 0) {
                        continue;
                    }
                    Os.setenv(line.substring(0, eq).trim(), line.substring(eq + 1).trim(), true);
                    Log.i(TAG, "env.txt: " + line);
                }
            } catch (Exception e) {
                Log.e(TAG, "env.txt를 읽을 수 없음", e);
            }
        }
        // DLC: 게임 폴더의 dlc/ (엔진 기본값은 롬 옆 dlc/라 게임마다 따로 쓰려면 직접 알려 준다)
        File dlc = new File(folder, "dlc");
        try {
            if (dlc.isDirectory()) {
                Os.setenv("ZAKURO_DLC", dlc.getPath(), true);
            } else {
                Os.unsetenv("ZAKURO_DLC");
            }
        } catch (Exception e) {
            Log.e(TAG, "DLC 폴더를 알릴 수 없음", e);
        }
    }

    private static boolean isLink(File file) {
        try {
            return android.system.OsConstants.S_ISLNK(android.system.Os.lstat(file.getPath()).st_mode);
        } catch (Exception e) {
            return false;
        }
    }

    /** 엔진 0.7: 드라이버 고르기 결과를 게임 메뉴에 알린다(Piggy는 앱 설정에서 드라이버를 관리). */
    private static native void driverPicked(int outcome, String name);

    /** 엔진 0.7이 부른다: Piggy는 드라이버를 앱 설정에서 넣으므로 "아무것도 안 함"으로 답한다. */
    public void pickDriver() {
        runOnUiThread(() -> driverPicked(0, null));
    }

    /** 엔진 0.7이 부른다: 로컬 무선은 Piggy에서 아직 안 씀. */
    public void wireless(boolean on) {
    }

    /**
     * the display's mode at its size refreshing at least so many times a
     * second, the fastest where none does, from the game's thread; 0 for the
     * one the system picks. (upstream Pocket Native, MIT)
     */
    public void refreshAt(float rate) {
        runOnUiThread(() -> {
            android.view.Display display = getDisplay();
            if (display == null) {
                return;
            }
            android.view.Display.Mode current = display.getMode();
            android.view.Display.Mode chosen = null;
            for (android.view.Display.Mode mode : rate > 0 ? display.getSupportedModes() : new android.view.Display.Mode[0]) {
                if (mode.getPhysicalWidth() != current.getPhysicalWidth() || mode.getPhysicalHeight() != current.getPhysicalHeight()) {
                    continue;
                }
                boolean enough = mode.getRefreshRate() >= rate - 1;
                if (chosen == null
                        || enough && (chosen.getRefreshRate() < rate - 1 || mode.getRefreshRate() < chosen.getRefreshRate())
                        || !enough && chosen.getRefreshRate() < rate - 1 && mode.getRefreshRate() > chosen.getRefreshRate()) {
                    chosen = mode;
                }
            }
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            int id = chosen == null ? 0 : chosen.getModeId();
            if (attributes.preferredDisplayModeId != id) {
                attributes.preferredDisplayModeId = id;
                getWindow().setAttributes(attributes);
            }
        });
    }

    @Override
    protected void onStop() {
        SecondScreen.hide(this);
        super.onStop();
    }

    @Override
    protected void onStart() {
        super.onStart();
        SecondScreen.back(this);
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            hideBars();
        }
    }

    private void hideBars() {
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) {
            bars.hide(WindowInsets.Type.systemBars());
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
    }

    /**
     * 게임 스레드에서 게임을 끝낸다. 코드 3은 "다시 시작"(메뉴의 Reset): 이 프로세스가 끝난 뒤
     * Piggy가 같은 게임을 다시 켠다.
     */
    public void finishWith(final int code) {
        final CountDownLatch done = new CountDownLatch(1);
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (code == 3) {
                    Intent again = new Intent("com.piggyemul.n3ds.REPLAY")
                            .setClassName(getPackageName(), "com.piggyemul.n3ds.MainActivity")
                            .putExtra("rom", getIntent().getStringExtra("rom"))
                            .putExtra("fromLauncher", getIntent().getBooleanExtra("fromLauncher", false))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    String rom = getIntent().getStringExtra("rom");
                    if (rom != null && rom.startsWith("content:")) {
                        again.setData(Uri.parse(rom));
                    }
                    startActivity(again);
                } else if (getIntent().getBooleanExtra("fromLauncher", false)) {
                    // 런처에서 켠 게임: 앱까지 닫아 런처로 돌아간다
                    com.piggyemul.n3ds.Launch.exitToLauncher(Game.this);
                }
                finish();
                done.countDown();
            }
        });
        try {
            done.await(1, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
    }
}
