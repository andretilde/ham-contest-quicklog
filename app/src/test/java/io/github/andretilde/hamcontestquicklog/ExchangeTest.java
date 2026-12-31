package io.github.andretilde.hamcontestquicklog;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.*;

public class ExchangeTest {
    private static Exchange exchange(String... fields) throws Exception {
        return Exchange.from(new JSONObject().put("exchangefields", new JSONArray(fields)));
    }

    @Test public void contestWithoutSiteOmitsLocationAndUnselectedFields() throws Exception {
        JSONObject qso = new JSONObject();
        Map<String, String> draft = Map.of("stx", "001", "srx", "012", "stx_string", "OLD");
        exchange("serial").addTo(qso, key -> draft.getOrDefault(key, ""));
        assertEquals(2, qso.length());
        assertEquals("001", qso.getString("stx"));
        assertEquals("012", qso.getString("srx"));
    }

    @Test public void gridSessionRequiresLocatorAndPreservesSeparateExchanges() throws Exception {
        Exchange settings = exchange("exchange", "gridsquare");
        Map<String, String> draft = Map.of("stx_string", "D12", "srx_string", "A34", "gridsquare", "jo62qm");
        JSONObject qso = new JSONObject();
        settings.addTo(qso, draft::get);
        assertEquals("JO62QM", qso.getString("gridsquare"));
        assertEquals("D12", qso.getString("stx_string"));
        assertEquals("A34", qso.getString("srx_string"));
        assertThrows(IllegalArgumentException.class, () -> settings.addTo(new JSONObject(), key -> ""));
        assertThrows(IllegalArgumentException.class, () -> settings.addTo(new JSONObject(), key -> "ZZ00"));
    }

    @Test public void plainTextExchangeCanBeOneSided() throws Exception {
        JSONObject qso = new JSONObject();
        Exchange.from(null).addTo(qso, key -> key.equals("srx_string") ? "SUMMIT" : "");
        assertEquals(1, qso.length());
        assertEquals("SUMMIT", qso.getString("srx_string"));
    }

    @Test public void hunterNeedsTheirPark() throws Exception {
        JSONObject qso = new JSONObject();
        Exchange.addParks(qso, "", " us-0001 ");
        assertEquals("US-0001", qso.getString("pota_ref"));
        assertFalse(qso.has("my_pota_ref"));
        assertThrows(IllegalArgumentException.class, () -> Exchange.addParks(qso, "", ""));
        assertThrows(IllegalArgumentException.class, () -> Exchange.addParks(qso, "", "US-"));
    }

    @Test public void activatorCanLogHuntersAndParkToPark() throws Exception {
        JSONObject hunter = new JSONObject();
        Exchange.addParks(hunter, "DE-1234", "");
        assertFalse(hunter.has("pota_ref"));
        assertEquals("DE-1234", hunter.getString("my_pota_ref"));
        JSONObject p2p = new JSONObject();
        Exchange.addParks(p2p, "DE-1234", "FR-12345");
        assertEquals("FR-12345", p2p.getString("pota_ref"));
        assertEquals("DE-1234", p2p.getString("my_pota_ref"));
    }

    @Test public void eventCannotChangeTheTotaWatchDomain() {
        assertEquals("https://hope-26.totawatch.de", new TotaClient("hope-26").base);
        for (String invalid : new String[]{"", ".other", "x/y", "someone@other", "x.example.com", "x:99"}) {
            assertFalse(TotaClient.validEvent(invalid));
        }
    }
}
