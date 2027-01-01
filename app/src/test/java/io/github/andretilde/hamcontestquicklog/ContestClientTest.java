package io.github.andretilde.hamcontestquicklog;

import org.json.JSONObject;
import org.junit.Test;

import java.util.UUID;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

import static org.junit.Assert.*;

public class ContestClientTest {
    private static ContestClient fixture(String method, String path, int status, String data) {
        OkHttpClient http = new OkHttpClient.Builder().addInterceptor(chain -> {
            var request = chain.request();
            assertEquals("Bearer fixture", request.header("Authorization"));
            assertEquals(method, request.method());
            assertEquals("/log/index.php/api/v2/" + path, request.url().encodedPath());
            if (request.body() != null) {
                Buffer body = new Buffer();
                request.body().writeTo(body);
                if (method.equals("PATCH")) assertEquals("{\"link_qso_ids\":[123]}", body.readUtf8());
                else assertEquals("{\"pota_ref\":\"US-0001\"}", body.readUtf8());
            }
            return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(status).message("fixture")
                    .body(ResponseBody.create("{\"data\":" + data + "}", MediaType.get("application/json")))
                    .build();
        }).build();
        return new ContestClient("https://example.invalid/log/", "fixture", http);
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
