package io.github.andretilde.hamcontestquicklog;

import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.Assert.*;

public class ContestClientTest {
    private static ContestClient fixture(String expectedMethod, String path, int status, String data) {
        return new ContestClient("https://example.invalid/log/", "fixture", endpoint -> {
            assertEquals("https://example.invalid/log/index.php/api/v2/" + path, endpoint.toString());
            return new HttpURLConnection(endpoint) {
                private final ByteArrayOutputStream body = new ByteArrayOutputStream();

                @Override public void connect() {}
                @Override public void disconnect() {}
                @Override public boolean usingProxy() { return false; }
                // Android's HTTP implementation supports PATCH, the desktop JDK's does not.
                @Override public void setRequestMethod(String value) { this.method = value; }
                @Override public OutputStream getOutputStream() { return body; }
                @Override public int getResponseCode() {
                    assertEquals("Bearer fixture", getRequestProperty("Authorization"));
                    assertFalse(getInstanceFollowRedirects());
                    assertFalse(getUseCaches());
                    assertEquals(expectedMethod, getRequestMethod());
                    if (getDoOutput()) {
                        assertEquals(fixedContentLength, body.size());
                        String sent = new String(body.toByteArray(), StandardCharsets.UTF_8);
                        if ("PATCH".equals(getRequestMethod())) assertEquals("{\"link_qso_ids\":[123]}", sent);
                        else assertEquals("{\"pota_ref\":\"US-0001\"}", sent);
                    }
                    return status;
                }
                @Override public InputStream getInputStream() {
                    return new ByteArrayInputStream(("{\"data\":" + data + "}").getBytes(StandardCharsets.UTF_8));
                }
            };
        });
    }

    @Test public void recoveryEncodesPortableCall() throws Exception {
        UUID id = UUID.randomUUID();
        var submission = new ContestClient.Submission(0, id, """
                {"station_profile_id":1,"call":"DL1ABC/P","qso_date":"2027-01-01"}
                """);
        String path = "qso?station_id=1&callsign=DL1ABC%2FP&qso_since=2027-01-01&qso_until=2027-01-01&per_page=100&page=1";
        assertEquals(123, fixture("GET", path, 200,
                "[{\"id\":123,\"comment\":\"" + ContestClient.marker(id) + "\"}]").find(submission));
    }

    @Test public void refusesRedirectWithoutSendingTokenElsewhere() {
        var client = fixture("GET", "station", 302, "");
        assertEquals(302, assertThrows(ContestClient.Rejected.class, client::stations).status);
    }

    @Test public void stationListDistinguishesHunterAndActivator() throws Exception {
        var stations = fixture("GET", "station", 200, """
                [{"id":10,"callsign":"dl1abc/p","pota":null,"gridsquare":"JO62"},
                 {"id":22,"name":"Portable","pota":"DE-1234"}]
                """).stations();
        assertEquals("DL1ABC/P", stations.get(0).callsign());
        assertEquals("DL1ABC/P", stations.get(0).name());
        assertEquals("Portable", stations.get(1).name());
        assertEquals("", stations.get(0).park());
        assertEquals("JO62", stations.get(0).grid());
        assertEquals("DE-1234", stations.get(1).park());
    }

    @Test public void sessionSelectsTheStationAndFields() throws Exception {
        var contest = fixture("GET", "contest", 200, """
                [{"id":17,"station_id":10,"contest_name":"VHF",
                  "settings":{"exchangefields":["serial","gridsquare"]}}]
                """).contests().get(0);
        assertEquals(10, contest.stationId());
        assertTrue(contest.exchange().serial());
        assertTrue(contest.exchange().grid());
        assertFalse(contest.exchange().text());
    }

    @Test public void createStandaloneParkContact() throws Exception {
        JSONObject body = new JSONObject();
        Exchange.addParks(body, "", "us-0001");
        var qso = new ContestClient.Submission(0, UUID.randomUUID(), body.toString());
        assertEquals(123, fixture("POST", "qso", 201, "{\"id\":123}").create(qso));
    }

    @Test public void linkContestContact() throws Exception {
        var qso = new ContestClient.Submission(17, UUID.randomUUID(), "{}");
        fixture("PATCH", "contest/17", 200, "{\"id\":17,\"linked\":1,\"skipped\":[]}").link(qso, 123);
    }
}
