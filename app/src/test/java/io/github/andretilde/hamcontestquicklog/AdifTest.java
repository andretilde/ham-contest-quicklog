package io.github.andretilde.hamcontestquicklog;

import org.json.JSONObject;
import org.junit.Test;

import java.io.StringWriter;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

public class AdifTest {
    private static final LocalDateTime UTC = LocalDateTime.of(2027, 1, 1, 0, 3, 5);

    @Test public void activationAndParkToParkIncludeBothAdifAndPotaFields() throws Exception {
        JSONObject fields = Adif.contact("dk2xyz", "144,300", "SSB", UTC);
        fields.put("station_callsign", Adif.callsign("dl1abc/p"));
        Exchange.addParks(fields, Exchange.parkReference(" de-1234 "), "fr-12345");
        StringWriter writer = new StringWriter();
        writer.write(Adif.HEADER);
        Adif.writeRecord(writer, fields);
        String adi = writer.toString();
        assertTrue(adi.contains("<MY_POTA_REF:7>DE-1234"));
        assertTrue(adi.contains("<MY_SIG:4>POTA <MY_SIG_INFO:7>DE-1234"));
        assertTrue(adi.contains("<POTA_REF:8>FR-12345"));
        assertTrue(adi.contains("<SIG:4>POTA <SIG_INFO:8>FR-12345"));
        assertTrue(adi.contains("<STATION_CALLSIGN:8>DL1ABC/P"));
        assertTrue(adi.contains("<CALL:6>DK2XYZ"));
        assertTrue(adi.contains("<QSO_DATE:8>20270101"));
        assertTrue(adi.contains("<TIME_ON:6>000305"));
        assertTrue(adi.contains("<FREQ:5>144.3"));
        assertTrue(adi.endsWith("<EOR>\r\n"));
        Matcher tags = Pattern.compile("<[A-Z_]+:(\\d+)>([^<]+?) (?=<|$)").matcher(adi);
        int count = 0;
        while (tags.find()) {
            assertEquals(tags.group(2).length(), Integer.parseInt(tags.group(1)));
            count++;
        }
        assertEquals(15, count);
    }

    @Test public void wavelogConversionKeepsOriginalDateAndDoesNotMutateLocalFields() throws Exception {
        JSONObject fields = Adif.contact("DK2XYZ", "14.074001", "FT4", UTC);
        fields.put("station_callsign", "DL1ABC");
        UUID id = UUID.randomUUID();
        var submission = Adif.submission(fields, id, 42, 17);
        JSONObject body = new JSONObject(submission.body());
        assertEquals(17, submission.contestId());
        assertEquals(42, body.getLong("station_profile_id"));
        assertEquals("2027-01-01", body.getString("qso_date"));
        assertEquals("000305", body.getString("time_on"));
        assertEquals(14074001L, body.getLong("freq"));
        assertEquals("FT4", body.getString("mode"));
        assertFalse(body.has("station_callsign"));
        assertEquals(ContestClient.marker(id), body.getString("comment"));
        assertEquals("MFSK", fields.getString("mode"));
        assertEquals("FT4", fields.getString("submode"));
        assertEquals("DL1ABC", fields.getString("station_callsign"));
        assertFalse(fields.has("comment"));
    }

    @Test public void hiddenAndEmptyFieldsStayOutOfLocalRecords() throws Exception {
        JSONObject fields = new JSONObject().put("rst_sent", "59").put("rst_rcvd", "57");
        LocalField.addTo(fields, Set.of(), key -> "hidden");
        LocalField.addTo(fields, Set.of("GRID", "NOTES"), key -> "  ");
        assertEquals(2, fields.length());
        assertEquals("59", fields.getString("rst_sent"));
        assertEquals("57", fields.getString("rst_rcvd"));
    }

    @Test public void selectedFieldsKeepTheirCaseAndExchangeIsSeparateFromReports() throws Exception {
        var input = Map.of("name", "Jean", "notes", "First QSO", "gridsquare", "jo62qm",
                "stx_string", "001", "srx_string", "012");
        JSONObject fields = new JSONObject().put("rst_sent", "59");
        LocalField.addTo(fields, Set.of("GRID", "NAME", "NOTES", "EXCHANGE"), input::get);
        StringWriter writer = new StringWriter();
        Adif.writeRecord(writer, fields);
        String adi = writer.toString();
        assertTrue(adi.contains("<GRIDSQUARE:6>JO62QM"));
        assertTrue(adi.contains("<NAME:4>Jean"));
        assertTrue(adi.contains("<NOTES:9>First QSO"));
        assertTrue(adi.contains("<RST_SENT:2>59"));
        assertTrue(adi.contains("<STX_STRING:3>001"));
        assertTrue(adi.contains("<SRX_STRING:3>012"));
        assertThrows(IllegalArgumentException.class, () ->
                LocalField.addTo(new JSONObject(), Set.of("GRID"), key -> "bad"));
    }

    @Test public void personalLogsNeedNoPark() throws Exception {
        JSONObject fields = Adif.contact("k1abc", "7.05", "CW", UTC);
        StringWriter out = new StringWriter();
        Adif.writeRecord(out, fields);
        assertFalse(out.toString().contains("POTA"));
        assertTrue(out.toString().contains("<BAND:3>40m"));
        assertThrows(IllegalArgumentException.class, () -> Adif.contact("K1ABC", "1.012", "FM", UTC));
    }

    @Test public void rejectNonAsciiBeforeSavingAndSplitLongLocators() throws Exception {
        JSONObject fields = new JSONObject().put("srx_string", "München");
        assertThrows(IllegalArgumentException.class, () -> Adif.validateLocal(fields));
        fields.put("srx_string", "MUENCHEN").put("gridsquare", "JO62QM12AB");
        Adif.validateLocal(fields);
        StringWriter writer = new StringWriter();
        Adif.writeRecord(writer, fields);
        assertTrue(writer.toString().contains("<GRIDSQUARE:8>JO62QM12 <GRIDSQUARE_EXT:2>AB"));
    }

    @Test public void syncRequiresMatchingParkAndCall() {
        var group = new LocalLog.Group("DL1ABC/P", "DE-1234", "20270101");
        assertTrue(group.matches(new ContestClient.Station(1, "Field", "", "de-1234", "dl1abc/p")));
        assertFalse(group.matches(new ContestClient.Station(2, "Home", "", "", "DL1ABC/P")));
        assertFalse(group.matches(new ContestClient.Station(3, "Club", "", "DE-1234", "DL2ABC")));
        assertEquals("DL1ABC-P-DE-1234-20270101.adi", group.filename());
    }
}
