package org.aoh3.android;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;
import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.android.AndroidFiles;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.backends.android.DefaultAndroidFiles;
import com.badlogic.gdx.files.FileHandle;
import aoc.kingdoms.lukasz.jakowski.AA_Game;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Starts the supplied game's original libGDX application on Android. */
public final class LauncherActivity extends AndroidApplication {
    private static final int STORAGE_PERMISSION_REQUEST = 41;
    private File gameDataRoot;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (requestLegacyGameStorageAccess()) {
            prepareGameData();
        }
    }

    private void prepareGameData() {
        TextView status = new TextView(this);
        status.setText("Preparing game data…");
        status.setGravity(Gravity.CENTER);
        status.setTextSize(18);
        setContentView(status);
        gameDataRoot = new File(getFilesDir(), "aoh3-game-data");
        Thread extraction = new Thread(() -> {
            try {
                ensureGameDataExtracted();
                runOnUiThread(this::startGame);
            } catch (Exception error) {
                runOnUiThread(() -> status.setText("Game data setup failed:\n" + error));
            }
        }, "aoh3-game-data-extract");
        extraction.start();
    }

    private void ensureGameDataExtracted() throws Exception {
        File marker = new File(gameDataRoot, ".complete");
        File required = new File(gameDataRoot, "game/Ages.json");
        if (marker.isFile() && required.isFile()) return;
        deleteTree(gameDataRoot);
        if (!gameDataRoot.mkdirs() && !gameDataRoot.isDirectory()) {
            throw new IllegalStateException("Cannot create " + gameDataRoot);
        }
        File canonicalRoot = gameDataRoot.getCanonicalFile();
        try (InputStream raw = new BufferedInputStream(getAssets().open("aoh3-game-data.zip"));
             ZipInputStream zip = new ZipInputStream(raw)) {
            ZipEntry entry;
            byte[] buffer = new byte[64 * 1024];
            while ((entry = zip.getNextEntry()) != null) {
                File output = new File(gameDataRoot, entry.getName()).getCanonicalFile();
                String rootPath = canonicalRoot.getPath() + File.separator;
                if (!output.getPath().startsWith(rootPath) && !output.equals(canonicalRoot)) {
                    throw new IllegalStateException("Unsafe game data path: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    if (!output.isDirectory() && !output.mkdirs()) {
                        throw new IllegalStateException("Cannot create " + output);
                    }
                } else {
                    File parent = output.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) {
                        throw new IllegalStateException("Cannot create " + parent);
                    }
                    try (BufferedOutputStream stream = new BufferedOutputStream(new FileOutputStream(output))) {
                        int count;
                        while ((count = zip.read(buffer)) != -1) stream.write(buffer, 0, count);
                    }
                }
                zip.closeEntry();
            }
        }
        if (!required.isFile()) throw new IllegalStateException("Packaged game data is missing game/Ages.json");
        if (!marker.createNewFile()) throw new IllegalStateException("Cannot mark game data extraction complete");
    }

    private static void deleteTree(File file) {
        if (!file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    private void startGame() {
        AndroidApplicationConfiguration config = new AndroidApplicationConfiguration();
        config.useAccelerometer = false;
        config.useCompass = false;
        config.useImmersiveMode = true;
        config.numSamples = 0;
        initialize(new AA_Game(), config);
    }

    @Override
    protected AndroidFiles createFiles() {
        return new DefaultAndroidFiles(getAssets(), this, true) {
            @Override
            public FileHandle internal(String path) {
                File extracted = extractedFile(path);
                return extracted != null ? new ExtractedFileHandle(extracted) : super.internal(path);
            }

            @Override
            public FileHandle getFileHandle(String path, FileType type) {
                if (type == FileType.Internal) {
                    File extracted = extractedFile(path);
                    if (extracted != null) return new ExtractedFileHandle(extracted);
                }
                return super.getFileHandle(path, type);
            }
        };
    }

    private File extractedFile(String path) {
        if (gameDataRoot == null) return null;
        try {
            File root = gameDataRoot.getCanonicalFile();
            File file = new File(root, path).getCanonicalFile();
            if (!file.getPath().startsWith(root.getPath() + File.separator) && !file.equals(root)) return null;
            return file.exists() ? file : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static final class ExtractedFileHandle extends FileHandle {
        ExtractedFileHandle(File file) {
            super(file, FileType.Internal);
        }
    }

    private boolean requestLegacyGameStorageAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        String[] permissions = {
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        };
        boolean missing = false;
        for (String permission : permissions) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                missing = true;
                break;
            }
        }
        if (missing) {
            requestPermissions(permissions, STORAGE_PERMISSION_REQUEST);
            return false;
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == STORAGE_PERMISSION_REQUEST) prepareGameData();
    }
}
