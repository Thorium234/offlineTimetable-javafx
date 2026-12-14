package com.thorium.ui.update;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ProgressBar;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.logging.Level;
import java.util.logging.Logger;

public class UpdateManager {

    private static final Logger LOG = Logger.getLogger(UpdateManager.class.getName());
    private static final GitHubUpdateService SERVICE = new GitHubUpdateService();

    public static void checkInBackground(Stage owner) {
        Thread t = new Thread(() -> {
            try {
                GitHubUpdateService.ReleaseInfo rel = SERVICE.checkLatest();
                if (GitHubUpdateService.isNewer(rel.tagName(), AppVersion.current())) {
                    Platform.runLater(() -> promptUpdate(owner, rel));
                }
            } catch (Exception e) {
                LOG.log(Level.FINE, "Update check failed", e);
            }
        }, "thorium-update-check");
        t.setDaemon(true);
        t.start();
    }

    public static void checkNow(Window owner) {
        Task<GitHubUpdateService.ReleaseInfo> task = new Task<>() {
            @Override
            protected GitHubUpdateService.ReleaseInfo call() throws Exception {
                return SERVICE.checkLatest();
            }
        };
        task.setOnSucceeded(e -> {
            GitHubUpdateService.ReleaseInfo rel = task.getValue();
            if (GitHubUpdateService.isNewer(rel.tagName(), AppVersion.current())) {
                promptUpdate(owner, rel);
            } else {
                Alert a = new Alert(Alert.AlertType.INFORMATION);
                a.setTitle("Updates");
                a.setHeaderText("You are up to date");
                a.setContentText("Current version: " + AppVersion.current());
                a.initOwner(owner);
                a.showAndWait();
            }
        });
        task.setOnFailed(e -> {
            Alert a = new Alert(Alert.AlertType.ERROR);
            a.setTitle("Updates");
            a.setHeaderText("Update check failed");
            a.setContentText(String.valueOf(task.getException()));
            a.initOwner(owner);
            a.showAndWait();
        });
        Thread t = new Thread(task, "thorium-update-check-now");
        t.setDaemon(true);
        t.start();
    }

    private static void promptUpdate(Window owner, GitHubUpdateService.ReleaseInfo rel) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("Update Available");
        alert.setHeaderText("Version " + rel.tagName() + " is available");
        alert.setContentText(rel.body() == null ? "" : rel.body());
        alert.initOwner(owner);
        if (alert.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        if (rel.assetUrl() == null) {
            Alert a = new Alert(Alert.AlertType.INFORMATION);
            a.setTitle("Update");
            a.setHeaderText("No installer found in release");
            a.setContentText("Open the release page to download manually.");
            a.initOwner(owner);
            a.showAndWait();
            return;
        }
        downloadAndInstall(owner, rel);
    }

    private static void downloadAndInstall(Window owner, GitHubUpdateService.ReleaseInfo rel) {
        Alert progress = new Alert(Alert.AlertType.NONE);
        progress.setTitle("Downloading update");
        progress.setHeaderText("Downloading " + rel.assetName());
        ProgressBar bar = new ProgressBar(0);
        bar.setPrefWidth(320);
        progress.getDialogPane().setContent(bar);
        progress.initOwner(owner);
        progress.show();

        Task<Path> task = new Task<>() {
            @Override
            protected Path call() throws Exception {
                Path target = Paths.get(System.getProperty("java.io.tmpdir"), rel.assetName());
                return SERVICE.download(rel.assetUrl(), target, p -> Platform.runLater(() -> bar.setProgress(p)));
            }
        };
        task.setOnSucceeded(e -> {
            progress.close();
            try {
                new ProcessBuilder(task.getValue().toString()).inheritIO().start();
                Platform.exit();
            } catch (IOException ex) {
                LOG.log(Level.SEVERE, "Failed to launch installer", ex);
            }
        });
        task.setOnFailed(e -> {
            progress.close();
            Alert a = new Alert(Alert.AlertType.ERROR);
            a.setTitle("Update");
            a.setHeaderText("Download failed");
            a.setContentText(String.valueOf(task.getException()));
            a.initOwner(owner);
            a.showAndWait();
        });
        Thread t = new Thread(task, "thorium-update-download");
        t.setDaemon(true);
        t.start();
    }
}
