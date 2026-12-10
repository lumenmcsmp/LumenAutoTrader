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
    /** Seconds between cycles for this trader; 0 = the config default. */
    public double intervalSeconds;
    /** Trades per cycle for this trader; 0 = the config default. */
    public int tradesPerCycle;
    /** Chosen offer: its position in the villager's list plus what it gives and asks (the position alone changes when trades are added). */
    public Integer tradeIndex;
    public String tradeResult;
    public String tradeCost;
    /** Game time of the next work cycle. Runtime only. */
    public transient long nextRun;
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
