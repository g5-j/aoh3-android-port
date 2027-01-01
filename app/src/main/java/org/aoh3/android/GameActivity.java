package org.aoh3.android;

import android.os.Bundle;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.backends.android.AndroidFiles;
import com.badlogic.gdx.backends.android.DefaultAndroidFiles;
import com.badlogic.gdx.files.FileHandle;

import java.io.File;

import aoc.kingdoms.lukasz.jakowski.AA_Game;

public final class GameActivity extends AndroidApplication {
    private File gameDataRoot;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gameDataRoot = new File(getFilesDir(), "aoh3-game-data");

        if (!new File(gameDataRoot, ".complete").isFile()
                || !new File(gameDataRoot, "game/Ages.json").isFile()
                || !new File(gameDataRoot, "map/Maps.json").isFile()) {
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
