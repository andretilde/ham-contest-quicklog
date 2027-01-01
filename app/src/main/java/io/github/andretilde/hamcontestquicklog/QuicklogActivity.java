package io.github.andretilde.hamcontestquicklog;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;
import java.util.function.Consumer;

abstract class QuicklogActivity extends Activity {
    static final int BACKGROUND = Color.rgb(19, 25, 20);
    static final int SURFACE = Color.rgb(34, 45, 35);
    static final int GREEN = Color.rgb(185, 243, 109);
    static final int INK = Color.rgb(244, 249, 239);
    static final int MUTED = Color.rgb(181, 199, 181);
    static final int ERROR = Color.rgb(255, 180, 161);

    static void uppercaseCallsign(TextView field) {
        // Keyboard capitalization alone does not cover paste, hardware keys or autocomplete.
        InputFilter caps;
        if (Build.VERSION.SDK_INT >= 27) {
            caps = new InputFilter.AllCaps(Locale.ROOT);
        } else {
            // Android 8.0 lacks the locale-aware constructor. Callsigns always use ASCII I.
            caps = (source, start, end, dest, dstart, dend) -> {
                String original = source.subSequence(start, end).toString();
                String upper = original.toUpperCase(Locale.ROOT);
                return upper.equals(original) ? null : upper;
            };
        }
        field.setFilters(new InputFilter[]{caps});
    }

    final LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(row);
        return row;
    }

    final TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(3), 0, dp(3));
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    final int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    final void chooseReport(String title, String value, boolean optional, Consumer<String> changed) {
        String report = value.isEmpty() ? "59" : value;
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

        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(title).setView(panel)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Set report", (d, which) -> changed.accept(reportValue(readability, strength)));
        if (optional) dialog.setNeutralButton("Omit", (d, which) -> changed.accept(""));
        dialog.show();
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
}
