package org.aoh3.android;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.backends.android.AndroidFiles;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.backends.android.DefaultAndroidFiles;
import com.badlogic.gdx.files.FileHandle;
import aoc.kingdoms.lukasz.jakowski.AA_Game;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;

public final class LauncherActivity extends AndroidApplication {
    private static final int PICK_GAME_ARCHIVE = 73;
    private File gameDataRoot;
    private TextView status;
    private Button chooseButton;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gameDataRoot = new File(getFilesDir(), "aoh3-game-data");
        showImportScreen();
    }

    private boolean hasCompleteGameData() {
        return new File(gameDataRoot, ".complete").isFile()
            && new File(gameDataRoot, "game/Ages.json").isFile();
    }

    private void showImportScreen() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(32, 32, 32, 32);

        TextView title = new TextView(this);
        title.setText("Age of History 3");
        title.setTextSize(25);
        title.setGravity(Gravity.CENTER);

        status = new TextView(this);
        status.setText(hasCompleteGameData()
            ? "Game files are already installed. Start the game or choose another archive."
            : "Select the game files archive (.tar.gz) downloaded from GitHub Releases.");
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 24, 0, 24);

        Button startButton = new Button(this);
        startButton.setText("Start game");
        startButton.setEnabled(hasCompleteGameData());
        startButton.setOnClickListener(view -> startGame());

        chooseButton = new Button(this);
        chooseButton.setText(hasCompleteGameData() ? "Replace game files" : "Choose game files");
        chooseButton.setOnClickListener(view -> openArchivePicker());

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);

        layout.addView(title, new LinearLayout.LayoutParams(-1, -2));
        layout.addView(status, new LinearLayout.LayoutParams(-1, -2));
        layout.addView(progress, new LinearLayout.LayoutParams(-1, 12));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = 20;
        layout.addView(startButton, buttonParams);
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(-1, -2);
        chooseParams.topMargin = 12;
        layout.addView(chooseButton, chooseParams);
        setContentView(layout);
    }

    private void openArchivePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_TITLE, "aoh3-game-input.tar.gz");
        startActivityForResult(intent, PICK_GAME_ARCHIVE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_GAME_ARCHIVE || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri archiveUri = data.getData();
        chooseButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        status.setText("Importing game files. Keep the app open…");

        Thread importer = new Thread(() -> {
            try {
                extractGameArchive(archiveUri);
                runOnUiThread(() -> {
                    status.setText("Game files imported. Starting game…");
                    startGame();
                });
            } catch (Exception error) {
                deleteTree(gameDataRoot);
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    chooseButton.setEnabled(true);
                    status.setText("Import failed:\n" + error.getMessage()
                        + "\n\nSelect the original aoh3-game-input.tar.gz file from GitHub Releases.");
                });
            }
        }, "aoh3-game-data-import");
        importer.start();
    }

    private void extractGameArchive(Uri archiveUri) throws Exception {
        deleteTree(gameDataRoot);
        if (!gameDataRoot.mkdirs() && !gameDataRoot.isDirectory()) {
            throw new IllegalStateException("Cannot create game data directory.");
        }

        File canonicalRoot = gameDataRoot.getCanonicalFile();
        boolean foundRequiredFile = false;
        byte[] buffer = new byte[64 * 1024];

        try (InputStream source = getContentResolver().openInputStream(archiveUri)) {
            if (source == null) throw new IllegalStateException("Cannot open the selected archive.");
            try (GzipCompressorInputStream gzip = new GzipCompressorInputStream(new BufferedInputStream(source));
                 TarArchiveInputStream tar = new TarArchiveInputStream(gzip)) {
                TarArchiveEntry entry;
                while ((entry = tar.getNextTarEntry()) != null) {
                    String name = normalizeEntryName(entry.getName());
                    if (name.isEmpty() || isExcludedEntry(name)) continue;
                    if (entry.isSymbolicLink() || entry.isLink()) {
                        throw new IllegalStateException("Archive contains an unsupported link: " + name);
                    }

                    File output = new File(canonicalRoot, name).getCanonicalFile();
                    String rootPath = canonicalRoot.getPath() + File.separator;
                    if (!output.getPath().startsWith(rootPath)) {
                        throw new IllegalStateException("Unsafe path in archive: " + name);
                    }

                    if (entry.isDirectory()) {
                        if (!output.isDirectory() && !output.mkdirs()) {
                            throw new IllegalStateException("Cannot create directory: " + name);
                        }
                        continue;
                    }

                    File parent = output.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) {
                        throw new IllegalStateException("Cannot create directory: " + parent);
                    }

                    try (BufferedOutputStream target = new BufferedOutputStream(new FileOutputStream(output))) {
                        int count;
                        while ((count = tar.read(buffer)) != -1) {
                            target.write(buffer, 0, count);
                        }
                    }

                    if ("game/Ages.json".equals(name)) foundRequiredFile = true;
                }
            }
        }

        if (!foundRequiredFile || !new File(gameDataRoot, "game/Ages.json").isFile()) {
            throw new IllegalStateException("The selected archive does not contain game/Ages.json. Select aoh3-game-input.tar.gz.");
        }

        File marker = new File(gameDataRoot, ".complete");
        if (!marker.createNewFile()) {
            throw new IllegalStateException("Cannot finish importing game data.");
        }
    }

    private static String normalizeEntryName(String name) {
        String normalized = name.replace('\\', '/');
        while (normalized.startsWith("./")) normalized = normalized.substring(2);
        while (normalized.startsWith("/")) normalized = normalized.substring(1);
        return normalized;
    }

    private static boolean isExcludedEntry(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("game.jar")
            || lower.startsWith("jre/")
            || lower.startsWith("_commonredist/")
            || lower.startsWith("jre\\")
            || lower.startsWith("_commonredist\\");
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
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
}
