package dev.lumenmc.autotrader;

/** One linked lectern: its input chest, output chest and villager. Pure data, no Minecraft classes (unit-testable). */
public final class Trader {
    public String dim;
    public int x, y, z;
    public int inX, inY, inZ;
    public int outX, outY, outZ;
    /** UUID string of the villager. */
    public String villager;
    /** UUID string and last known name of the owner. */
    public String owner;
    public String ownerName;
    public boolean on;
    /** Only trade offers whose result is this item id (e.g. minecraft:emerald); null = any offer. */
    public String filter;
    /** Last work result, for the info command. Runtime only, never saved. */
    public transient Status status = Status.OFF;
    /** Trades done since the server started. Runtime only. */
    public transient long traded;

    public enum Status { OFF, TRADED, NO_INPUT, OUTPUT_FULL, NO_OFFER, VILLAGER_MISSING, VILLAGER_FAR, BROKEN_LINK, UNLOADED, BUSY }

    public String key() {
        return key(dim, x, y, z);
    }

    public static String key(String dim, int x, int y, int z) {
        return dim + "|" + x + "," + y + "," + z;
    }
}
