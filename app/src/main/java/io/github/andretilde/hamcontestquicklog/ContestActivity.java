package io.github.andretilde.hamcontestquicklog;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class ContestActivity extends QuicklogActivity {
    private static final String PREFERENCES = "wavelog-server";
    private static final String PENDING_ID = "pending-id";
    private static final String PENDING_CONTEST = "pending-contest";
    private static final String PENDING_BODY = "pending-body";
    private static final String REMOTE_ID = "remote-id";
    private static final String[] MODES = {"FM", "SSB", "CW", "AM", "FT8", "FT4", "RTTY", "DIGITALVOICE", "SSTV"};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmmss", Locale.ROOT);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private Bundle draft;
    private ContestClient client;
    private List<ContestClient.Contest> contests = Collections.emptyList();
    private ContestClient.Contest selected;
    private List<ContestClient.Station> stations = Collections.emptyList();
    private ContestClient.Station station;
    private boolean pota;
    private ContestClient.Submission pending;
    private long selectedId;
    private String message = "";
    private boolean error;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFERENCES, MODE_PRIVATE);
        draft = state == null ? new Bundle() : state.getBundle("draft");
        if (draft == null) draft = new Bundle();
        pota = getIntent().getBooleanExtra("pota", false);
        selectedId = prefs.getLong(pota ? "pota-station" : "contest", 0);
        String base = prefs.getString("server", "");
        if (!base.isEmpty()) client = new ContestClient(base, prefs.getString("token", ""));
        String id = prefs.getString(PENDING_ID, "");
        if (!id.isEmpty()) {
            pending = new ContestClient.Submission(prefs.getLong(PENDING_CONTEST, 0),
                    UUID.fromString(id), prefs.getString(PENDING_BODY, ""));
            message = (pending.contestId() == 0 ? "A POTA" : "A contest") + " QSO is awaiting confirmation.";
        }
        if (client == null || pending != null) render();
        else loadOptions();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBundle("draft", draft);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private void render() {
        ScrollView scroll = new ScrollView(this);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                var keyboard = insets.getInsets(WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard.bottom));
                return WindowInsets.CONSUMED;
            });
        }
        LinearLayout form = column(20);
        form.setFocusableInTouchMode(true);
        scroll.addView(form);
        setContentView(scroll);
        scroll.requestApplyInsets();
        form.requestFocus();

        title(form, pota ? "Parks on the Air" : "Wavelog contest", 26);
        if (client != null) title(form, client.base(), 14).setTextColor(MUTED);
        LinearLayout actions = row(form);
        addButton(actions, client == null ? "Set server" : "Server settings", this::settings);
        addButton(actions, "Change activity", this::finish);

        if (!message.isEmpty()) {
            TextView status = title(form, message, 15);
            status.setTextColor(error ? 0xFFFFB4A1 : 0xFFB9F36D);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
        if (client == null) {
            title(form, pota
                    ? "Connect Wavelog v2 to log a hunt or activation. Choose a station profile with your park reference when activating."
                    : "Connect Wavelog v2 and select an existing contest session. Your station profile supplies your location.", 17);
            title(form, pota ? "Token scopes  ·  station:read, qso:read, qso:write"
                    : "Token scopes  ·  contest:read, contest:write, qso:read, qso:write", 14);
            return;
        }
        if (pending != null) {
            title(form, "Pending QSO  " + pending.id(), 14);
            addButton(form, "Check and finish logging", () -> sendPending(false));
            addButton(form, "Discard pending QSO", this::confirmDiscard);
            return;
        }

        addButton(form, pota ? "Refresh stations" : "Refresh contests", this::loadOptions);
        if (pota) {
            if (stations.isEmpty()) return;
            title(form, "My station · Choose a park profile to activate or a home profile to hunt.", 15);
            addButton(form, station == null ? "Choose station" : station.toString(), this::chooseStation);
            if (station == null) return;
            title(form, station.park().isEmpty() ? "Hunting" : "Activating " + station.park(), 18);
        } else {
            if (contests.isEmpty()) return;
            addButton(form, selected == null ? "Choose contest" : selected.toString(), this::chooseContest);
            if (selected == null) return;
            title(form, "My location · Wavelog station " + selected.stationId(), 15);
        }
        field(form, "Contacted callsign", "call", callInput(), "");
        field(form, "Frequency (MHz)", "frequency",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, "");
        addButton(form, "Mode  " + draft.getString("mode", MODES[0]), this::chooseMode);
        LinearLayout reports = row(form);
        report(reports, "sent", "rst_sent");
        report(reports, "received", "rst_rcvd");
        if (pota) {
            field(form, station.park().isEmpty() ? "Their park (e.g. US-0001)" : "Their park (optional, park-to-park)",
                    "pota_ref", callInput(), "");
            title(form, "Saves to Wavelog. Activators upload their ADIF log to POTA separately.", 14);
        } else {
            Exchange exchange = selected.exchange();
            if (exchange.serial()) {
                LinearLayout serials = row(form);
                field(serials, "Serial sent", "stx", InputType.TYPE_CLASS_NUMBER, "");
                field(serials, "Serial received", "srx", InputType.TYPE_CLASS_NUMBER, "");
            }
            if (exchange.text()) {
                LinearLayout fields = row(form);
                field(fields, "Exchange sent", "stx_string", callInput(), "");
                String received = switch (exchange.copyTo()) {
                    case "locator" -> "Grid received";
                    case "qth" -> "QTH received";
                    case "state" -> "State received";
                    case "dok" -> "DOK received";
                    default -> "Exchange received";
                };
                field(fields, received, "srx_string", callInput(), "");
            }
            if (exchange.grid()) {
                field(form, "Their grid square", "gridsquare", callInput(), "");
            } else if (!exchange.copyTo().equals("locator")) {
                field(form, "Their grid square (optional)", "gridsquare", callInput(), "");
            }
        }
        addButton(form, "Send QSO", this::submit);
    }

    private void settings() {
        LinearLayout panel = column(20);
        EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("https://wavelog.example");
        url.setText(client == null ? "" : client.base());
        url.setEnabled(pending == null);
        panel.addView(url);
        EditText token = new EditText(this);
        token.setSingleLine(true);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setHint("Wavelog API v2 bearer token");
        String savedToken = prefs.getString("token", "");
        String savedUrl = client == null ? "" : client.base();
        token.setText(savedToken);
        panel.addView(token);
        watch(url, value -> {
            if (!savedUrl.equals(value.trim()) && savedToken.contentEquals(token.getText())) token.setText("");
        });
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Server settings").setView(panel)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String secret = token.getText().toString().trim();
            ContestClient configured;
            try {
                configured = new ContestClient(url.getText().toString(), secret);
            } catch (IllegalArgumentException failure) {
                showError(failure.getMessage());
                return;
            }
            if (pending == null && (client == null || !client.base().equals(configured.base())
                    || !savedToken.equals(secret))) {
                selectedId = 0;
                selected = null;
                contests = Collections.emptyList();
                stations = Collections.emptyList();
                station = null;
                prefs.edit().remove("contest").remove("pota-station").apply();
                draft.clear();
            }
            client = configured;
            prefs.edit().putString("server", configured.base()).putString("token", secret).apply();
            dialog.dismiss();
            if (pending == null) loadOptions();
            else render();
        });
    }

    private void loadOptions() {
        ContestClient request = client;
        if (pota) {
            start("Loading stations…", request::stations, result -> {
                stations = result;
                station = stations.stream().filter(s -> s.id() == selectedId).findFirst().orElse(null);
                if (station == null && stations.size() == 1) assignStation(stations.get(0));
                return stations.isEmpty() ? "Create a station location in Wavelog first." : "";
            }, ContestActivity::failureMessage);
            return;
        }
        start("Loading contests…", request::contests, result -> {
            contests = result;
            selected = contests.stream().filter(c -> c.id() == selectedId).findFirst().orElse(null);
            if (selected == null && contests.size() == 1) assignContest(contests.get(0));
            return contests.isEmpty() ? "This server has no contests." : "";
        }, ContestActivity::failureMessage);
    }

    private void chooseStation() {
        String[] names = stations.stream().map(ContestClient.Station::toString).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("My station").setItems(names, (dialog, index) -> {
            assignStation(stations.get(index));
            render();
        }).show();
    }

    private void assignStation(ContestClient.Station profile) {
        if (profile.id() != selectedId) draft.remove("pota_ref");
        station = profile;
        selectedId = profile.id();
        prefs.edit().putLong("pota-station", selectedId).apply();
    }

    private void chooseContest() {
        String[] names = contests.stream().map(ContestClient.Contest::toString).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("Choose contest").setItems(names, (dialog, index) -> {
            assignContest(contests.get(index));
            render();
        }).show();
    }

    private void assignContest(ContestClient.Contest contest) {
        if (contest.id() != selectedId) {
            for (String key : new String[]{"stx", "srx", "stx_string", "srx_string", "gridsquare"}) draft.remove(key);
        }
        selected = contest;
        selectedId = contest.id();
        prefs.edit().putLong("contest", selectedId).apply();
    }

    private void chooseMode() {
        new AlertDialog.Builder(this).setTitle("Radio mode").setItems(MODES, (dialog, index) -> {
            if (!MODES[index].equals(draft.getString("mode", MODES[0]))) {
                draft.remove("rst_sent");
                draft.remove("rst_rcvd");
                draft.putString("mode", MODES[index]);
            }
            render();
        }).show();
    }

    private String defaultReport() {
        return switch (draft.getString("mode", MODES[0])) {
            case "CW", "RTTY" -> "599";
            case "FT4", "FT8" -> "";
            default -> "59";
        };
    }

    private void report(LinearLayout reports, String direction, String key) {
        String fallback = defaultReport();
        if (!fallback.equals("59")) {
            field(reports, (fallback.isEmpty() ? "dB " : "RST ") + direction, key, callInput(), fallback);
            return;
        }
        String label = "RS " + direction;
        String report = value(key, fallback);
        addButton(reports, label + "\n" + (report.isEmpty() ? "—" : report), () ->
                chooseReport(label, report, true, value -> {
                    draft.putString(key, value);
                    render();
                }));
    }

    private void submit() {
        String call = value("call", "").toUpperCase(Locale.ROOT);
        if (!call.matches("[A-Z0-9/]{3,20}")) {
            showError("Enter the contacted callsign using letters, digits, or /.");
            return;
        }
        long hz;
        String band;
        try {
            hz = new BigDecimal(value("frequency", "").replace(',', '.')).movePointRight(6).longValueExact();
            band = AdifBand.forFrequency(hz);
        } catch (ArithmeticException | IllegalArgumentException invalid) {
            showError("Enter an amateur-band frequency in MHz, for example 145.500.");
            return;
        }
        try {
            UUID id = UUID.randomUUID();
            LocalDateTime utc = LocalDateTime.now(ZoneOffset.UTC);
            JSONObject qso = new JSONObject();
            qso.put("station_profile_id", pota ? station.id() : selected.stationId());
            qso.put("call", call);
            qso.put("qso_date", utc.toLocalDate().toString());
            qso.put("time_on", utc.format(TIME));
            qso.put("freq", hz);
            qso.put("band", band);
            qso.put("mode", draft.getString("mode", MODES[0]));
            qso.put("comment", ContestClient.marker(id));
            for (String key : new String[]{"rst_sent", "rst_rcvd"}) {
                String value = value(key, defaultReport());
                if (!value.isEmpty()) qso.put(key, value);
            }
            if (pota) Exchange.addParks(qso, station.park(), value("pota_ref", ""));
            else selected.exchange().addTo(qso, key -> value(key, ""));
            // Zero denotes a standalone Wavelog QSO with no contest link.
            ContestClient.Submission submission = new ContestClient.Submission(pota ? 0 : selectedId, id, qso.toString());
            // Record the recovery marker before the first POST.
            if (!prefs.edit().putString(PENDING_ID, submission.id().toString())
                    .putLong(PENDING_CONTEST, submission.contestId())
                    .putString(PENDING_BODY, submission.body()).remove(REMOTE_ID).commit()) {
                clearPending();
                showError("The app could not save the pending QSO on this device.");
                return;
            }
            pending = submission;
            sendPending(true);
        } catch (IllegalArgumentException invalid) {
            showError(invalid.getMessage());
        } catch (JSONException failure) {
            showError("Could not format the QSO.");
        }
    }

    private void sendPending(boolean firstAttempt) {
        ContestClient request = client;
        ContestClient.Submission qso = pending;
        start(firstAttempt ? "Sending QSO…" : "Checking Wavelog…", () -> {
            long id = prefs.getLong(REMOTE_ID, 0);
            if (id == 0) {
                try {
                    id = firstAttempt ? request.create(qso) : request.find(qso);
                } catch (ContestClient.Rejected rejected) {
                    if (firstAttempt && (rejected.status == 400 || rejected.status == 401
                            || rejected.status == 403 || rejected.status == 404 || rejected.status == 422)) {
                        throw new CreateRejected(rejected);
                    }
                    throw rejected;
                }
                if (id == 0) return false;
                prefs.edit().putLong(REMOTE_ID, id).commit();
            }
            if (qso.contestId() != 0) request.link(qso, id);
            return true;
        }, saved -> {
            if (!saved) return "Wavelog has no matching QSO yet. Check again before discarding.";
            clearPending();
            for (String key : new String[]{"call", "rst_rcvd", "stx", "srx", "srx_string", "gridsquare", "pota_ref"}) {
                draft.remove(key);
            }
            return qso.contestId() == 0 ? "POTA QSO saved in Wavelog." : "QSO saved in the contest session.";
        }, failure -> {
            if (failure instanceof CreateRejected rejected) {
                clearPending();
                return failureMessage(rejected.original);
            }
            return failureMessage(failure) + " The QSO is still pending.";
        });
    }

    private static final class CreateRejected extends IOException {
        final ContestClient.Rejected original;

        CreateRejected(ContestClient.Rejected failure) {
            super(failure);
            original = failure;
        }
    }

    private void clearPending() {
        pending = null;
        prefs.edit().remove(PENDING_ID).remove(PENDING_CONTEST).remove(PENDING_BODY).remove(REMOTE_ID).apply();
    }

    private void confirmDiscard() {
        new AlertDialog.Builder(this).setMessage("Discard this pending request? A QSO already received by the server will stay in its log.")
                .setNegativeButton("Cancel", null).setPositiveButton("Discard", (dialog, which) -> {
                    clearPending();
                    message = "";
                    error = false;
                    if (pota ? stations.isEmpty() : contests.isEmpty()) loadOptions();
                    else render();
                }).show();
    }

    private <T> void start(String label, Callable<T> operation,
                           Function<T, String> success, Function<Exception, String> failure) {
        busy = true;
        message = label;
        error = false;
        render();
        worker.execute(() -> {
            try {
                T result = operation.call();
                runOnUiThread(() -> complete(() -> success.apply(result), false));
            } catch (Exception problem) {
                runOnUiThread(() -> complete(() -> failure.apply(problem), true));
            }
        });
    }

    private void complete(Supplier<String> result, boolean failed) {
        if (isDestroyed() || isFinishing()) return;
        busy = false;
        error = failed;
        message = result.get();
        render();
    }

    private static String failureMessage(Exception failure) {
        if (failure instanceof java.net.SocketTimeoutException) return "The contest server timed out.";
        if (failure instanceof java.net.UnknownHostException) return "Could not resolve the contest server.";
        if (failure instanceof javax.net.ssl.SSLException) return "Could not establish HTTPS with the contest server.";
        if (failure instanceof JSONException) return "Wavelog returned an unexpected response.";
        return failure instanceof IOException && failure.getMessage() != null
                ? failure.getMessage() : "Could not contact the contest server.";
    }

    private String value(String key, String fallback) { return draft.getString(key, fallback).trim(); }

    private void showError(String text) {
        new AlertDialog.Builder(this).setMessage(text).setPositiveButton("OK", null).show();
    }

    private int callInput() {
        return InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    }

    private void field(LinearLayout parent, String label, String key, int inputType, String fallback) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        title(group, label, 14);
        EditText view = new EditText(this);
        view.setSingleLine(true);
        view.setInputType(inputType);
        view.setContentDescription(label);
        view.setText(draft.getString(key, fallback));
        view.setEnabled(!busy);
        watch(view, value -> draft.putString(key, value));
        group.addView(view);
        parent.addView(group, layout(parent));
    }

    private void watch(EditText view, Consumer<String> changed) {
        view.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                changed.accept(value.toString());
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private LinearLayout column(int padding) {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(dp(padding), dp(12), dp(padding), dp(12));
        return view;
    }

    private TextView title(LinearLayout parent, String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setPadding(0, dp(4), 0, dp(4));
        parent.addView(view);
        return view;
    }

    private void addButton(LinearLayout parent, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF304132));
        button.setTextColor(busy ? MUTED : GREEN);
        button.setEnabled(!busy);
        button.setOnClickListener(view -> action.run());
        parent.addView(button, layout(parent));
    }

    private LinearLayout.LayoutParams layout(LinearLayout parent) {
        return parent.getOrientation() == LinearLayout.HORIZONTAL
                ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2);
    }
}
