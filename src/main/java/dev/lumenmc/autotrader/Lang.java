package dev.lumenmc.autotrader;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Server-side texts: vanilla clients have no lang file for this mod, so the server picks English or Spanish from the language the
 * player's client reports (any es_* is Spanish; console is English) and sends plain text.
 */
public final class Lang {
    private static final Map<String, Map<String, String>> FILES = new HashMap<>();

    private Lang() {}

    public static String tr(String clientLanguage, String key, Object... args) {
        String file = clientLanguage != null && clientLanguage.toLowerCase(Locale.ROOT).startsWith("es") ? "es_ar" : "en_us";
        String text = load(file).getOrDefault(key, load("en_us").getOrDefault(key, key));
        return String.format(Locale.ROOT, text, args);
    }

    public static MutableComponent msg(ServerPlayer player, String key, Object... args) {
        return Component.literal(tr(player == null ? null : player.clientInformation().language(), key, args));
    }

    public static MutableComponent msg(CommandSourceStack source, String key, Object... args) {
        return msg(source.getPlayer(), key, args);
    }

    private static synchronized Map<String, String> load(String file) {
        return FILES.computeIfAbsent(file, f -> {
            Map<String, String> out = new HashMap<>();
            try (InputStream in = Lang.class.getResourceAsStream("/assets/lumenautotrader/lang/" + f + ".json")) {
                if (in != null) {
                    JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                    o.entrySet().forEach(e -> out.put(e.getKey(), e.getValue().getAsString()));
                }
            } catch (Exception e) {
                System.err.println("[lumenautotrader] could not read lang file " + f + ": " + e);
            }
            return out;
        });
    }
}
