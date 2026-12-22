// Piggy 3DS "일반 실행" 엔진(Azahar 코어) 네이티브 연결. native/az/piggy_az.cpp 와 짝.
// GPL-3.0-or-later.
package com.piggyemul.n3ds.az;

import android.view.Surface;
import java.io.File;


public final class AzNative {
    private AzNative() {}

    /** 엔진이 쓰는 사용자 폴더 (config/, sdmc/, nand/, sysdata/, shaders/ ...). */
    static volatile String userDir = "/";
    static volatile boolean portrait = false;
    static volatile Listener listener;

    public interface Listener {
        void onExit(int result);
        void onProgress(int stage, int value, int max);
    }

    public static void load(String dir) {
        userDir = dir;
        System.loadLibrary("piggyaz");
    }

    public static native void init();
    public static native boolean initializeGpuDriver(String hookLibDir, String customDriverDir, String customDriverName);
    public static native boolean supportsCustomDriver();
    public static native void surfaceChanged(Surface surface);
    public static native void secondarySurfaceChanged(Surface surface);
    public static native void updateLayout(int layout, boolean portrait);
    public static native void run(String path);
    public static native void pause(boolean paused);
    public static native void stop();
    public static native void reloadSettings();
    public static native boolean button(int button, boolean pressed);
    public static native boolean stick(int axis, float x, float y);
    /** action: 0 누름, 1 뗌, 2 이동 */
    public static native boolean touch(boolean secondary, float x, float y, int action);
    public static native double[] perfStats();
    public static native void saveState(int slot);
    public static native void loadState(int slot);
    public static native long[] saveStateTimes(int count);
    public static native void reset();
    public static native void setSystemInfo(int language, String name);
    public static native int installCia(String path);

    public interface CiaProgress { void onProgress(long done, long total); }
    public static volatile CiaProgress ciaProgress;

    static void onCiaProgress(long done, long total) {
        CiaProgress p = ciaProgress;
        if (p != null) p.onProgress(done, total);
    }

    // ---- 네이티브에서 부르는 콜백 ----
    static void onExit(int result) {
        Listener l = listener;
        if (l != null) l.onExit(result);
    }

    static void onProgress(int stage, int value, int max) {
        Listener l = listener;
        if (l != null) l.onProgress(stage, value, max);
    }

    // ---- common/android_utils 가 찾는 파일 콜백 ----
    // Piggy는 앱 내부 폴더를 직접 쓰므로(raw FS) 대부분 쓰이지 않는다. 경로는 userDir 기준.
    private static File f(String path) {
        if (path.startsWith("!")) return new File(path.substring(1));
        return new File(userDir, path);
    }

    static String getUserDirectory() { return userDir; }
    static String getBuildFlavor() { return "vanilla"; }
    static boolean isPortraitMode() { return portrait; }
    static boolean isUsingAngleForOpenGL() { return false; }
    static boolean createFile(String dir, String name) {
        try { return new File(f(dir), name).createNewFile(); } catch (Exception e) { return false; }
    }
    static boolean createDir(String dir, String name) { return new File(f(dir), name).mkdirs(); }
    static int openContentUri(String path, String mode) { return -1; }
    static String[] getFilesName(String path) {
        String[] n = f(path).list();
        return n == null ? new String[0] : n;
    }
    static boolean copyFile(String src, String dstDir, String dstName) {
        try {
            java.nio.file.Files.copy(f(src).toPath(), new File(f(dstDir), dstName).toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) { return false; }
    }
    static boolean renameFile(String src, String name) {
        File s = f(src);
        return s.renameTo(new File(s.getParentFile(), name));
    }
    static boolean updateDocumentLocation(String src, String dst) { return true; }
    static boolean moveFile(String name, String srcDir, String dstDir) {
        return new File(f(srcDir), name).renameTo(new File(f(dstDir), name));
    }
    static boolean isDirectory(String path) { return f(path).isDirectory(); }
    static boolean fileExists(String path) { return f(path).exists(); }
    static long getSize(String path) { return f(path).length(); }
    static boolean deleteDocument(String path) { return f(path).delete(); }
}
