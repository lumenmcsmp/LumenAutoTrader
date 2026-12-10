package dev.lumenmc.autotrader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Settings at config/lumenautotrader.json. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Master switch. */
    public boolean enabled = true;
    /** Each trader works once every N ticks (spread over the ticks, never all at once). 60 = every 3 seconds. */
    public int intervalTicks = 60;
    /** Most trades one trader does per work cycle. */
    public int tradesPerCycle = 4;
    /** The chests and the villager must be this close to the lectern (blocks), both when linking and while working. */
    public int range = 16;
    /** Most traders one player can own. Ops are not limited. */
    public int maxPerPlayer = 8;
    /** Most traders on the whole server. */
    public int maxTotal = 256;
    /** Vanilla drops an experience orb per trade; off keeps farms from piling orbs up. The villager still gains its own xp. */
    public boolean xpOrbs = false;
    /** Villager "yes" sound and a few particles on each work cycle that traded. */
    public boolean effects = true;
    /** Seconds a player has to finish linking before the session expires. */
    public int linkTimeoutSeconds = 60;

    public boolean clamp() {
        boolean changed = false;
        if (intervalTicks < 1) { intervalTicks = 1; changed = true; }
        if (intervalTicks > 1200) { intervalTicks = 1200; changed = true; }
        if (tradesPerCycle < 1) { tradesPerCycle = 1; changed = true; }
        if (tradesPerCycle > 64) { tradesPerCycle = 64; changed = true; }
        if (range < 1) { range = 1; changed = true; }
        if (range > 64) { range = 64; changed = true; }
        if (maxPerPlayer < 1) { maxPerPlayer = 1; changed = true; }
        if (maxTotal < 1) { maxTotal = 1; changed = true; }
        if (linkTimeoutSeconds < 5) { linkTimeoutSeconds = 5; changed = true; }
        return changed;
    }

    /** Parses JSON; null/blank gives defaults. Throws on malformed JSON. */
    public static Config parse(String json) {
        Config c = json == null || json.isBlank() ? null : GSON.fromJson(json, Config.class);
        if (c == null) c = new Config();
        c.clamp();
        return c;
    }

    /** Reads the file (creating it with defaults if missing). On bad JSON keeps {@code fallback} and leaves the file alone. */
    public static Config load(Path file, Config fallback) {
        try {
            if (Files.exists(file)) return parse(Files.readString(file));
            Config c = new Config();
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(c));
            return c;
        } catch (IOException | RuntimeException e) {
            AutoTrader.LOGGER.error("Could not read {}, keeping the previous settings", file, e);
            return fallback;
        }
    }
}
