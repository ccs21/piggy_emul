package io.github.pocketnative;

import com.piggyemul.n3ds.L;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.IBinder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.os.ResultReceiver;
import android.os.StatFs;
import android.system.ErrnoException;
import android.system.Os;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 기기에서 롬을 리컴파일하는 서비스(별도 프로세스 :builder). 포켓네이티브 Builder.java(MIT)를
 * Piggy 3DS에 맞게 고친 것: 한 번에 게임 하나, 결과 폴더는 games/.built-<title id>로 남기고
 * Piggy(Library.settle)가 가져간다. JNI 이름 때문에 패키지는 io.github.pocketnative 그대로.
 */
public final class Builder extends Service {
    static {
        System.loadLibrary("pocketnative");
    }

    /** "blocked", "warned" or "fine", how many files at once, and why, a line each. */
    static native String judge();

    /** Piggy(Kotlin)에서 부르는 judge(). */
    public static String judgeText() {
        return judge();
    }

    /** the error, or null when it built. */
    private static native String build(String[] paths, int jobs, boolean precache, Builder listener);

    /** Piggy: DLC .cia를 게임의 dlc 폴더에 엔진이 읽는 모양으로 푼다. 오류 문구, 성공이면 null. */
    private static native String unpackDlc(String cia, String out, String keys);

    /** 리컴파일하는 게임의 타이틀 ID(업데이트·DLC를 찾는 데 씀), 모르면 null. */
    private String titleId;

    /**
     * 보관한 DLC(Extras)를 게임 폴더의 dlc/에 푼다. 전에 푼 것은 지우고 새로.
     * 실패한 것은 오류 문구를 모아 돌려준다(없으면 null).
     */
    private String unpackDlcs(String game, File into, String keys) {
        java.util.List<File> dlcs = com.piggyemul.n3ds.Extras.INSTANCE.dlcFiles(this, game);
        Files.deleteAll(into);
        if (dlcs.isEmpty()) {
            return null;
        }
        StringBuilder failed = new StringBuilder();
        for (File cia : dlcs) {
            note("== unpacking the DLC " + cia.getName());
            String error = unpackDlc(cia.getPath(), into.getPath(), keys == null ? "" : keys);
            if (error != null) {
                note(error);
                failed.append(cia.getName()).append(": ").append(error).append('\n');
            }
        }
        return failed.length() == 0 ? null : failed.toString();
    }

    static final String LLVM = "18.1.8";
    /** the zip's SHA-256, it being a program the app runs, packed in the app. */
    private static String LLVM_SHA256 = null;
    private static final String CHANNEL = "build";
    private static final int SHOWN = 1;
    private static final long LOG_LIMIT = 4 << 20;

    private static volatile boolean busy;
    private Notification.Builder shown;
    private long lastShown;
    private Writer log;
    private long logged;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // DLC만 풀기(리컴파일해 둔 게임에 DLC를 새로 넣었을 때): 게임 폴더의 dlc/만 다시 만든다
        if (intent != null && intent.getStringExtra("dlcOnly") != null && !busy) {
            busy = true;
            final ResultReceiver told = intent.getParcelableExtra("receiver");
            final String game = intent.getStringExtra("titleId");
            final File into = new File(intent.getStringExtra("dlcOnly"), "dlc");
            final String keys = intent.getStringExtra("keys");
            new Thread(() -> {
                String error = unpackDlcs(game, into, keys);
                Bundle done = new Bundle();
                done.putString("error", error);
                if (told != null) {
                    told.send(FINISHED, done);
                }
                busy = false;
                stopSelf();
            }).start();
            return START_NOT_STICKY;
        }
        ArrayList<String> roms = intent == null ? null : intent.getStringArrayListExtra("roms");
        if (busy || roms == null || roms.isEmpty()) {
            return START_NOT_STICKY;
        }
        busy = true;
        ArrayList<String> names = intent.getStringArrayListExtra("names");
        receiver = intent.getParcelableExtra("receiver");
        count = roms.size();
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, L.t("게임 최적화"), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent().setClassName(this, "com.piggyemul.n3ds.MainActivity"), PendingIntent.FLAG_IMMUTABLE);
        shown = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(com.piggyemul.n3ds.R.drawable.ic_stat_build)
                .setContentTitle(L.t("게임 최적화 중"))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        startForeground(SHOWN, shown.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        String keys = intent.getStringExtra("keys");
        titleId = intent.getStringExtra("titleId");
        int jobs = intent.getIntExtra("jobs", 1);
        precache = intent.getBooleanExtra("precache", true);
        File games = new File(intent.getStringExtra("games"));
        // without it the phone sleeps with its screen off and the build with it
        PowerManager.WakeLock awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "piggy:build");
        awake.acquire(12 * 60 * 60 * 1000L);
        final boolean background = intent.getBooleanExtra("background", false);
        optFlags = intent.getStringExtra("opt") == null ? "-O1" : intent.getStringExtra("opt");
        new Thread(() -> {
            // 게임과 같이 돌 때는 가장 낮은 우선순위로: 컴파일러 스레드들도 이 값을 물려받는다.
            if (background) {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_LOWEST);
            }
            int built = 0;
            StringBuilder failed = new StringBuilder();
            try {
                games.mkdirs();
                log = new FileWriter(buildLog(games));
            } catch (IOException ignored) {
            }
            File tools = null;
            try {
                tools = toolchain();
            } catch (IOException | ErrnoException error) {
                note(error.toString());
                name = "The C compiler";
                failed.append(name).append(": ").append(error.getMessage()).append('\n');
                Bundle done = said();
                done.putString("error", error.getMessage());
                tell(GAME_DONE, done);
            }
            for (index = 0; tools != null && index < count; index++) {
                name = names.get(index);
                shown.setContentTitle(L.f("{0} 최적화 중", name));
                note("== " + name);
                String error = run(Uri.parse(roms.get(index)), name, tools, keys, jobs, games);
                if (error == null) {
                    built++;
                } else {
                    failed.append(name).append(": ").append(error).append('\n');
                }
                Bundle done = said();
                done.putString("error", error);
                tell(GAME_DONE, done);
            }
            try {
                if (log != null) {
                    log.close();
                }
            } catch (IOException ignored) {
            }
            shareLog(buildLog(games));
            String title = built == count ? L.f("{0} 최적화 완료", name) : L.f("{0} 최적화 실패", name);
            String words = failed.length() == 0 ? L.t("이제 바로 실행됩니다") : failed + L.t("로그: 다운로드 폴더의 piggy-build.log");
            shown.setOngoing(false).setProgress(0, 0, false).setSmallIcon(built == count ? com.piggyemul.n3ds.R.drawable.ic_stat_build_done : com.piggyemul.n3ds.R.drawable.ic_stat_build)
                    .setContentTitle(title).setContentText(words).setStyle(new Notification.BigTextStyle().bigText(words));
            stopForeground(STOP_FOREGROUND_DETACH);
            manager.notify(SHOWN, shown.build());
            Bundle finished = said();
            finished.putInt("built", built);
            tell(FINISHED, finished);
            if (awake.isHeld()) {
                awake.release();
            }
            busy = false;
            stopSelf();
        }).start();
        return START_NOT_STICKY;
    }

    /** what the launcher's build page hears: the game, of how many, and how it goes. */
    private static final int PROGRESS = 1, GAME_DONE = 2, FINISHED = 3;
    private ResultReceiver receiver;
    private static String optFlags = "-O1";
    /** the shaders a game's models need listed, for it to build them when it first starts. */
    private boolean precache = true;
    private volatile int index, count;
    private volatile String name = "";

    private Bundle said() {
        Bundle data = new Bundle();
        data.putInt("index", index);
        data.putInt("count", count);
        data.putString("name", name);
        return data;
    }

    private void tell(int code, Bundle data) {
        if (receiver != null) {
            receiver.send(code, data);
        }
    }

    private String run(Uri rom, String name, File tools, String keys, int jobs, File games) {
        File work = new File(getNoBackupFilesDir(), "build");
        File out = new File(games, ".building");
        try {
            Files.deleteAll(work);
            Files.deleteAll(out);
            if (!work.mkdirs() || !out.mkdirs()) {
                return "could not make the folders to build in";
            }
            File game;
            if ("file".equals(rom.getScheme())) {
                // a game in the list built again: from its own copy, with
                // what playing it taught, the places it interpreted and the
                // shaders it built, where the kit reads them
                game = new File(rom.getPath());
                File folder = game.getParentFile();
                // 엔진 0.7 배치: 빌드 폴더는 Pocket Native/games/<id>, 플레이 기록은 saves/<id>
                String id = folder.getName();
                File kitRoot = new File(out, "Pocket Native");
                File[][] learned = {
                        {new File(folder, "title.hints"), new File(kitRoot, "games/" + id + "/title.hints")},
                        {new File(getFilesDir(), "saves/" + id + "/shaders.txt"), new File(kitRoot, "saves/" + id + "/shaders.txt")},
                        {new File(folder, "data/shaders.txt"), new File(kitRoot, "saves/" + id + "/shaders.txt")},
                };
                for (File[] pair : learned) {
                    if (pair[0].isFile() && !pair[1].exists()) {
                        try (InputStream in = new java.io.FileInputStream(pair[0])) {
                            Files.copyFile(in, pair[1]);
                        }
                    }
                }
                if (new StatFs(work.getPath()).getAvailableBytes() < (3L << 30) + game.length()) {
                    return "not enough free storage, building it again needs " + ((3L << 30) + game.length()) / (1 << 30) + " GB";
                }
            } else {
                try (ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(rom, "r")) {
                    if (fd == null) {
                        return "could not open the game";
                    }
                    // the game copied in, the C and what it compiles to, and
                    // the game decrypted when it is encrypted, besides the
                    // game copied out
                    long size = fd.getStatSize();
                    long needed = 2 * size + (3L << 30);
                    if (new StatFs(work.getPath()).getAvailableBytes() < needed || new StatFs(out.getPath()).getAvailableBytes() < size) {
                        return "not enough free storage, building it needs " + (needed + size) / (1 << 30) + " GB";
                    }
                    // a copy of its own to build from, by a name that keeps
                    // its kind: the picked file opens only through the
                    // descriptor given for it, not again by its path
                    String kind = name.contains(".") ? name.substring(name.lastIndexOf('.')).toLowerCase() : ".3ds";
                    game = new File(work, "game" + kind);
                    try (InputStream in = new java.io.FileInputStream(fd.getFileDescriptor()); OutputStream to = new FileOutputStream(game)) {
                        byte[] buffer = new byte[4 << 20];
                        long copied = 0;
                        int read;
                        while ((read = in.read(buffer)) > 0) {
                            to.write(buffer, 0, read);
                            copied += read;
                            show(L.t("롬 읽는 중"), (int) (copied >> 20), (int) Math.max(1, size >> 20));
                        }
                    }
                }
            }
            // 보관한 업데이트가 있으면 합쳐서 리컴파일한다(엔진이 고른 업데이트 목록 파일로 받음)
            String picks = com.piggyemul.n3ds.Extras.INSTANCE.picks(this, titleId);
            String picked = "";
            int updateVersion = 0;
            if (picks != null) {
                File list = new File(work, "picks.txt");
                try (OutputStream to = new FileOutputStream(list)) {
                    to.write(picks.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                picked = list.getPath();
                updateVersion = com.piggyemul.n3ds.Extras.INSTANCE.updateVersion(this, titleId);
                note("== with the update kept for it, " + com.piggyemul.n3ds.Extras.INSTANCE.versionText(updateVersion));
            }
            String[] paths = {game.getPath(), out.getPath(), getFilesDir().getPath(), new File(work, "kit").getPath(), keys == null ? "" : keys, tools.getPath(), picked};
            // 기기 리컴파일은 -O1(뒤에 오는 -O가 이김): -O2보다 컴파일이 훨씬 빠르고 clang 메모리도 적게 쓴다.
            try {
                android.system.Os.setenv("PIGGY_OPT", optFlags, true);
                // 파일당 명령어 수를 줄여 clang 하나의 메모리를 줄이고 동시에 더 많이 돌린다
                android.system.Os.setenv("RECOMP_FILE_SIZE", "6000", true);
            } catch (Exception ignored) {
            }
            String error = build(paths, jobs, precache, this);
            if (error != null) {
                note(error);
                return error;
            }
            // 엔진 0.7 배치: Pocket Native/games/<id>(빌드), roms/<id>.3ds(복호화·정리된 롬)
            File kitOut = new File(out, "Pocket Native");
            File[] built = new File(kitOut, "games").listFiles((dir, file) -> !"download-play".equals(file) && new File(dir, file).isDirectory());
            if (built == null || built.length != 1) {
                return "the build left no game";
            }
            // 롬 사본은 Piggy 방식대로 게임 폴더의 game.3ds로(암호화 롬이 아니면 settle에서 지우고 SD 원본을 씀)
            File romCopy = new File(kitOut, "roms/" + built[0].getName() + ".3ds");
            if (romCopy.isFile() && !romCopy.renameTo(new File(built[0], "game.3ds"))) {
                note("could not move the decrypted game beside its build");
            }
            // 합친 업데이트는 게임 옆 game.update.3ds로(엔진이 game.3ds 옆에서 찾는다), 어떤 버전으로 만들었는지 기록
            File updateCopy = new File(kitOut, "roms/" + built[0].getName() + ".update.3ds");
            if (updateCopy.isFile() && !updateCopy.renameTo(new File(built[0], "game.update.3ds"))) {
                return "could not move the update beside its build";
            }
            if (!updateCopy.isFile() && !new File(built[0], "game.update.3ds").isFile()) {
                updateVersion = 0;
            }
            try (OutputStream stamp = new FileOutputStream(new File(built[0], "update.txt"))) {
                stamp.write(Integer.toString(updateVersion).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            // DLC는 다시 리컴파일할 필요 없이 풀어 두기만 하면 엔진이 읽는다
            if (titleId != null) {
                String dlcError = unpackDlcs(titleId, new File(built[0], "dlc"), keys);
                if (dlcError != null) {
                    note("some DLC could not be unpacked: " + dlcError);
                }
            }
            // which Pocket Native built it, for Update games to tell, there
            // before the launcher can take it
            try (OutputStream stamp = new FileOutputStream(new File(built[0], "built.txt"))) {
                stamp.write(getPackageManager().getPackageInfo(getPackageName(), 0).versionName.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            }
            File settled = new File(games, ".built-" + built[0].getName());
            Files.deleteAll(settled);
            if (!built[0].renameTo(settled)) {
                return "could not move the game into place";
            }
            return null;
        } catch (IOException error) {
            note(error.toString());
            return error.getMessage();
        } finally {
            Files.deleteAll(out);
            Files.deleteAll(work);
        }
    }

    /** the compiler the app came with, unpacked and checked the first time. */
    private File toolchain() throws IOException, ErrnoException {
        File dir = new File(getFilesDir(), "llvm-" + LLVM);
        if (new File(dir, "bin/llvm").isFile()) {
            return dir;
        }
        File part = new File(getFilesDir(), "llvm.part");
        Files.deleteAll(part);
        note("== unpacking the C compiler, LLVM " + LLVM + ", once");
        shown.setContentText(L.t("컴파일러 준비 중 (처음 한 번)"));
        getSystemService(NotificationManager.class).notify(SHOWN, shown.build());
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IOException(error);
        }
        InputStream source;
        try {
            source = getAssets().open("llvm-" + LLVM + "-android.zip");
        } catch (IOException error) {
            throw new IOException("this app was built without the C compiler, so it can't build games");
        }
        try (InputStream raw = new DigestInputStream(new BufferedInputStream(source), digest);
             ZipInputStream zip = new ZipInputStream(raw)) {
            String root = part.getCanonicalPath() + File.separator;
            byte[] buffer = new byte[1 << 16];
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                File to = new File(part, entry.getName());
                if (!to.getCanonicalPath().startsWith(root)) {
                    throw new IOException("the compiler's zip names a file outside it");
                }
                if (entry.isDirectory()) {
                    to.mkdirs();
                    continue;
                }
                to.getParentFile().mkdirs();
                try (OutputStream file = new FileOutputStream(to)) {
                    int read;
                    while ((read = zip.read(buffer)) > 0) {
                        file.write(buffer, 0, read);
                    }
                }
                // Android loads code only from files that can't be written
                to.setReadOnly();
            }
            while (raw.read(buffer) > 0) {
                // the rest of the zip, for its digest
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) {
            hex.append(String.format("%02x", b));
        }
        if (LLVM_SHA256 == null) {
            try (InputStream sum = getAssets().open("llvm.sha256")) {
                LLVM_SHA256 = new String(sum.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim().split("\\s+")[0];
            }
        }
        if (!hex.toString().equals(LLVM_SHA256)) {
            Files.deleteAll(part);
            throw new IOException("the compiler packed in this app isn't the one it expects");
        }
        for (String alias : new String[] {"clang", "ld.lld", "llvm-strip"}) {
            Os.symlink("llvm", new File(part, "bin/" + alias).getPath());
        }
        if (!part.renameTo(dir)) {
            throw new IOException("could not put the compiler in place");
        }
        return dir;
    }

    /** the build's log copied into Downloads as pocket-native-build.log, to send from there. */
    private void shareLog(File built) {
        if (!built.isFile()) {
            return;
        }
        android.content.ContentResolver resolver = getContentResolver();
        android.net.Uri downloads = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String where = android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=?";
        try {
            resolver.delete(downloads, where, new String[] {"piggy-build.log"});
        } catch (SecurityException ignored) {
            // one an earlier install left, which stays beside the new one
        }
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "piggy-build.log");
        values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        Uri copy = resolver.insert(downloads, values);
        if (copy == null) {
            return;
        }
        try (InputStream in = new java.io.FileInputStream(built); OutputStream out = resolver.openOutputStream(copy)) {
            byte[] buffer = new byte[1 << 16];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } catch (IOException ignored) {
        }
    }

    /** a line of the build's, for its log and the notification. */
    /** 빌드 로그: adb로도 꺼낼 수 있게 앱 외부 파일 폴더(Android/data/<앱>/files)에, 없으면 내부에. */
    private File buildLog(File games) {
        File outside = getExternalFilesDir(null);
        if (outside != null && (outside.isDirectory() || outside.mkdirs())) return new File(outside, "build.log");
        return new File(games, "build.log");
    }

    synchronized void note(String line) {
        android.util.Log.i("PiggyBuild", line);
        try {
            if (log != null && logged < LOG_LIMIT) {
                log.write(line + "\n");
                log.flush();
                logged += line.length() + 1;
            }
        } catch (IOException ignored) {
        }
        if (line.startsWith("== ")) {
            String step = line.substring(3);
            String korean = STEPS.get(step);
            if (korean != null) {
                show(L.t(korean), 0, 0);
            } else if (step.startsWith("with its update, ") || step.startsWith("with the update kept for it, ")) {
                show(L.f("업데이트 {0} 합치는 중", step.substring(step.lastIndexOf(' ') + 1)), 0, 0);
            } else if (step.startsWith("unpacking the DLC ")) {
                show(L.t("DLC 넣는 중"), 0, 0);
            } else {
                show(step, 0, 0);
            }
        }
    }

    /** 리컴파일 엔진이 영어로 알리는 단계 → 한국어 문구(화면 언어로 바꿔 보여 줌). */
    private static final java.util.HashMap<String, String> STEPS = new java.util.HashMap<>();
    static {
        STEPS.put("copying its update", "업데이트 복사 중");
        STEPS.put("copying the game", "게임 복사 중");
        STEPS.put("decrypting the .cia", ".cia 복호화 중");
        STEPS.put("decrypting the game", "게임 복호화 중");
        STEPS.put("finding the game's shaders", "게임 셰이더 찾는 중");
        STEPS.put("its update taken out of roms, it wasn't picked", "고르지 않은 업데이트는 뺐어요");
        STEPS.put("making the system font", "시스템 글꼴 만드는 중");
        STEPS.put("no Mii placeholder, Mii heads stay blank", "Mii 대체 데이터가 없어 Mii 얼굴은 비어 보여요");
        STEPS.put("no icon or banner taken from the game", "게임에서 아이콘·배너를 가져오지 않았어요");
        STEPS.put("none found, they get built as the game needs them", "찾은 셰이더가 없어요. 게임 중에 필요할 때 만들어요");
        STEPS.put("putting Pocket Native together", "실행 파일 만드는 중");
        STEPS.put("recompiling the game for the handheld", "게임을 이 기기에 맞게 리컴파일하는 중");
        STEPS.put("the aes_keys.txt has no common key, no Mii parts from Nintendo's servers", "aes_keys.txt에 공통 키가 없어 Mii 부품은 받지 않아요");
        STEPS.put("the console's Mii parts from Nintendo's servers, for Mii heads (experimental)", "Mii 얼굴용 부품을 받는 중(실험)");
        STEPS.put("the game is in roms already", "게임이 이미 들어 있어요");
        STEPS.put("with the places the handheld interpreted", "이 기기에서 해석했던 부분까지 포함");
    }

    synchronized void compiled(int done, int total) {
        show(L.f("컴파일 {0} / {1}", done, total), done, total);
    }

    private void show(String text, int done, int total) {
        long now = System.currentTimeMillis();
        if (shown == null || (now - lastShown < 500 && done != total && total != 0)) {
            return;
        }
        lastShown = now;
        shown.setContentText(text).setProgress(total, done, total == 0);
        getSystemService(NotificationManager.class).notify(SHOWN, shown.build());
        Bundle data = said();
        data.putInt("done", done);
        data.putInt("of", total);
        data.putString("note", text);
        tell(PROGRESS, data);
    }

    /** a file the build needs, the system font and the Mii placeholder; null when it can't be had. */
    byte[] fetch(String url) {
        // Piggy: 키트가 받는 오픈 소스 대체 데이터(Azahar open_source_archives)는 앱에 들어 있음 → 인터넷 없이 리컴파일
        String name = url.substring(url.lastIndexOf('/') + 1);
        try (InputStream in = getAssets().open("kit/" + name)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[1 << 16];
            int read;
            while ((read = in.read(buffer)) > 0) {
                bytes.write(buffer, 0, read);
            }
            note("bundled " + name);
            return bytes.toByteArray();
        } catch (IOException missing) {
            // 앱에 없는 파일만 내려받기
        }
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(30000);
            try (InputStream in = connection.getInputStream()) {
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[1 << 16];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    bytes.write(buffer, 0, read);
                }
                return bytes.toByteArray();
            } finally {
                connection.disconnect();
            }
        } catch (IOException error) {
            note("could not download " + url + ", " + error.getMessage());
            return null;
        }
    }
}
