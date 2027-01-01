package io.github.andretilde.hamcontestquicklog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;

import java.util.Locale;

public final class MainActivity extends Activity {
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("setup", MODE_PRIVATE);
        setContentView(R.layout.setup);
        findViewById(R.id.local).setOnClickListener(v -> open("local"));
        findViewById(R.id.contest).setOnClickListener(v -> open("contest"));
        findViewById(R.id.pota).setOnClickListener(v -> open("pota"));
        findViewById(R.id.tota).setOnClickListener(v -> chooseEvent());
        // Restoring the screen underneath a logger must not launch a second copy.
        if (state == null) open(prefs.getString("activity", ""));
    }

    private void open(String activity) {
        Intent intent;
        switch (activity) {
            case "contest", "pota", "local" -> intent = new Intent(this, ContestActivity.class)
                    .putExtra("pota", activity.equals("pota")).putExtra("local", activity.equals("local"));
            case "tota" -> {
                String event = prefs.getString("event", "");
                if (!TotaClient.validEvent(event)) return;
                intent = new Intent(this, TotaActivity.class).putExtra("event", event);
            }
            default -> { return; }
        }
        prefs.edit().putString("activity", activity).apply();
        startActivity(intent);
    }

    private void chooseEvent() {
        EditText event = new EditText(this);
        event.setSingleLine(true);
        event.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        event.setHint("event.totawatch.de");
        event.setText(prefs.getString("event", ""));
        event.selectAll();
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("TOTA Watch event")
                .setMessage("40C3 has ended. Enter the event code or the event’s totawatch.de address.")
                .setView(event).setNegativeButton("Cancel", null).setPositiveButton("Open", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String code = event.getText().toString().trim().toLowerCase(Locale.ROOT)
                    .replaceFirst("^https://", "").replaceFirst("/$", "").replaceFirst("\\.totawatch\\.de$", "");
            if (!TotaClient.validEvent(code)) {
                event.setError("Use an event code or event.totawatch.de");
                return;
            }
            prefs.edit().putString("event", code).apply();
            dialog.dismiss();
            open("tota");
        });
    }
}
