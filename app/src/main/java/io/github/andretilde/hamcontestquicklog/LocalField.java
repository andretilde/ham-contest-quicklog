package io.github.andretilde.hamcontestquicklog;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Set;
import java.util.function.Function;

/** Choices for the personal ADIF log. Contest sessions have their own exchange rules. */
enum LocalField {
    GRID("Their grid square", "gridsquare"),
    NAME("Their name", "name"),
    NOTES("Notes", "notes"),
    EXCHANGE("Contest exchange (sent and received)", "stx_string", "srx_string");

    final String label;
    final String[] keys;

    LocalField(String label, String... keys) {
        this.label = label;
        this.keys = keys;
    }

    static void addTo(JSONObject qso, Set<String> enabled, Function<String, String> input) throws JSONException {
        for (LocalField field : values()) {
            if (!enabled.contains(field.name())) continue;
            for (String key : field.keys) {
                String value = input.apply(key).trim();
                if (value.isEmpty()) continue;
                qso.put(key, field == GRID ? Exchange.gridSquare(value) : value);
            }
        }
    }
}
