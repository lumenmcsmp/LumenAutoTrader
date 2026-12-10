package dev.lumenmc.autotrader;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class LangTest {
    private static com.google.gson.JsonObject load(String file) throws Exception {
        try (var in = LangTest.class.getResourceAsStream("/assets/lumenautotrader/lang/" + file + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static List<String> args(String s) {
        return Pattern.compile("%\\d\\$s").matcher(s).results().map(r -> r.group()).sorted().toList();
    }

    @Test
    void spanishHasTheSameKeysAndPlaceholders() throws Exception {
        var en = load("en_us");
        var es = load("es_ar");
        assertEquals(en.keySet(), es.keySet());
        for (String k : en.keySet()) assertEquals(args(en.get(k).getAsString()), args(es.get(k).getAsString()), k);
    }

    @Test
    void everyStatusHasAText() throws Exception {
        var en = load("en_us");
        for (var s : Trader.Status.values()) assertTrue(en.has("lumenautotrader.status." + s.name().toLowerCase()), s.name());
    }
}
