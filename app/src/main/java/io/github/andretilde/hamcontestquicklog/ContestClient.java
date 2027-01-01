package io.github.andretilde.hamcontestquicklog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

final class ContestClient {
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();

    record Station(long id, String name, String grid, String park, String callsign) {
        @Override public String toString() {
            return name + (grid.isEmpty() ? "" : " · " + grid) + (park.isEmpty() ? "" : " · " + park);
        }
    }

    record Contest(long id, long stationId, String name, String start, Exchange exchange) {
        @Override public String toString() { return start.isEmpty() ? name : name + " · " + start; }
    }

    record Submission(long contestId, UUID id, String body) {}
    private record Response(int code, JSONObject payload) {}

    static final class Rejected extends IOException {
        final int status;

        Rejected(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private final String base;
    private final String api;
    private final String token;

    private final Call.Factory http;

    ContestClient(String url, String token) {
        this(url, token, HTTP);
    }

    ContestClient(String url, String token, Call.Factory http) {
        this.http = http;
        this.base = serverUrl(url);
        this.api = base + (base.endsWith("/index.php") ? "/api/v2" : "/index.php/api/v2");
        this.token = token.trim();
        if (!this.token.matches("[A-Za-z0-9._~+/-]+=*")) {
            throw new IllegalArgumentException("Enter a Wavelog API v2 bearer token.");
        }
    }

    String base() { return base; }

    static String serverUrl(String input) {
        try {
            URI uri = URI.create(input.trim());
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && uri.getPort() != 0 && uri.getPort() <= 65535) {
                String path = uri.getRawPath();
                if (path.matches("(?:/[A-Za-z0-9._~-]+)*/?") && uri.normalize().getRawPath().equals(path)) {
                    String port = uri.getPort() < 0 || uri.getPort() == 443 ? "" : ":" + uri.getPort();
                    return "https://" + uri.getHost().toLowerCase(Locale.ROOT) + port
                            + path.replaceFirst("/$", "");
                }
            }
        } catch (IllegalArgumentException ignored) {
            // Report one consistent error for malformed and unsupported URLs.
        }
        throw new IllegalArgumentException("Enter a Wavelog HTTPS URL without credentials, a query, or a fragment.");
    }

    List<Station> stations() throws IOException, JSONException {
        JSONArray entries = data(request("GET", url("/station"), null), 200).getJSONArray("data");
        List<Station> result = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            long id = entry.getLong("id");
            if (id <= 0) throw new IOException("Wavelog returned an invalid station.");
            String callsign = string(entry, "callsign").toUpperCase(Locale.ROOT);
            String name = string(entry, "name");
            if (name.isEmpty() || name.equalsIgnoreCase(callsign)) name = callsign;
            result.add(new Station(id, name.isEmpty() ? "Station " + id : name,
                    string(entry, "gridsquare"), string(entry, "pota"), callsign));
        }
        return result;
    }

    private static String string(JSONObject object, String key) {
        return object.isNull(key) ? "" : object.optString(key).trim();
    }

    List<Contest> contests() throws IOException, JSONException {
        JSONArray entries = data(request("GET", url("/contest"), null), 200).getJSONArray("data");
        List<Contest> result = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            long id = entry.getLong("id");
            long station = entry.getLong("station_id");
            if (id <= 0 || station <= 0) throw new IOException("Wavelog returned an invalid contest session.");
            String start = entry.optString("time_start", "");
            if (start.length() >= 10) start = start.substring(0, 10);
            result.add(new Contest(id, station, entry.getString("contest_name"), start,
                    Exchange.from(entry.optJSONObject("settings"))));
        }
        return result;
    }

    long create(Submission qso) throws IOException, JSONException {
        JSONObject created = data(request("POST", url("/qso"), qso.body()), 201).getJSONObject("data");
        long id = created.getLong("id");
        if (id <= 0) throw new IOException("Wavelog did not return the saved QSO ID.");
        return id;
    }

    long find(Submission qso) throws IOException, JSONException {
        JSONObject originallySent = new JSONObject(qso.body());
        String date = originallySent.getString("qso_date");
        HttpUrl.Builder query = url("/qso").newBuilder()
                .addQueryParameter("station_id", Long.toString(originallySent.getLong("station_profile_id")))
                .addQueryParameter("callsign", originallySent.getString("call"))
                .addQueryParameter("qso_since", date).addQueryParameter("qso_until", date)
                .addQueryParameter("per_page", "100");
        int pages = 1;
        for (int page = 1; page <= pages; page++) {
            JSONObject response = data(request("GET", query.setQueryParameter("page", Integer.toString(page)).build(), null), 200);
            JSONArray records = response.getJSONArray("data");
            for (int i = 0; i < records.length(); i++) {
                JSONObject record = records.getJSONObject(i);
                if (marker(qso.id()).equals(record.optString("comment"))) return record.getLong("id");
            }
            pages = response.getJSONObject("meta").getInt("total_pages");
        }
        return 0;
    }

    void link(Submission qso, long id) throws IOException, JSONException {
        if (qso.contestId() <= 0 || id <= 0) throw new IOException("Invalid contest session or QSO ID.");
        JSONObject patch = new JSONObject().put("link_qso_ids", new JSONArray().put(id));
        JSONObject session = data(request("PATCH", url("/contest/" + qso.contestId()), patch.toString()), 200)
                .getJSONObject("data");
        if (session.getJSONArray("skipped").length() > 0) {
            throw new IOException("This QSO already belongs to a different contest session.");
        }
        if (session.getLong("id") != qso.contestId()
                || (session.getInt("linked") != 1 && !alreadyLinked(qso.contestId(), id))) {
            throw new IOException("Wavelog did not confirm the contest link.");
        }
    }

    private boolean alreadyLinked(long contestId, long qsoId) throws IOException, JSONException {
        JSONObject session = data(request("GET", url("/contest/" + contestId), null), 200).getJSONObject("data");
        JSONArray ids = session.getJSONArray("qso_ids");
        for (int i = 0; i < ids.length(); i++) {
            if (ids.getLong(i) == qsoId) return true;
        }
        return false;
    }

    static String marker(UUID id) { return "Ham Contest Quicklog " + id; }

    private HttpUrl url(String path) { return HttpUrl.get(api + path); }

    private static JSONObject data(Response response, int status) throws IOException {
        if (response.code() == status) return response.payload();
        int code = response.code();
        JSONObject details = response.payload().optJSONObject("error");
        String message = details == null ? "" : details.optString("message").trim();
        if (message.length() > 240) message = message.substring(0, 240);
        if (code == 401 || code == 403) message = "Wavelog access denied. Check the token and its scopes.";
        if (code >= 300 && code < 400) message = "Wavelog redirected the request. Enter the final HTTPS URL.";
        if (message.isEmpty()) message = "Wavelog returned HTTP " + code + ".";
        throw new Rejected(code, message);
    }

    private Response request(String method, HttpUrl url, String body) throws IOException {
        Request request = new Request.Builder().url(url).header("Accept", "application/json")
                .header("Authorization", "Bearer " + token)
                .method(method, body == null ? null : RequestBody.create(body, JSON)).build();
        try (okhttp3.Response response = http.newCall(request).execute()) {
            int code = response.code();
            var responseBody = response.body();
            if (responseBody == null) return new Response(code, new JSONObject());
            try (var stream = responseBody.byteStream(); var output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (output.size() + count > MAX_RESPONSE_BYTES) throw new IOException("Wavelog response is too large.");
                    output.write(buffer, 0, count);
                }
                try {
                    return new Response(code, new JSONObject(output.toString("UTF-8")));
                } catch (JSONException failure) {
                    if (!response.isSuccessful()) return new Response(code, new JSONObject());
                    throw new IOException("Wavelog did not return valid JSON.", failure);
                }
            }
        }
    }
}
