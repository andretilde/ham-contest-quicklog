package io.github.andretilde.hamcontestquicklog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Group selection, Android's document picker and explicit one-way upload. */
final class LocalBook {
    static final int EXPORT = 21;
    private final ContestActivity screen;
    private final LocalLog log;
    private LocalLog.Group exporting;

    LocalBook(ContestActivity screen, Bundle state) {
        this.screen = screen;
        log = LocalLog.get(screen);
        String[] group = state == null ? null : state.getStringArray("export");
        if (group != null) exporting = new LocalLog.Group(group[0], group[1], group[2]);
    }

    void saveState(Bundle state) {
        if (exporting != null) state.putStringArray("export", exporting.args());
    }

    void open(ContestClient client, Runnable settings) {
        screen.start("Opening local log…", log::groups, groups -> {
            if (groups.isEmpty()) return "No local QSOs yet. Save a contact to start a log.";
            String[] labels = groups.stream().map(Object::toString).toArray(String[]::new);
            new AlertDialog.Builder(screen).setTitle("Local logs · UTC")
                    .setItems(labels, (dialog, index) -> actions(groups.get(index), client, settings))
                    .setNeutralButton("Server settings", (d, w) -> settings.run())
                    .setNegativeButton("Close", null).show();
            return "";
        }, failure -> "Could not open the local log.");
    }

    private void actions(LocalLog.Summary summary, ContestClient client, Runnable settings) {
        LocalLog.Group group = summary.group();
        screen.start("Opening contacts…", () -> log.preview(group), preview -> {
            showActions(summary, client, settings, preview);
            return "";
        }, failure -> "Could not read the local log.");
    }

    private void showActions(LocalLog.Summary summary, ContestClient client, Runnable settings, String preview) {
        LocalLog.Group group = summary.group();
        int remaining = summary.count() - summary.synced();
        var dialog = new AlertDialog.Builder(screen).setTitle(group.label())
                .setMessage(LocalLog.quantity(summary.count()) + " · " + remaining + " unsynced\n"
                        + (group.park().isEmpty() ? "Personal log" : "Export this activation and upload it to POTA.")
                        + "\n\n" + preview.trim())
                .setPositiveButton("Export ADIF", (d, w) -> {
                    exporting = group;
                    Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                            .putExtra(Intent.EXTRA_TITLE, group.filename());
                    screen.startActivityForResult(create, EXPORT);
                }).setNegativeButton("Cancel", null);
        if (remaining > 0) {
            dialog.setNeutralButton(client == null ? "Set server" : "Sync", (d, w) -> {
                if (client == null) settings.run();
                else chooseProfile(group, client, remaining);
            });
        }
        dialog.show();
    }

    void exportResult(int result, Intent data) {
        LocalLog.Group group = exporting;
        exporting = null;
        if (result != Activity.RESULT_OK || group == null || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        screen.start("Writing ADIF…", () -> {
            var stream = screen.getContentResolver().openOutputStream(uri, "wt");
            if (stream == null) throw new IOException("Cannot open the selected file.");
            try (var writer = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.US_ASCII))) {
                return log.export(group, writer);
            }
        }, count -> "Exported " + LocalLog.quantity(count) + " · " + group.label(),
                failure -> "Export failed. Your local log is safe. " + failure.getMessage());
    }

    private void chooseProfile(LocalLog.Group group, ContestClient client, int count) {
        screen.start("Finding matching stations…", client::stations, stations -> {
            List<ContestClient.Station> matches = new ArrayList<>();
            for (var profile : stations) if (group.matches(profile)) matches.add(profile);
            if (matches.isEmpty()) return "Create a matching station in Wavelog for " + group.label() + ".";
            String[] labels = matches.stream().map(s -> s.toString() + " (#" + s.id() + ")").toArray(String[]::new);
            new AlertDialog.Builder(screen).setTitle("Choose Wavelog station")
                    .setItems(labels, (d, index) -> new AlertDialog.Builder(screen)
                            .setTitle("Sync " + LocalLog.quantity(count) + "?")
                            .setMessage(group.label() + "\n" + client.base() + "\n" + labels[index]
                                    + "\nThese are standalone QSOs. Your local copy stays on this device.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Sync", (dialog, which) -> sync(group, client, matches.get(index))).show())
                    .setNegativeButton("Cancel", null).show();
            return "";
        }, ContestActivity::failureMessage);
    }

    private void sync(LocalLog.Group group, ContestClient client, ContestClient.Station profile) {
        screen.start("Syncing to Wavelog…", () -> log.sync(group, client, profile),
                count -> "Synced " + LocalLog.quantity(count) + " to Wavelog.", failure -> {
                    if (failure instanceof LocalLog.Unconfirmed missing) {
                        new AlertDialog.Builder(screen).setTitle("Check Wavelog")
                                .setMessage(missing.getMessage())
                                .setNegativeButton("Keep pending", null)
                                .setPositiveButton("I checked, allow retry", (d, w) ->
                                        screen.start("Updating log…", () -> {
                                            log.resetAttempt(missing.id);
                                            return true;
                                        }, ignored -> "Ready to retry from Local logs.", ContestActivity::failureMessage))
                                .show();
                    }
                    return "Sync stopped. Local QSOs are safe. " + ContestActivity.failureMessage(failure);
                });
    }
}
