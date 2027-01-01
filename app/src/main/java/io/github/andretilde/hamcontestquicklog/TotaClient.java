package io.github.andretilde.hamcontestquicklog;

import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class TotaClient {
    final String host;
    final String base;

    TotaClient(String event) {
        if (!validEvent(event)) throw new IllegalArgumentException("Invalid TOTA event.");
        host = event + ".totawatch.de";
        base = "https://" + host;
    }

    static boolean validEvent(String event) {
        return event != null && event.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");
    }

    record Channel(String frequency, String label) {}
    record Directory(List<String> stations, List<String> training, List<String> modes,
                     List<Channel> channels, boolean channelOnly, String frequency, String mode) {}
    record Contact(String toilet, boolean trainee, String trainingCall, String station,
                   String operator, String otherToilet, String sent, String received,
                   String frequency, String mode) {}
    private record Response(int code, String location, String body) {}

    static final class SignInRequired extends IOException {
        SignInRequired() { super("Sign in to TOTA Watch to load callsigns and log QSOs."); }
    }

    static final class Unconfirmed extends IOException {
        Unconfirmed() { super("Save unconfirmed. Check your TOTA Watch profile before sending again."); }
    }

    List<String> toilets() throws IOException, JSONException {
        JSONArray refs = new JSONArray(requirePage(request("/api/reference", null, false)));
        List<String> names = new ArrayList<>();
        for (int i = 0; i < refs.length(); i++) {
            String title = refs.getJSONObject(i).getString("title");
            if (title.matches("[A-Za-z0-9-]+")) names.add(title);
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        if (names.isEmpty()) throw new IOException("TOTA Watch returned no toilets.");
        return names;
    }

    Directory directory(String toilet, boolean trainee) throws IOException {
        String path = logPath(toilet);
        Document log = logForm(requirePage(request(path, null, true)));
        Document mode = Jsoup.parse(requirePage(request(path + "/loggingMode", null, true)));
        // A previous website session can still be in training mode.
        if (!trainee && mode.selectFirst("input[name=loggingMode][value=training][checked]") != null) {
            setLoggingMode(path, false, "");
            log = logForm(requirePage(request(path, null, true)));
        }
        return directory(log, callsigns(mode, "#trainingcallsigns option"));
    }

    String save(Contact contact) throws IOException {
        String path = logPath(contact.toilet());
        setLoggingMode(path, contact.trainee(), contact.trainingCall());

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("reference", contact.toilet());
        fields.put("callsign", contact.station());
        fields.put("contactedOperator", contact.operator());
        fields.put("huntedReference", contact.otherToilet());
        fields.put("rst_sent", contact.sent());
        fields.put("rst_rcvd", contact.received());
        fields.put("dateTimeSource", "auto");
        fields.put("freq", contact.frequency());
        fields.put("mode", contact.mode());

        Response result;
        try {
            result = request(path, fields, true);
        } catch (IOException failure) {
            throw new Unconfirmed();
        }
        if (result.code() >= 500 || (result.code() >= 300 && result.code() < 400
                && result.location() == null)) throw new Unconfirmed();
        Document resultPage = Jsoup.parse(requirePage(result));
        Element success = resultPage.selectFirst("#qso-form .alert-success");
        if (success != null && !success.text().isEmpty()) return success.text();
        Element error = resultPage.selectFirst("#qso-form .alert-danger");
        if (error != null && !error.text().isEmpty()) throw new IOException(error.text());
        throw new Unconfirmed();
    }

    private void setLoggingMode(String path, boolean trainee, String trainingCall) throws IOException {
        Map<String, Object> modeFields = new LinkedHashMap<>();
        modeFields.put("loggingMode", trainee ? "training" : "normal");
        modeFields.put("trainingCallsign", trainee ? trainingCall : JSONObject.NULL);
        Response mode = request(path + "/loggingMode", new JSONObject(modeFields).toString(),
                "application/json; charset=UTF-8", true);
        if (mode.code() != 303 && mode.code() != 302) {
            Document failure = Jsoup.parse(requirePage(mode));
            Element error = failure.selectFirst("form > p");
            throw new IOException(error == null ? "TOTA Watch could not change logging mode." : error.text());
        }
        if (!path.equals(mode.location()) && !(base + path).equals(mode.location())) {
            throw new IOException("TOTA Watch did not confirm logging mode.");
        }
    }

    private static Directory directory(Document log, List<String> training) throws IOException {
        Element frequency = log.selectFirst("#qso-form #freq");
        Element mode = log.selectFirst("#qso-form #mode");
        if (frequency == null || mode == null) throw new IOException("The radio fields could not be loaded.");
        boolean channelOnly = frequency.tagName().equals("select");
        List<Channel> channels = new ArrayList<>();
        if (channelOnly) {
            for (Element option : frequency.select("option[value]")) {
                channels.add(new Channel(option.val(), option.text()));
            }
        }
        return new Directory(callsigns(log, "#knowncallsigns option"), training,
                values(log, "#mode option"), channels, channelOnly, frequency.val(), mode.val());
    }

    private static Document logForm(String html) throws IOException {
        Document doc = Jsoup.parse(html);
        if (doc.selectFirst("#qso-form") == null) throw new IOException("The logging form could not be loaded.");
        return doc;
    }

    private static List<String> values(Document doc, String selector) {
        return doc.select(selector).eachAttr("value");
    }

    private static List<String> callsigns(Document doc, String selector) {
        List<String> calls = new ArrayList<>(values(doc, selector));
        calls.replaceAll(TotaClient::normalize);
        return calls;
    }

    static String normalize(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String logPath(String toilet) {
        if (!toilet.matches("[A-Za-z0-9-]+")) throw new IllegalArgumentException("Invalid toilet reference");
        return "/t/" + toilet + "/log";
    }

    private String requirePage(Response response) throws IOException {
        if (response.code() == 401 || (response.location() != null
                && (response.location().equals("/login") || response.location().startsWith("/login?")))) {
            throw new SignInRequired();
        }
        if (response.location() != null && response.location().matches("(/rules/?|" + java.util.regex.Pattern.quote(base) + "/rules/?)")) {
            throw new IOException("TOTA Watch logging is closed.");
        }
        if (response.code() != 200) {
            throw new IOException("TOTA Watch returned HTTP " + response.code() + ".");
        }
        return response.body();
    }

    private Response request(String path, Map<String, String> fields, boolean authenticated) throws IOException {
        if (fields == null) return request(path, null, null, authenticated);
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<String, String> field : fields.entrySet()) {
            pairs.add(encode(field.getKey()) + "=" + encode(field.getValue()));
        }
        return request(path, String.join("&", pairs),
                "application/x-www-form-urlencoded; charset=UTF-8", authenticated);
    }

    private Response request(String path, String postBody, String contentType, boolean authenticated)
            throws IOException {
        String uri = base + path;
        HttpURLConnection connection = (HttpURLConnection) new URL(uri).openConnection();
        connection.setConnectTimeout(12_000);
        connection.setReadTimeout(15_000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (authenticated) {
                String cookies = CookieManager.getInstance().getCookie(uri);
                if (cookies != null) connection.setRequestProperty("Cookie", cookies);
            }
            if (postBody != null) {
                byte[] body = postBody.getBytes(StandardCharsets.UTF_8);
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", contentType);
                // Streaming disables transparent retries for POST, which could create a duplicate.
                connection.setFixedLengthStreamingMode(body.length);
                try (var output = connection.getOutputStream()) {
                    output.write(body);
                }
            }
            int code = connection.getResponseCode();
            if (authenticated) {
                for (var header : connection.getHeaderFields().entrySet()) {
                    if ("Set-Cookie".equalsIgnoreCase(header.getKey())) {
                        for (String cookie : header.getValue()) CookieManager.getInstance().setCookie(uri, cookie);
                    }
                }
                CookieManager.getInstance().flush();
            }
            InputStream stream = code == 200 ? connection.getInputStream() : connection.getErrorStream();
            String body = "";
            if (stream != null) {
                try (stream; var bytes = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
                    body = bytes.toString("UTF-8");
                }
            }
            return new Response(code, connection.getHeaderField("Location"), body);
        } finally {
            connection.disconnect();
        }
    }

    private static String encode(String text) throws IOException {
        return URLEncoder.encode(text, "UTF-8");
    }
}
