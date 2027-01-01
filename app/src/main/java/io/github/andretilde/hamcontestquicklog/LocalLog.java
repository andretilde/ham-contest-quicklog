package io.github.andretilde.hamcontestquicklog;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Private local log. Each save and each sync checkpoint is a single durable SQLite statement. */
final class LocalLog extends SQLiteOpenHelper {
    private static final String GROUP = "station=? AND park=? AND day=?";
    private static LocalLog instance;

    static synchronized LocalLog get(Context context) {
        if (instance == null) instance = new LocalLog(context.getApplicationContext());
        return instance;
    }

    private LocalLog(Context context) {
        super(context, "contacts.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE contacts (id TEXT PRIMARY KEY, station TEXT NOT NULL, park TEXT NOT NULL,"
                + " day TEXT NOT NULL, fields TEXT NOT NULL, target TEXT, remote_id INTEGER)");
        db.execSQL("CREATE INDEX activation ON contacts(station,park,day)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unknown log version");
    }

    record Group(String station, String park, String day) {
        String[] args() { return new String[]{station, park, day}; }
        String label() { return station + (park.isEmpty() ? "" : " · " + park) + " · " + day; }
        String filename() { return label().replace(" · ", "-").replace('/', '-') + ".adi"; }
        boolean matches(ContestClient.Station profile) {
            return station.equalsIgnoreCase(profile.callsign()) && park.equalsIgnoreCase(profile.park());
        }
    }

    static String quantity(int count) {
        return count + (count == 1 ? " QSO" : " QSOs");
    }

    record Summary(Group group, int count, int synced) {
        @Override public String toString() {
            return group.label() + "\n" + quantity(count) + " · " + synced + " synced";
        }
    }

    void save(JSONObject fields) throws JSONException {
        ContentValues row = new ContentValues();
        row.put("id", UUID.randomUUID().toString());
        row.put("station", fields.getString("station_callsign"));
        row.put("park", fields.optString("my_pota_ref"));
        row.put("day", fields.getString("qso_date"));
        row.put("fields", fields.toString());
        getWritableDatabase().insertOrThrow("contacts", null, row);
    }

    List<Summary> groups() {
        List<Summary> result = new ArrayList<>();
        try (var rows = getReadableDatabase().rawQuery("SELECT station,park,day,count(*),count(remote_id)"
                + " FROM contacts GROUP BY station,park,day ORDER BY day DESC,max(rowid) DESC", null)) {
            while (rows.moveToNext()) {
                Group group = new Group(rows.getString(0), rows.getString(1), rows.getString(2));
                result.add(new Summary(group, rows.getInt(3), rows.getInt(4)));
            }
        }
        return result;
    }

    String preview(Group group) throws JSONException {
        StringBuilder text = new StringBuilder();
        try (var rows = getReadableDatabase().rawQuery("SELECT fields FROM contacts WHERE " + GROUP
                + " ORDER BY rowid DESC", group.args())) {
            while (rows.moveToNext()) {
                JSONObject fields = new JSONObject(rows.getString(0));
                String time = fields.getString("time_on");
                text.append(time, 0, 2).append(':').append(time, 2, 4).append("  ")
                        .append(fields.getString("call")).append("  ").append(fields.getString("band"))
                        .append(" ").append(fields.optString("submode", fields.getString("mode")));
                if (fields.has("pota_ref")) text.append("  ").append(fields.getString("pota_ref"));
                text.append('\n');
            }
        }
        return text.toString();
    }

    int export(Group group, Writer writer) throws IOException, JSONException {
        int count = 0;
        try (var rows = getReadableDatabase().rawQuery("SELECT fields FROM contacts WHERE " + GROUP
                + " ORDER BY rowid", group.args())) {
            writer.write(Adif.HEADER);
            while (rows.moveToNext()) {
                Adif.writeRecord(writer, new JSONObject(rows.getString(0)));
                count++;
            }
        }
        return count;
    }

    // Only one batch can run at a time, even if Android recreates the activity during a sync.
    synchronized int sync(Group group, ContestClient client, ContestClient.Station profile)
            throws IOException, JSONException {
        if (!group.matches(profile)) throw new IOException("Station callsign or park does not match.");
        String target = client.base() + "#" + profile.id();
        SQLiteDatabase db = getWritableDatabase();
        int count = 0;
        List<String> ids = new ArrayList<>();
        try (var rows = db.rawQuery("SELECT id FROM contacts WHERE " + GROUP
                + " AND remote_id IS NULL ORDER BY rowid", group.args())) {
            while (rows.moveToNext()) ids.add(rows.getString(0));
        }
        for (String id : ids) {
            String[] args = {id};
            String prior;
            JSONObject fields;
            try (var row = db.rawQuery("SELECT fields,target FROM contacts WHERE id=?", args)) {
                if (!row.moveToFirst()) continue;
                fields = new JSONObject(row.getString(0));
                prior = row.getString(1);
            }
            var submission = Adif.submission(fields, UUID.fromString(id), profile.id(), 0);
            long remote;
            if (prior != null) {
                if (!prior.equals(target)) throw new IOException("Check the previous sync on its original server and profile.");
                remote = client.find(submission);
                if (remote == 0) throw new Unconfirmed(id, fields.getString("call"), fields.getString("time_on"));
            } else {
                db.execSQL("UPDATE contacts SET target=? WHERE id=?", new Object[]{target, id});
                try {
                    remote = client.create(submission);
                } catch (ContestClient.Rejected rejected) {
                    if (rejected.status >= 400 && rejected.status < 500 && rejected.status != 408) {
                        resetAttempt(id);
                    }
                    throw rejected;
                }
            }
            db.execSQL("UPDATE contacts SET remote_id=? WHERE id=?", new Object[]{remote, id});
            count++;
        }
        return count;
    }

    synchronized void resetAttempt(String id) {
        getWritableDatabase().execSQL("UPDATE contacts SET target=NULL WHERE id=? AND remote_id IS NULL",
                new Object[]{id});
    }

    static final class Unconfirmed extends IOException {
        final String id;
        Unconfirmed(String id, String call, String time) {
            super("No matching QSO found for " + call + " at " + time + " UTC. Check Wavelog before allowing another attempt.");
            this.id = id;
        }
    }
}
