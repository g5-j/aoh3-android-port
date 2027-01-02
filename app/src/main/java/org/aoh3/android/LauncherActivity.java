package org.aoh3.android;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.StatFs;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class LauncherActivity extends ComponentActivity {
    private static final long MIN_FREE_SPACE_BYTES = 64L * 1024L * 1024L;
    private static final long SPACE_CHECK_INTERVAL_BYTES = 8L * 1024L * 1024L;
    private static final String COMPLETE_MARKER = "AOH3_ANDROID_DATA_V2";

    private final ActivityResultLauncher<String[]> archivePicker =
        registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onArchiveSelected);
    private final ActivityResultLauncher<Intent> alternateArchivePicker =
        registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onAlternateArchiveSelected);

    private File gameDataRoot;
    private TextView status;
    private Button startButton;
    private Button chooseButton;
    private Button alternateChooseButton;
    private ProgressBar progress;
    private boolean gameLaunchPending;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        gameDataRoot = new File(getFilesDir(), "aoh3-game-data");
        try {
            recoverInterruptedImport();
        } catch (IOException error) {
            if ("internal".equals(BuildConfig.GAME_DATA_MODE)) {
                showFatalImportError(error);
            } else {
                showExternalDataScreen();
                status.setText("Could not recover previous game files:\n" + safeMessage(error));
            }
            return;
        }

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
        super.onResume();
        if (gameLaunchPending) {
            gameLaunchPending = false;
            showExternalDataScreen();
        }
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
            byte[] markerBytes = new byte[COMPLETE_MARKER.length()];
            try (InputStream input = new BufferedInputStream(new java.io.FileInputStream(marker))) {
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
            : "Select aoh3-game-input.tar.gz using the system picker or another file manager.");
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 24, 0, 24);

        startButton = new Button(this);
        startButton.setText("Start game");
        startButton.setEnabled(hasCompleteGameData());
        startButton.setOnClickListener(view -> startGame());

        chooseButton = new Button(this);
        chooseButton.setText("Choose with system file picker");
        chooseButton.setOnClickListener(view -> archivePicker.launch(new String[]{"*/*"}));

        alternateChooseButton = new Button(this);
        alternateChooseButton.setText("Choose with another file manager");
        alternateChooseButton.setOnClickListener(view -> launchAlternateFilePicker());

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
        LinearLayout.LayoutParams alternateParams = new LinearLayout.LayoutParams(-1, -2);
        alternateParams.topMargin = 8;
        layout.addView(alternateChooseButton, alternateParams);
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
        text.setText("Game data extraction failed:\n" + safeMessage(error));
        text.setGravity(Gravity.CENTER);
        Button retry = new Button(this);
        retry.setText("Retry extraction");
        retry.setOnClickListener(view -> importBundledGameData());
        layout.addView(text, new LinearLayout.LayoutParams(-1, -2));
        layout.addView(retry, new LinearLayout.LayoutParams(-1, -2));
        setContentView(layout);
    }

    private void launchAlternateFilePicker() {
        Intent getContent = new Intent(Intent.ACTION_GET_CONTENT);
        getContent.setType("*/*");
        getContent.addCategory(Intent.CATEGORY_OPENABLE);
        getContent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = Intent.createChooser(getContent, "Choose game archive");
        try {
            alternateArchivePicker.launch(chooser);
        } catch (RuntimeException error) {
            status.setText("No compatible file manager is available: " + safeMessage(error));
        }
    }

    private void onAlternateArchiveSelected(ActivityResult result) {
        if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
        Uri selected = result.getData().getData();
        if (selected == null && result.getData().getClipData() != null
                && result.getData().getClipData().getItemCount() > 0) {
            selected = result.getData().getClipData().getItemAt(0).getUri();
        }
        onArchiveSelected(selected);
    }

    private void onArchiveSelected(Uri archiveUri) {
        if (archiveUri == null) return;

        chooseButton.setEnabled(false);
        alternateChooseButton.setEnabled(false);
        startButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        status.setText("Importing game files. Keep the app open…");

        Thread importer = new Thread(() -> {
            try (InputStream source = getContentResolver().openInputStream(archiveUri)) {
                if (source == null) throw new IOException("Cannot open the selected archive.");
                extractTarGz(source);
                runOnUiThread(() -> {
                    status.setText("Game files imported successfully.");
                    progress.setVisibility(View.GONE);
                    chooseButton.setEnabled(true);
                    alternateChooseButton.setEnabled(true);
                    startButton.setEnabled(true);
                    chooseButton.setText("Choose with system file picker");
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    chooseButton.setEnabled(true);
                    alternateChooseButton.setEnabled(true);
                    startButton.setEnabled(hasCompleteGameData());
                    status.setText("Import failed:\n" + safeMessage(error));
                });
            }
        }, "aoh3-external-game-import");
        importer.start();
    }

    private void extractTarGz(InputStream source) throws Exception {
        File staging = prepareStagingDirectory();
        try {
            ImportStats stats = new ImportStats();
            try (GzipCompressorInputStream gzip = new GzipCompressorInputStream(new BufferedInputStream(source));
                 TarArchiveInputStream tar = new TarArchiveInputStream(gzip)) {
                TarArchiveEntry entry;
                while ((entry = tar.getNextTarEntry()) != null) {
                    boolean directory = entry.isDirectory();
                    if (!directory && !entry.isFile() && !entry.isSymbolicLink() && !entry.isLink()) {
                        throw new IOException("Unsupported TAR entry type: " + entry.getName());
                    }
                    boolean link = entry.isSymbolicLink() || entry.isLink();
                    writeEntry(staging, entry.getName(), directory, link, entry.getSize(), tar, stats);
                }
            }
            finishImport(staging);
        } catch (Exception error) {
            deleteTree(staging);
            throw error;
        }
    }

    private void extractZip(InputStream source) throws Exception {
        File staging = prepareStagingDirectory();
        try {
            ImportStats stats = new ImportStats();
            try (ZipArchiveInputStream zip = new ZipArchiveInputStream(new BufferedInputStream(source))) {
                ZipArchiveEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    writeEntry(staging, entry.getName(), entry.isDirectory(), false, entry.getSize(), zip, stats);
                }
            }
            finishImport(staging);
        } catch (Exception error) {
            deleteTree(staging);
            throw error;
        }
    }

    private void recoverInterruptedImport() throws IOException {
        File backup = new File(getFilesDir(), "aoh3-game-data.previous");
        if (!gameDataRoot.exists() && backup.exists() && !backup.renameTo(gameDataRoot)) {
            throw new IOException("The previous game-data backup could not be restored: " + backup.getAbsolutePath());
        }
    }

    private File prepareStagingDirectory() throws IOException {
        recoverInterruptedImport();
        File staging = new File(getFilesDir(), "aoh3-game-data.importing");
        if (!deleteTree(staging)) throw new IOException("Cannot clear the previous temporary import.");
        ensureMinimumFreeSpace(getFilesDir());
        if (!staging.mkdirs() && !staging.isDirectory()) {
            throw new IOException("Cannot create temporary game-data directory.");
        }
        return staging;
    }

    private void writeEntry(File root, String rawName, boolean directory, boolean link,
                            long declaredSize, InputStream input, ImportStats stats) throws Exception {
        String name = normalizeEntryName(rawName);
        if (name.isEmpty() || isExcludedEntry(name)) return;
        if (link) throw new IOException("Archive contains an unsupported link: " + name);

        File canonicalRoot = root.getCanonicalFile();
        File output = new File(canonicalRoot, name).getCanonicalFile();
        String rootPath = canonicalRoot.getPath() + File.separator;
        if (!output.getPath().startsWith(rootPath)) {
            throw new IOException("Unsafe path in archive: " + name);
        }

        if (directory) {
            if (output.exists() && !output.isDirectory()) {
                throw new IOException("Archive path conflicts with a file: " + name);
            }
            if (!output.isDirectory() && !output.mkdirs()) {
                throw new IOException("Cannot create directory: " + name);
            }
            return;
        }

        if (declaredSize > 0) ensureAvailableSpace(root, declaredSize);
        File parent = output.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Cannot create directory: " + parent);
        }
        if (output.isDirectory()) throw new IOException("Archive file conflicts with a directory: " + name);

        byte[] buffer = new byte[64 * 1024];
        long entryBytes = 0;
        try (BufferedOutputStream target = new BufferedOutputStream(new FileOutputStream(output))) {
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (count == 0) continue;
                if (stats.bytesUntilSpaceCheck <= 0) {
                    ensureMinimumFreeSpace(root);
                    stats.bytesUntilSpaceCheck = SPACE_CHECK_INTERVAL_BYTES;
                }
                target.write(buffer, 0, count);
                entryBytes += count;
                stats.bytesUntilSpaceCheck -= count;
            }
        }

        if (declaredSize >= 0 && entryBytes != declaredSize) {
            throw new IOException("Archive entry size mismatch for " + name
                + " (expected " + declaredSize + ", wrote " + entryBytes + ").");
        }
    }

    private void finishImport(File staging) throws Exception {
        File ages = new File(staging, "game/Ages.json");
        File maps = new File(staging, "map/Maps.json");
        File graphics = new File(staging, "gfx");
        String[] graphicsEntries = graphics.isDirectory() ? graphics.list() : null;
        if (!ages.isFile() || ages.length() == 0
                || !maps.isFile() || maps.length() == 0
                || graphicsEntries == null || graphicsEntries.length == 0) {
            throw new IOException("Game archive is incomplete. Required non-empty files game/Ages.json, map/Maps.json, and gfx contents were not all found.");
        }

        File marker = new File(staging, ".complete");
        try (FileOutputStream output = new FileOutputStream(marker)) {
            output.write(COMPLETE_MARKER.getBytes(StandardCharsets.UTF_8));
            output.getFD().sync();
        }

        File backup = new File(getFilesDir(), "aoh3-game-data.previous");
        if (!deleteTree(backup)) throw new IOException("Cannot clear the previous game-data backup.");

        boolean hadPrevious = gameDataRoot.exists();
        if (hadPrevious && !gameDataRoot.renameTo(backup)) {
            throw new IOException("Cannot move the existing game data to the backup directory.");
        }

        if (!staging.renameTo(gameDataRoot)) {
            if (hadPrevious && !backup.renameTo(gameDataRoot)) {
                throw new IOException("Activation failed and the previous game data could not be restored. Backup remains at: "
                    + backup.getAbsolutePath());
            }
            throw new IOException("Cannot activate imported game data.");
        }

        deleteTree(backup);
    }

    private void ensureAvailableSpace(File directory, long requiredBytes) throws IOException {
        StatFs stat = new StatFs(directory.getAbsolutePath());
        long available = stat.getAvailableBytes();
        if (available < requiredBytes + MIN_FREE_SPACE_BYTES) {
            throw new IOException("Not enough free storage. Free space: "
                + formatBytes(available) + ", required for this file plus safety reserve: "
                + formatBytes(requiredBytes + MIN_FREE_SPACE_BYTES) + ".");
        }
    }

    private void ensureMinimumFreeSpace(File directory) throws IOException {
        StatFs stat = new StatFs(directory.getAbsolutePath());
        long available = stat.getAvailableBytes();
        if (available < MIN_FREE_SPACE_BYTES) {
            throw new IOException("Storage is almost full. At least "
                + formatBytes(MIN_FREE_SPACE_BYTES) + " of free space must remain during import.");
        }
    }

    private static String formatBytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024.0));
    }

    private static String normalizeEntryName(String rawName) throws IOException {
        if (rawName == null || rawName.indexOf('\0') >= 0
                || rawName.startsWith("/") || rawName.startsWith("\\")
                || rawName.matches("^[A-Za-z]:.*")) {
            throw new IOException("Invalid absolute or malformed archive path.");
        }
        String normalized = rawName.replace('\\', '/');
        while (normalized.startsWith("./")) normalized = normalized.substring(2);
        while (normalized.endsWith("/") && normalized.length() > 0) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static boolean isExcludedEntry(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("game.jar")
            || lower.startsWith("jre/")
            || lower.startsWith("_commonredist/");
    }

    private static boolean deleteTree(File file) {
        if (file == null || !file.exists()) return true;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                if (!deleteTree(child)) return false;
            }
        }
        return file.delete() || !file.exists();
    }

    private void startGame() {
        if (!hasCompleteGameData()) {
            if ("internal".equals(BuildConfig.GAME_DATA_MODE)) {
                showFatalImportError(new IOException("Required game data is missing or incomplete."));
            } else if (status != null) {
                status.setText("Game data is incomplete. Import the game archive again.");
                startButton.setEnabled(false);
            }
            return;
        }

        try {
            gameLaunchPending = true;
            if (startButton != null) startButton.setEnabled(false);
            startActivity(new Intent(this, GameActivity.class));
        } catch (RuntimeException error) {
            gameLaunchPending = false;
            if (status != null) {
                status.setText("Could not start the game:\n" + safeMessage(error));
                if (startButton != null) startButton.setEnabled(true);
            } else {
                showFatalImportError(new IOException("Could not start the game: " + safeMessage(error), error));
            }
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
            ? error.getClass().getSimpleName()
            : message;
    }

    private static final class ImportStats {
        long bytesUntilSpaceCheck = SPACE_CHECK_INTERVAL_BYTES;
    }
}
