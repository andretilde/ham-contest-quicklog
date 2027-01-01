package io.github.andretilde.hamcontestquicklog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.function.Function;

/** Wavelog v2 session fields. A station profile supplies the operator's own location. */
record Exchange(boolean serial, boolean text, boolean grid, String copyTo) {
    static Exchange from(JSONObject settings) {
        JSONArray fields = settings == null ? null : settings.optJSONArray("exchangefields");
        if (fields == null || fields.length() == 0) return new Exchange(false, true, false, "");
        boolean serial = false, text = false, grid = false;
        for (int i = 0; i < fields.length(); i++) {
            switch (fields.optString(i)) {
                case "serial" -> serial = true;
                case "exchange" -> text = true;
                case "gridsquare" -> grid = true;
            }
        }
        return new Exchange(serial, text, grid, settings.optString("copyexchangeto"));
    }

    void addTo(JSONObject qso, Function<String, String> value) throws JSONException {
        if (serial) {
            for (String key : new String[]{"stx", "srx"}) {
                String number = value.apply(key);
                if (!number.matches("[0-9]+")) throw new IllegalArgumentException("Enter both serial numbers.");
                qso.put(key, number);
            }
        }
        String locator = value.apply("gridsquare");
        if (text) {
            String sent = value.apply("stx_string");
            String received = value.apply("srx_string");
            if (!sent.isEmpty()) qso.put("stx_string", sent);
            if (!received.isEmpty()) {
                qso.put("srx_string", received);
                if (copyTo.equals("locator") && !grid) locator = received;
                if (copyTo.equals("qth")) qso.put("qth", received);
                if (copyTo.equals("state")) qso.put("state", received);
                if (copyTo.equals("dok")) qso.put("darc_dok", received);
            }
        }
        if (grid || !locator.isEmpty()) qso.put("gridsquare", gridSquare(locator));
    }

    static String gridSquare(String input) {
        String locator = input.toUpperCase(Locale.ROOT);
        if (!locator.matches("[A-R]{2}[0-9]{2}(?:[A-X]{2}(?:[0-9]{2}(?:[A-X]{2})?)?)?")) {
            throw new IllegalArgumentException("Enter their Maidenhead grid, for example JO62 or JO62QM.");
        }
        return locator;
    }

    static String parkReference(String input) {
        String park = input.trim().toUpperCase(Locale.ROOT);
        if (!park.isEmpty() && !park.matches("[A-Z0-9]+-[0-9]+")) {
            throw new IllegalArgumentException("Enter one park reference, for example US-0001.");
        }
        return park;
    }

    static void addParks(JSONObject qso, String mine, String theirs) throws JSONException {
        String park = parkReference(theirs);
        if (mine.isEmpty() && park.isEmpty()) {
            throw new IllegalArgumentException("Enter their park when hunting, or set your own park to activate.");
        }
        if (!park.isEmpty()) qso.put("pota_ref", park);
        if (!mine.isEmpty()) qso.put("my_pota_ref", mine);
    }
}
