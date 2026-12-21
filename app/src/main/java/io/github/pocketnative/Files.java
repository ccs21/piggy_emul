package io.github.pocketnative;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Builder가 쓰는 파일 도우미(포켓네이티브 Launcher.deleteAll/copyFile 자리). */
public final class Files {
    private Files() {
    }

    public static void deleteAll(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        // 심볼릭 링크는 따라가지 않고 링크만 지운다
        if (file.isDirectory() && !java.nio.file.Files.isSymbolicLink(file.toPath())) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteAll(child);
                }
            }
        }
        file.delete();
    }

    public static void copyFile(InputStream in, File to) throws IOException {
        to.getParentFile().mkdirs();
        byte[] buffer = new byte[1 << 20];
        try (OutputStream out = new FileOutputStream(to)) {
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        }
    }
}
