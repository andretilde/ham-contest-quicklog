package io.github.andretilde.hamcontestquicklog;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.Writer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

/** Shared QSO fields use ADIF units and dates. Only the Wavelog boundary uses Hz and ISO dates. */
final class Adif {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmmss", Locale.ROOT);
    static final String HEADER = "Ham Contest Quicklog\r\n<ADIF_VER:5>3.1.8 <PROGRAMID:20>Ham Contest Quicklog <EOH>\r\n";

    static JSONObject contact(String call, String frequency, String mode, LocalDateTime utc) throws JSONException {
        JSONObject fields = new JSONObject();
        fields.put("call", callsign(call));
        try {
            BigDecimal mhz = new BigDecimal(frequency.trim().replace(',', '.'));
            fields.put("band", AdifBand.forFrequency(mhz.movePointRight(6).longValueExact()));
            fields.put("freq", mhz.stripTrailingZeros().toPlainString());
        } catch (ArithmeticException | IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Enter an amateur-band frequency in MHz, for example 145.500.");
        }
        fields.put("qso_date", utc.format(DateTimeFormatter.BASIC_ISO_DATE));
        fields.put("time_on", utc.format(TIME));
        fields.put("mode", mode.equals("FT4") ? "MFSK" : mode);
        if (mode.equals("FT4")) fields.put("submode", mode);
        return fields;
    }

    static String callsign(String input) {
        String call = input.trim().toUpperCase(Locale.ROOT);
        if (!call.matches("[A-Z0-9/]{3,20}")) {
            throw new IllegalArgumentException("Enter a callsign using letters, digits or /.");
        }
        return call;
    }

    static ContestClient.Submission submission(JSONObject fields, UUID id, long station, long contest)
            throws JSONException {
        JSONObject body = new JSONObject(fields.toString());
        body.remove("station_callsign"); // Wavelog supplies it from station_profile_id.
        body.put("station_profile_id", station);
        body.put("freq", new BigDecimal(fields.getString("freq")).movePointRight(6).longValueExact());
        body.put("qso_date", LocalDate.parse(fields.getString("qso_date"), DateTimeFormatter.BASIC_ISO_DATE).toString());
        if (body.has("submode")) body.put("mode", body.remove("submode"));
        body.put("comment", ContestClient.marker(id));
        return new ContestClient.Submission(contest, id, body.toString());
    }

    static void validateLocal(JSONObject fields) throws JSONException {
        for (Iterator<String> keys = fields.keys(); keys.hasNext();) {
            String key = keys.next();
            if (!fields.getString(key).matches("[ -~]*")) {
                throw new IllegalArgumentException("Use printable ASCII characters for " + key + " in an ADI file.");
            }
        }
    }

    static void writeRecord(Writer out, JSONObject fields) throws IOException, JSONException {
        for (Iterator<String> keys = fields.keys(); keys.hasNext();) {
            String key = keys.next();
            String value = fields.getString(key);
            if (value.isEmpty()) continue;
            if (key.equals("gridsquare") && value.length() > 8) {
                tag(out, "GRIDSQUARE", value.substring(0, 8));
                tag(out, "GRIDSQUARE_EXT", value.substring(8));
            } else {
                tag(out, key.toUpperCase(Locale.ROOT), value);
            }
            // POTA uses SIG_INFO for park-to-park credit alongside the newer ADIF references.
            if (key.equals("pota_ref") || key.equals("my_pota_ref")) {
                String prefix = key.startsWith("my_") ? "MY_" : "";
                tag(out, prefix + "SIG", "POTA");
                tag(out, prefix + "SIG_INFO", value);
            }
        }
        out.write("<EOR>\r\n");
    }

    private static void tag(Writer out, String key, String value) throws IOException {
        if (!value.matches("[ -~]+")) throw new IOException("ADI requires printable ASCII in " + key + ".");
        out.write("<" + key + ":" + value.length() + ">" + value + " ");
    }
}
