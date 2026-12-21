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
        getIntent().putExtra("lang", java.util.Locale.getDefault().getLanguage());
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
        String source = getIntent().getStringExtra("rom");
        if (game == null || source == null) {
            return;
        }
        File link = new File(game, "game.3ds");
        try {
            String target;
            Uri uri = Uri.parse(source);
            if ("content".equals(uri.getScheme())) {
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
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    String rom = getIntent().getStringExtra("rom");
                    if (rom != null && rom.startsWith("content:")) {
                        again.setData(Uri.parse(rom));
                    }
                    startActivity(again);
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
