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
    /** Seconds between work cycles of a trader (its own setting can override this, never below minIntervalSeconds). */
    public double intervalSeconds = 3.0;
    /** The shortest interval a trader may be set to, in seconds. */
    public double minIntervalSeconds = 0.5;
    /** Trades one trader does per work cycle (its own setting can override this, never above maxTradesPerCycle). */
    public int tradesPerCycle = 4;
    /** The most trades per cycle a trader may be set to. */
    public int maxTradesPerCycle = 64;
    /** Item to hold (sneaking, right click on the lectern) to switch a linked auto-trader on or off. */
    public String toggleItem = "minecraft:emerald_block";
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
    /** Extra input chests and extra output chests one trader may have, each. */
    public int maxExtraChests = 6;
    /** Seconds a player has to finish linking before the session expires. */
    public int linkTimeoutSeconds = 60;

    /** Ticks between cycles for a trader's own seconds (0 or less = the default), never below the configured minimum. */
    public int intervalTicks(double own) {
        double sec = own > 0 ? Math.max(own, minIntervalSeconds) : intervalSeconds;
        return Math.max(1, (int) Math.round(sec * 20));
    }

    /** Trades per cycle for a trader's own setting (0 or less = the default), never above the configured maximum. */
    public int tradesPerCycle(int own) {
        return own > 0 ? Math.min(own, maxTradesPerCycle) : tradesPerCycle;
    }

    public boolean clamp() {
        boolean changed = false;
        if (minIntervalSeconds < 0.05) { minIntervalSeconds = 0.05; changed = true; }
        if (minIntervalSeconds > 600) { minIntervalSeconds = 600; changed = true; }
        if (intervalSeconds < minIntervalSeconds) { intervalSeconds = minIntervalSeconds; changed = true; }
        if (intervalSeconds > 3600) { intervalSeconds = 3600; changed = true; }
        if (maxTradesPerCycle < 1) { maxTradesPerCycle = 1; changed = true; }
        if (maxTradesPerCycle > 1000) { maxTradesPerCycle = 1000; changed = true; }
        if (tradesPerCycle < 1) { tradesPerCycle = 1; changed = true; }
        if (tradesPerCycle > maxTradesPerCycle) { tradesPerCycle = maxTradesPerCycle; changed = true; }
        if (toggleItem == null || toggleItem.isBlank()) { toggleItem = "minecraft:emerald_block"; changed = true; }
        if (range < 1) { range = 1; changed = true; }
        if (range > 64) { range = 64; changed = true; }
        if (maxPerPlayer < 1) { maxPerPlayer = 1; changed = true; }
        if (maxTotal < 1) { maxTotal = 1; changed = true; }
        if (maxExtraChests < 0) { maxExtraChests = 0; changed = true; }
        if (maxExtraChests > 27) { maxExtraChests = 27; changed = true; }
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
