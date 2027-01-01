package org.aoh3.android;

import android.os.Bundle;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.backends.android.AndroidFiles;
import com.badlogic.gdx.backends.android.DefaultAndroidFiles;
import com.badlogic.gdx.files.FileHandle;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import aoc.kingdoms.lukasz.jakowski.AA_Game;

public final class GameActivity extends AndroidApplication {
    private static final String COMPLETE_MARKER = "AOH3_ANDROID_DATA_V2";
    private File gameDataRoot;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gameDataRoot = new File(getFilesDir(), "aoh3-game-data");

        if (!hasCompleteGameData()) {
            finish();
            return;
        }

        AndroidApplicationConfiguration config = new AndroidApplicationConfiguration();
        config.useAccelerometer = false;
        config.useCompass = false;
        config.useImmersiveMode = true;
        config.numSamples = 0;
        initialize(new AA_Game(), config);
    }

    private boolean hasCompleteGameData() {
        File marker = new File(gameDataRoot, ".complete");
        File ages = new File(gameDataRoot, "game/Ages.json");
        File maps = new File(gameDataRoot, "map/Maps.json");
        File graphics = new File(gameDataRoot, "gfx");

        if (!marker.isFile() || !ages.isFile() || ages.length() == 0
                || !maps.isFile() || maps.length() == 0
                || !graphics.isDirectory()) {
            return false;
        }

        try {
            String[] graphicsEntries = graphics.list();
            if (graphicsEntries == null || graphicsEntries.length == 0) return false;
            if (marker.length() == 0) return true;
            if (marker.length() != COMPLETE_MARKER.length()) return false;
            try (InputStream input = new BufferedInputStream(new FileInputStream(marker))) {
            byte[] markerBytes = new byte[COMPLETE_MARKER.length()];
            int offset = 0;
            while (offset < markerBytes.length) {
                int count = input.read(markerBytes, offset, markerBytes.length - offset);
                if (count < 0) return false;
                offset += count;
            }
            if (input.read() != -1) return false;
            return COMPLETE_MARKER.equals(new String(markerBytes, StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {
            return false;
        }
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
}
