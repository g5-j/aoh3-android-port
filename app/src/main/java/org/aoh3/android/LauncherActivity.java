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
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream;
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
    private Button startButton;
    private Button chooseButton;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gameDataRoot = new File(getFilesDir(), "aoh3-game-data");
        if ("internal".equals(BuildConfig.GAME_DATA_MODE)) {
            if (hasCompleteGameData()) {
                startGame();
            } else {
                importBundledGameData();
            }
        } else {
            showExternalDataScreen();
        }
    }

    @Override
    protected void onResume() {
        // AndroidApplication 1.10.0 assumes its LibGDX input has already
        // been created. The external flavor displays a launcher first.
        if (input != null) {
            super.onResume();
        }
    }

    @Override
    protected void onPause() {
        // The launcher/import screen exists before initialize() creates input.
        if (input != null) {
            super.onPause();
        }
    }

    private boolean hasCompleteGameData() {
        return new File(gameDataRoot, ".complete").isFile()
            && new File(gameDataRoot, "game/Ages.json").isFile()
            && new File(gameDataRoot, "map/Maps.json").isFile();
    }

    private void showExternalDataScreen() {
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
            ? "Game files are installed. Start the game or replace the files."
            : "Select aoh3-game-input.tar.gz downloaded from GitHub Releases.");
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 24, 0, 24);

        startButton = new Button(this);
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
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(-1, -2);
        startParams.topMargin = 20;
        layout.addView(startButton, startParams);
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(-1, -2);
        chooseParams.topMargin = 12;
        layout.addView(chooseButton, chooseParams);
        setContentView(layout);
    }

    private void importBundledGameData() {
        setContentView(createProgressView("Extracting built-in game files. Keep the app open…"));
        Thread importer = new Thread(() -> {
            try (InputStream inputStream = getAssets().open("aoh3-game-data.zip")) {
                extractZip(inputStream);
                runOnUiThread(this::startGame);
            } catch (Exception error) {
                runOnUiThread(() -> showFatalImportError(error));
            }
        }, "aoh3-bundled-game-import");
        importer.start();
    }

    private View createProgressView(String message) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(32, 32, 32, 32);
        TextView text = new TextView(this);
        text.setText(message);
        text.setGravity(Gravity.CENTER);
        ProgressBar bar = new ProgressBar(this);
        layout.addView(text, new LinearLayout.LayoutParams(-1, -2));
        layout.addView(bar);
        return layout;
    }

    private void showFatalImportError(Exception error) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(32, 32, 32, 32);
        TextView text = new TextView(this);
        text.setText("Game data extraction failed:\n" + error.getMessage());
        text.setGravity(Gravity.CENTER);
        layout.addView(text, new LinearLayout.LayoutParams(-1, -2));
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
        startButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        status.setText("Importing game files. Keep the app open…");

        Thread importer = new Thread(() -> {
            try (InputStream source = getContentResolver().openInputStream(archiveUri)) {
                if (source == null) throw new IllegalStateException("Cannot open the selected archive.");
                extractTarGz(source);
                runOnUiThread(() -> {
                    status.setText("Game files imported successfully.");
                    progress.setVisibility(View.GONE);
                    chooseButton.setEnabled(true);
                    startButton.setEnabled(true);
                    chooseButton.setText("Replace game files");
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    chooseButton.setEnabled(true);
                    startButton.setEnabled(hasCompleteGameData());
                    status.setText("Import failed:\n" + error.getMessage());
                });
            }
        }, "aoh3-external-game-import");
        importer.start();
    }

    private void extractTarGz(InputStream source) throws Exception {
        File staging = new File(getFilesDir(), "aoh3-game-data.importing");
        deleteTree(staging);
        if (!staging.mkdirs() && !staging.isDirectory()) {
            throw new IllegalStateException("Cannot create temporary game-data directory.");
        }
        try (GzipCompressorInputStream gzip = new GzipCompressorInputStream(new BufferedInputStream(source));
             TarArchiveInputStream tar = new TarArchiveInputStream(gzip)) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextTarEntry()) != null) {
                writeEntry(staging, entry.getName(), entry.isDirectory(), entry.isSymbolicLink() || entry.isLink(), tar);
            }
        }
        finishImport(staging);
    }

    private void extractZip(InputStream source) throws Exception {
        File staging = new File(getFilesDir(), "aoh3-game-data.importing");
        deleteTree(staging);
        if (!staging.mkdirs() && !staging.isDirectory()) {
            throw new IllegalStateException("Cannot create temporary game-data directory.");
        }
        try (ZipArchiveInputStream zip = new ZipArchiveInputStream(new BufferedInputStream(source))) {
            ZipArchiveEntry entry;
            while ((entry = zip.getNextZipEntry()) != null) {
                writeEntry(staging, entry.getName(), entry.isDirectory(), false, zip);
            }
        }
        finishImport(staging);
    }

    private void writeEntry(File root, String rawName, boolean directory, boolean link, InputStream input) throws Exception {
        String name = normalizeEntryName(rawName);
        if (name.isEmpty() || isExcludedEntry(name)) return;
        if (link) throw new IllegalStateException("Archive contains an unsupported link: " + name);

        File canonicalRoot = root.getCanonicalFile();
        File output = new File(canonicalRoot, name).getCanonicalFile();
        String rootPath = canonicalRoot.getPath() + File.separator;
        if (!output.getPath().startsWith(rootPath)) {
            throw new IllegalStateException("Unsafe path in archive: " + name);
        }
        if (directory) {
            if (!output.isDirectory() && !output.mkdirs()) {
                throw new IllegalStateException("Cannot create directory: " + name);
            }
            return;
        }

        File parent = output.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) {
            throw new IllegalStateException("Cannot create directory: " + parent);
        }
        byte[] buffer = new byte[64 * 1024];
        try (BufferedOutputStream target = new BufferedOutputStream(new FileOutputStream(output))) {
            int count;
            while ((count = input.read(buffer)) != -1) target.write(buffer, 0, count);
        }
    }

    private void finishImport(File staging) throws Exception {
        if (!new File(staging, "game/Ages.json").isFile()
                || !new File(staging, "map/Maps.json").isFile()) {
            deleteTree(staging);
            throw new IllegalStateException("Selected archive is incomplete: game/Ages.json or map/Maps.json is missing.");
        }
        File marker = new File(staging, ".complete");
        if (!marker.createNewFile()) throw new IllegalStateException("Cannot mark game data as complete.");

        File backup = new File(getFilesDir(), "aoh3-game-data.previous");
        deleteTree(backup);
        if (gameDataRoot.exists() && !gameDataRoot.renameTo(backup)) {
            deleteTree(staging);
            throw new IllegalStateException("Cannot replace the existing game data.");
        }
        if (!staging.renameTo(gameDataRoot)) {
            if (backup.exists()) backup.renameTo(gameDataRoot);
            deleteTree(staging);
            throw new IllegalStateException("Cannot activate imported game data.");
        }
        deleteTree(backup);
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
            || lower.startsWith("_commonredist/");
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) return;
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
}
