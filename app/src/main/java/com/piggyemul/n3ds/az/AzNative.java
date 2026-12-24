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
        /** 게임이 부른 본체 글자 입력 창. 에뮬 스레드에서 불리고, 답("버튼\n글자")이 올 때까지 막는다. */
        String keyboard(int buttons, int maxLength, boolean multiline, boolean numbers, String hint, String[] buttonText, String text, String error);
        /** Mii 선택: -1 취소, 0 기본 Mii, 1.. 본체 Mii. 에뮬 스레드에서 불리고 막는다. */
        int miiSelect(boolean cancel, String title, String[] names, int initial);
    }

    /** 지금 쓰는 코어: 아드레노 GPU면 Azahar RF(아드레노 전용 튜닝), 아니면 정식 Azahar. */
    public static volatile boolean rfCore = false;

    public static void load(String dir) {
        load(dir, true);
    }

    /** allowRf=false: OpenGL ES를 골랐을 때(RF 코어는 Vulkan 전용). */
    public static void load(String dir, boolean allowRf) {
        userDir = dir;
        rfCore = allowRf && isAdreno();
        if (rfCore) {
            try {
                System.loadLibrary("piggyazrf");
                return;
            } catch (UnsatisfiedLinkError e) {
                rfCore = false;
            }
        }
        System.loadLibrary("piggyaz");
    }

    /** 잠깐 EGL 컨텍스트를 만들어 GL_RENDERER에 "Adreno"가 있는지 본다. */
    static boolean isAdreno() {
        android.opengl.EGLDisplay dpy = android.opengl.EGL14.eglGetDisplay(android.opengl.EGL14.EGL_DEFAULT_DISPLAY);
        if (dpy == android.opengl.EGL14.EGL_NO_DISPLAY) return false;
        int[] ver = new int[2];
        if (!android.opengl.EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return false;
        android.opengl.EGLContext ctx = android.opengl.EGL14.EGL_NO_CONTEXT;
        android.opengl.EGLSurface surf = android.opengl.EGL14.EGL_NO_SURFACE;
        try {
            int[] attrs = {android.opengl.EGL14.EGL_RENDERABLE_TYPE, android.opengl.EGL14.EGL_OPENGL_ES2_BIT,
                    android.opengl.EGL14.EGL_SURFACE_TYPE, android.opengl.EGL14.EGL_PBUFFER_BIT, android.opengl.EGL14.EGL_NONE};
            android.opengl.EGLConfig[] cfg = new android.opengl.EGLConfig[1];
            int[] n = new int[1];
            if (!android.opengl.EGL14.eglChooseConfig(dpy, attrs, 0, cfg, 0, 1, n, 0) || n[0] == 0) return false;
            ctx = android.opengl.EGL14.eglCreateContext(dpy, cfg[0], android.opengl.EGL14.EGL_NO_CONTEXT,
                    new int[]{android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, android.opengl.EGL14.EGL_NONE}, 0);
            surf = android.opengl.EGL14.eglCreatePbufferSurface(dpy, cfg[0],
                    new int[]{android.opengl.EGL14.EGL_WIDTH, 1, android.opengl.EGL14.EGL_HEIGHT, 1, android.opengl.EGL14.EGL_NONE}, 0);
            if (!android.opengl.EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) return false;
            String r = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER);
            return r != null && r.contains("Adreno");
        } catch (Throwable t) {
            return false;
        } finally {
            android.opengl.EGL14.eglMakeCurrent(dpy, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_CONTEXT);
            if (surf != android.opengl.EGL14.EGL_NO_SURFACE) android.opengl.EGL14.eglDestroySurface(dpy, surf);
            if (ctx != android.opengl.EGL14.EGL_NO_CONTEXT) android.opengl.EGL14.eglDestroyContext(dpy, ctx);
        }
    }

    public static native void init();
    /** 텍스처 덤프·교체 폴더(끝에 / 포함). */
    public static native void setTextureDirs(String dumpDir, String loadDir);
    public static native void setCheatsDir(String dir);
    /** 고른 드라이버를 못 써서 넘어갔는지: 0 아니오, 1 기기 기본 드라이버, 2 OpenGL ES */
    public static native int rendererFallback();
    // 와이파이 통신(Azahar 방). netCreate/netJoin은 몇 초 막으므로 UI 스레드에서 부르지 말 것.
    public static native int netCreate(int port, String name, String password, int maxPlayers, String nickname, String game, long gameId);
    public static native int netJoin(String address, int port, String nickname, String password);
    public static native void netLeave();
    public static native int netState();
    public static native String[] netMembers();
    public static native boolean loadAmiibo(String path);
    public static native void removeAmiibo();
    public static native void setMicAllowed(boolean allowed);
    public static native void setRotation(int rotation);
    public static native void reloadCheats(String path);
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
    public static native void swapScreens(boolean swap, boolean portrait);
    public static native void fastForward(boolean on, double percent);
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

    static String keyboard(int buttons, int maxLength, boolean multiline, boolean numbers, String hint, String[] buttonText, String text, String error) {
        Listener l = listener;
        // 글루가 한국어로 준 입력 오류 문구를 화면 언어로
        if (error != null && !error.isEmpty()) error = com.piggyemul.n3ds.L.t(error);
        return l != null ? l.keyboard(buttons, maxLength, multiline, numbers, hint, buttonText, text, error) : "0\n";
    }

    /** 방 소식: 1 들어옴, 2 나감, 3 연결 끊김, 4 강퇴됨. 네트워크 스레드에서 불린다. */
    static void netEvent(int type, String nickname) {
        com.piggyemul.n3ds.netplay.Netplay.INSTANCE.event(type, nickname);
    }

    static int miiSelect(boolean cancel, String title, String[] names, int initial) {
        Listener l = listener;
        return l != null ? l.miiSelect(cancel, title, names, initial) : 0;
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
