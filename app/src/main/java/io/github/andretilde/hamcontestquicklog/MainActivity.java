package io.github.andretilde.hamcontestquicklog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private static final int BACKGROUND = Color.rgb(19, 25, 20);
    private static final int SURFACE = Color.rgb(34, 45, 35);
    private static final int GREEN = Color.rgb(185, 243, 109);
    private static final int INK = Color.rgb(244, 249, 239);
    private static final int MUTED = Color.rgb(181, 199, 181);
    private static final int ERROR = Color.rgb(255, 180, 161);
    private static final Set<String> LOGIN_HOSTS = new HashSet<>(Arrays.asList(TotaClient.HOST, "events.ccc.de", "sso.darc.de"));

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final TotaClient client = new TotaClient();
    private SharedPreferences prefs;
    private LinearLayout root;
    private LinearLayout content;
    private WebView login;
    private TotaClient.Directory directory;
    private List<String> toilets = Collections.emptyList();
    private String toilet = "";
    private String trainingCall = "";
    private String station = "";
    private String operator = "";
    private String otherToilet = "";
    private String sent = "59";
    private String received = "59";
    private String frequency = "430200";
    private String radioMode = "FM";
    private String message = "";
    private boolean trainee;
    private boolean established;
    private boolean traineeContact;
    private boolean toiletContact;
    private boolean refreshing;
    private boolean sending;
    private boolean needsLogin;
    private boolean problem;
    private boolean unconfirmed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("quick-log", MODE_PRIVATE);
        toilet = prefs.getString("toilet", "");
        trainee = prefs.getBoolean("trainee", false);
        trainingCall = prefs.getString("trainingCall", "");
        frequency = prefs.getString("frequency", "430200");
        radioMode = prefs.getString("radioMode", "FM");
        unconfirmed = prefs.getBoolean("pendingConfirmation", false);
        if (state != null) {
            established = state.getBoolean("established");
            traineeContact = state.getBoolean("traineeContact");
            toiletContact = state.getBoolean("toiletContact");
            station = state.getString("station", "");
            operator = state.getString("operator", "");
            otherToilet = state.getString("otherToilet", "");
            sent = state.getString("sent", "59");
            received = state.getString("received", "59");
        }
        CookieManager.getInstance().setAcceptCookie(true);
        refresh(true);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("established", established);
        state.putBoolean("traineeContact", traineeContact);
        state.putBoolean("toiletContact", toiletContact);
        state.putString("station", station);
        state.putString("operator", operator);
        state.putString("otherToilet", otherToilet);
        state.putString("sent", sent);
        state.putString("received", received);
        super.onSaveInstanceState(state);
    }

    private void refresh(boolean loadToilets) {
        refreshing = true;
        String selected = toilet;
        boolean useTraining = trainee;
        render();
        worker.execute(() -> {
            List<String> freshToilets = null;
            TotaClient.Directory freshDirectory = null;
            Exception listError = null;
            Exception logError = null;
            if (loadToilets) {
                try { freshToilets = client.toilets(); }
                catch (Exception failure) { listError = failure; }
            }
            if (!selected.isEmpty()) {
                try { freshDirectory = client.directory(selected, useTraining); }
                catch (Exception failure) { logError = failure; }
            }
            List<String> loadedToilets = freshToilets;
            TotaClient.Directory loadedDirectory = freshDirectory;
            Exception directoryError = logError;
            Exception toiletError = listError;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                refreshing = false;
                if (loadedToilets != null) toilets = loadedToilets;
                directory = loadedDirectory;
                needsLogin = directoryError instanceof TotaClient.SignInRequired;
                if (directory != null) {
                    if (restrictedChannel() && directory.channels().stream().noneMatch(c -> c.frequency().equals(frequency))) {
                        frequency = directory.frequency();
                    }
                }
                Exception failure = directoryError != null ? directoryError : toiletError;
                message = failure == null ? "" : readable(failure);
                problem = failure != null;
                render();
            });
        });
    }

    private void render() {
        if (login != null || isDestroyed()) return;
        makeRoot();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(18), dp(20), dp(24));
        scroll.addView(content);

        content.addView(text(getString(R.string.app_name), 28, INK, true));
        addButton(content, "Contest server", false, !sending,
                () -> startActivity(new Intent(this, ContestActivity.class)));
        LinearLayout location = card();
        location.addView(text("My toilet", 14, MUTED, false));
        if (toilet.isEmpty()) {
            addButton(location, "Choose toilet", true, !refreshing && !toilets.isEmpty(), this::chooseToilet);
            if (refreshing) location.addView(text("Loading toilets…", 15, MUTED, false));
            else if (toilets.isEmpty()) addButton(location, "Reload toilets", false, true, () -> refresh(true));
        } else {
            location.addView(text(toilet, 30, INK, true));
            LinearLayout actions = row(location);
            rowButton(actions, "Change", !sending && !refreshing && !toilets.isEmpty(), this::chooseToilet);
            rowButton(actions, "Leave toilet", !sending && !refreshing, this::leaveToilet);
        }
        addCheck(location, "I am a trainee", trainee, !sending && !refreshing, value -> {
            trainee = value;
            prefs.edit().putBoolean("trainee", value).apply();
            if (!value && !toilet.isEmpty() && directory != null) refresh(false);
            else render();
        });
        if (trainee) {
            location.addView(text("Trainer’s training callsign", 14, MUTED, false));
            location.addView(search("Training callsign", trainingCall,
                    directory == null ? Collections.emptyList() : directory.training(), value -> {
                        trainingCall = value;
                        prefs.edit().putString("trainingCall", value).apply();
                    }));
        }

        if (!message.isEmpty()) {
            TextView status = text(message, 15, problem ? ERROR : GREEN, false);
            status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            content.addView(status);
        }
        if (needsLogin) {
            addButton(content, "Sign in to TOTA Watch", true, !sending && !refreshing, this::showLogin);
        } else if (refreshing && !toilet.isEmpty()) {
            content.addView(text("Loading callsigns…", 15, MUTED, false));
        } else if (directory == null && !toilet.isEmpty()) {
            addButton(content, "Reload logging form", false, !sending, () -> refresh(toilets.isEmpty()));
        } else if (toilets.isEmpty() && !toilet.isEmpty()) {
            addButton(content, "Reload toilets", false, !sending, () -> refresh(true));
        }

        if (unconfirmed) {
            LinearLayout warning = card();
            warning.addView(text("Save unconfirmed. Check your TOTA Watch profile before sending again.", 15, ERROR, false));
            addButton(warning, "Open TOTA Watch profile", false, !sending && !refreshing,
                    () -> showWebsite("/profile/"));
            addButton(warning, "I checked my log", false, !sending, () -> setUnconfirmed(false));
        }
        if (toilet.isEmpty()) return;
        LinearLayout qso = card();
        if (!established) {
            qso.addView(text("QSO established?", 22, INK, true));
            qso.addView(text("Waiting for a contact.", 15, MUTED, false));
            addButton(qso, "Yes, log QSO", true, !sending, () -> { established = true; render(); });
            return;
        }

        qso.addView(text("Log QSO", 22, INK, true));
        qso.addView(text("Station callsign", 14, MUTED, false));
        List<String> known = directory == null ? Collections.emptyList() : directory.stations();
        qso.addView(search("Station callsign", station, known, value -> station = value));
        addCheck(qso, "Contact is a trainee", traineeContact, !sending, value -> {
            traineeContact = value;
            render();
        });
        if (traineeContact) {
            qso.addView(text("Contacted operator (trainee name)", 14, MUTED, false));
            qso.addView(search("Trainee name", operator, known, value -> operator = value));
        }
        LinearLayout reports = row(qso);
        reportButton(reports, "RS sent", sent, true);
        reportButton(reports, "RS received", received, false);
        addCheck(qso, "Toilet-to-toilet", toiletContact, !sending, value -> {
            toiletContact = value;
            render();
        });
        if (toiletContact) {
            addButton(qso, otherToilet.isEmpty() ? "Choose their toilet" : "Their toilet  " + otherToilet,
                    false, !sending && !toilets.isEmpty(), this::chooseOtherToilet);
        }
        addButton(qso, radioMode + "  ·  " + frequency + " kHz", false,
                !sending && directory != null, this::chooseRadio);
        addButton(qso, sending ? "Sending…" : "Send QSO", true,
                !sending && !refreshing && directory != null && !unconfirmed, this::send);
        addButton(qso, "Back to waiting", false, !sending, () -> { clearContact(); render(); });
    }

    private void chooseToilet() {
        picker("My toilet", toilets, value -> {
            if (toilet.equals(value)) return;
            toilet = value;
            if (toilet.equals(otherToilet)) otherToilet = "";
            prefs.edit().putString("toilet", toilet).apply();
            refresh(false);
        });
    }

    private void leaveToilet() {
        toilet = "";
        prefs.edit().remove("toilet").apply();
        directory = null;
        needsLogin = false;
        message = "";
        clearContact();
        render();
    }

    private void chooseOtherToilet() {
        List<String> choices = new ArrayList<>(toilets);
        choices.remove(toilet);
        picker("Their toilet", choices, value -> { otherToilet = value; render(); });
    }

    private void reportButton(LinearLayout row, String label, String report, boolean outgoing) {
        Button tile = button(label + "\n" + report, false, !sending, () -> chooseReport(outgoing));
        tile.setMinHeight(dp(68));
        row.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void chooseReport(boolean outgoing) {
        String report = outgoing ? sent : received;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22), dp(8), dp(22), 0);

        TextView readout = text(report, 52, GREEN, true);
        readout.setGravity(Gravity.CENTER);
        readout.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        panel.addView(readout, new LinearLayout.LayoutParams(-1, dp(84)));

        SignalMeter readability = addMeter(panel, "Readability", 5, report.charAt(0) - '0');
        SignalMeter strength = addMeter(panel, "Signal strength", 9, report.charAt(1) - '0');
        Runnable update = () -> readout.setText(reportValue(readability, strength));
        watchMeter(readability, update);
        watchMeter(strength, update);

        new AlertDialog.Builder(this).setTitle(outgoing ? "RS sent" : "RS received").setView(panel)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Set report", (dialog, which) -> {
                    String value = reportValue(readability, strength);
                    if (outgoing) sent = value;
                    else received = value;
                    render();
                }).show();
    }

    private SignalMeter addMeter(LinearLayout panel, String label, int max, int value) {
        panel.addView(text(label, 15, INK, true));
        SignalMeter meter = new SignalMeter(this, label, max, value, GREEN, Color.rgb(61, 81, 64));
        panel.addView(meter, new LinearLayout.LayoutParams(-1, dp(54)));
        LinearLayout scale = row(panel);
        scale.setPadding(dp(16), 0, dp(16), dp(10));
        TextView low = text("1", 13, MUTED, false);
        TextView high = text(Integer.toString(max), 13, MUTED, false);
        high.setGravity(Gravity.END);
        scale.addView(low, new LinearLayout.LayoutParams(0, -2, 1));
        scale.addView(high, new LinearLayout.LayoutParams(0, -2, 1));
        return meter;
    }

    private static String reportValue(SignalMeter readability, SignalMeter strength) {
        return Integer.toString(readability.getProgress() * 10 + strength.getProgress());
    }

    private void watchMeter(SignalMeter meter, Runnable update) {
        meter.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                bar.invalidate();
                update.run();
                if (fromUser) bar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    private void chooseRadio() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), 0, dp(20), 0);
        boolean channelOnly = restrictedChannel();
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(frequency);
        input.setHint("Frequency in kHz");
        String[] selected = {frequency, radioMode};
        if (channelOnly) {
            List<TotaClient.Channel> channels = directory.channels();
            Button channelButton = button(channelLabel(channels, frequency), false, true, () -> {});
            channelButton.setOnClickListener(v -> {
                String[] labels = channels.stream().map(TotaClient.Channel::label).toArray(String[]::new);
                new AlertDialog.Builder(this).setTitle("Channel").setItems(labels, (dialog, index) -> {
                    selected[0] = channels.get(index).frequency();
                    channelButton.setText(channels.get(index).label());
                }).show();
            });
            panel.addView(channelButton);
        } else {
            panel.addView(text("Frequency in kHz", 14, MUTED, false));
            panel.addView(input);
        }
        Button modeButton = button("Mode  " + radioMode, false, true, () -> {});
        modeButton.setOnClickListener(v -> picker("Radio mode", directory.modes(), value -> {
            selected[1] = value;
            modeButton.setText("Mode  " + value);
        }));
        panel.addView(modeButton);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Radio settings").setView(panel)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = channelOnly ? selected[0] : input.getText().toString().trim();
            if (!validFrequency(value)) {
                input.setError("Use 1810–24250000 kHz");
                return;
            }
            frequency = value;
            radioMode = selected[1];
            prefs.edit().putString("frequency", frequency).putString("radioMode", radioMode).apply();
            dialog.dismiss();
            render();
        });
    }

    private boolean restrictedChannel() { return directory != null && directory.channelOnly() && !trainee; }

    private static String channelLabel(List<TotaClient.Channel> channels, String frequency) {
        return channels.stream().filter(c -> c.frequency().equals(frequency))
                .map(TotaClient.Channel::label).findFirst().orElse("Choose channel");
    }

    private static boolean validFrequency(String frequency) {
        try {
            int value = Integer.parseInt(frequency);
            return value >= 1810 && value <= 24250000;
        } catch (NumberFormatException failure) {
            return false;
        }
    }

    private void send() {
        String call = TotaClient.normalize(station);
        String contacted = traineeContact ? TotaClient.normalize(operator) : "";
        String training = trainee ? TotaClient.normalize(trainingCall) : "";
        if (!validCall(call)) { showError("Enter a station callsign (3–20 letters, digits or /)."); return; }
        if (trainee && !validCall(training)) { showError("Choose your trainer’s training callsign."); return; }
        if (traineeContact && !validCall(contacted)) { showError("Enter the contacted trainee’s name or identifier."); return; }
        if (traineeContact && call.equals(contacted)) { showError("Use the station callsign and the trainee’s own identifier."); return; }
        if (toiletContact && otherToilet.isEmpty()) { showError("Choose the other toilet."); return; }
        if (!validFrequency(frequency) || (restrictedChannel() && directory.channels().stream()
                .noneMatch(channel -> channel.frequency().equals(frequency)))) {
            showError("Choose a valid radio channel or frequency.");
            return;
        }
        TotaClient.Contact contact = new TotaClient.Contact(toilet, trainee, training, call, contacted,
                toiletContact ? otherToilet : "", sent, received, frequency, radioMode);
        sending = true;
        message = "";
        prefs.edit().putBoolean("pendingConfirmation", true).commit();
        render();
        run(() -> client.save(contact), result -> {
            sending = false;
            prefs.edit().remove("pendingConfirmation").commit();
            message = result;
            problem = false;
            clearContact();
            render();
        }, failure -> {
            sending = false;
            unconfirmed = failure instanceof TotaClient.Unconfirmed;
            if (!unconfirmed) prefs.edit().remove("pendingConfirmation").commit();
            needsLogin = failure instanceof TotaClient.SignInRequired;
            message = unconfirmed ? "" : readable(failure);
            problem = true;
            render();
        });
    }

    private static boolean validCall(String call) { return call.matches("[\\p{L}\\p{N}/]{3,20}"); }

    private void setUnconfirmed(boolean value) {
        unconfirmed = value;
        prefs.edit().putBoolean("pendingConfirmation", value).apply();
        render();
    }

    private void clearContact() {
        established = false;
        traineeContact = false;
        toiletContact = false;
        station = "";
        operator = "";
        otherToilet = "";
        sent = "59";
        received = "59";
    }

    private void showError(String error) {
        new AlertDialog.Builder(this).setMessage(error).setPositiveButton("OK", null).show();
    }

    private void showLogin() { showWebsite("/login"); }

    private void showWebsite(String path) {
        if (login != null) return;
        makeRoot();
        boolean signingIn = path.equals("/login");
        addButton(root, signingIn ? "Return to logger" : "Back to logger", false, true, this::closeSite);
        login = new WebView(this);
        login.getSettings().setJavaScriptEnabled(true);
        login.getSettings().setDomStorageEnabled(true);
        login.getSettings().setAllowFileAccess(false);
        login.getSettings().setAllowContentAccess(false);
        login.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && !allowedLoginUri(request.getUrl());
            }

            @Override public void onPageFinished(WebView view, String url) {
                Uri uri = Uri.parse(url);
                if (signingIn && allowedLoginUri(uri) && TotaClient.HOST.equals(uri.getHost())) {
                    view.evaluateJavascript("Boolean(document.querySelector('nav a[href=\"/profile/\"]'))",
                            result -> { if (view == login && "true".equals(result)) closeSite(); });
                }
            }
        });
        root.addView(login, new LinearLayout.LayoutParams(-1, 0, 1));
        login.loadUrl(TotaClient.BASE + path);
    }

    private static boolean allowedLoginUri(Uri uri) {
        String host = uri.getHost();
        return host != null && "https".equals(uri.getScheme()) && LOGIN_HOSTS.contains(host);
    }

    private void closeSite() {
        if (login == null) return;
        root.removeView(login);
        login.destroy();
        login = null;
        CookieManager.getInstance().flush();
        refresh(toilets.isEmpty());
    }

    @Override public void onBackPressed() {
        if (login != null) closeSite();
        else if (established && !sending) { clearContact(); render(); }
        else if (!sending) super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (login != null) {
            root.removeView(login);
            login.destroy();
            login = null;
        }
        worker.shutdown();
        super.onDestroy();
    }

    private <T> void run(Callable<T> action, Consumer<T> success, Consumer<Exception> error) {
        worker.execute(() -> {
            try {
                T result = action.call();
                runOnUiThread(() -> { if (!isDestroyed()) success.accept(result); });
            } catch (Exception failure) {
                runOnUiThread(() -> { if (!isDestroyed()) error.accept(failure); });
            }
        });
    }

    private static String readable(Exception failure) {
        if (failure instanceof java.net.SocketTimeoutException) return "TOTA Watch timed out. Try again.";
        if (failure instanceof java.net.UnknownHostException) return "Could not reach TOTA Watch. Check your connection.";
        return failure.getMessage() == null ? "Could not reach TOTA Watch." : failure.getMessage();
    }

    private void picker(String title, List<String> choices, Consumer<String> callback) {
        if (choices.isEmpty()) return;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), 0, dp(12), 0);
        EditText filter = new EditText(this);
        filter.setSingleLine(true);
        filter.setHint("Search");
        panel.addView(filter);
        android.widget.ListView list = new android.widget.ListView(this);
        panel.addView(list, new LinearLayout.LayoutParams(-1, dp(280)));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, new ArrayList<>(choices));
        list.setAdapter(adapter);
        watch(filter, value -> adapter.getFilter().filter(value.trim()));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(panel)
                .setNegativeButton("Cancel", null).create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            String value = adapter.getItem(position);
            hideKeyboard(filter);
            dialog.dismiss();
            callback.accept(value);
        });
        dialog.show();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }

    private void makeRoot() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                var keyboard = insets.getInsets(WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard.bottom));
                return WindowInsets.CONSUMED;
            });
            getWindow().setDecorFitsSystemWindows(false);
        }
        setContentView(root);
        root.requestApplyInsets();
    }

    private AutoCompleteTextView search(String hint, String value, List<String> suggestions, Consumer<String> changed) {
        AutoCompleteTextView field = new AutoCompleteTextView(this);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setText(value);
        field.setEnabled(!sending);
        field.setThreshold(1);
        field.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, suggestions));
        watch(field, changed);
        field.setOnItemClickListener((parent, view, position, id) -> hideKeyboard(field));
        return field;
    }

    private void watch(EditText field, Consumer<String> changed) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                changed.accept(value.toString());
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private void hideKeyboard(View view) {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        card.setBackground(rounded(SURFACE));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        content.addView(card, params);
        return card;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(row);
        return row;
    }

    private void rowButton(LinearLayout row, String label, boolean enabled, Runnable action) {
        row.addView(button(label, false, enabled, action), new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void addButton(LinearLayout parent, String label, boolean primary, boolean enabled, Runnable action) {
        parent.addView(button(label, primary, enabled, action), new LinearLayout.LayoutParams(-1, -2));
    }

    private Button button(String label, boolean primary, boolean enabled, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(primary && enabled ? BACKGROUND : enabled ? INK : MUTED);
        button.setBackgroundTintList(ColorStateList.valueOf(primary && enabled ? GREEN : Color.rgb(48, 65, 50)));
        button.setEnabled(enabled);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void addCheck(LinearLayout parent, String label, boolean checked, boolean enabled,
                          Consumer<Boolean> changed) {
        CheckBox view = new CheckBox(this);
        view.setText(label);
        view.setTextColor(INK);
        view.setMinHeight(dp(44));
        view.setChecked(checked);
        view.setEnabled(enabled);
        view.setOnCheckedChangeListener((button, value) -> changed.accept(value));
        parent.addView(view);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(3), 0, dp(3));
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(18));
        return drawable;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
