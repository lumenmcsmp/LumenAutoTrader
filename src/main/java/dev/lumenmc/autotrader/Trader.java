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
    /** More input chests, as {x, y, z} (the first one is inX/inY/inZ). Payment is taken from all of them. */
    public java.util.List<int[]> moreIn = new java.util.ArrayList<>();
    /** More output chests, as {x, y, z} (the first one is outX/outY/outZ). Results go to the first one with room. */
    public java.util.List<int[]> moreOut = new java.util.ArrayList<>();
    /** Chest that holds the empty shulker boxes emerald blocks are packed into. Filled boxes go to the output chests. */
    public boolean hasShulkers;
    public int shX, shY, shZ;
    /** Turn 9 emeralds in the output into an emerald block. */
    public boolean compress;
    /** Game time of the next work cycle. Runtime only. */
    public transient long nextRun;
    /** Last work result, for the info command. Runtime only, never saved. */
    public transient Status status = Status.OFF;
    /** Trades done since the server started. Runtime only. */
    public transient long traded;

    public enum Status { OFF, TRADED, NO_INPUT, OUTPUT_FULL, NO_OFFER, VILLAGER_MISSING, VILLAGER_FAR, BROKEN_LINK, UNLOADED, BUSY }

    /** Every input chest position, primary first. Null-safe for data saved before the extra chests existed. */
    public java.util.List<int[]> inputs() {
        java.util.List<int[]> l = new java.util.ArrayList<>();
        l.add(new int[]{inX, inY, inZ});
        if (moreIn != null) l.addAll(moreIn);
        return l;
    }

    public java.util.List<int[]> outputs() {
        java.util.List<int[]> l = new java.util.ArrayList<>();
        l.add(new int[]{outX, outY, outZ});
        if (moreOut != null) l.addAll(moreOut);
        return l;
    }

    public String key() {
        return key(dim, x, y, z);
    }

    public static String key(String dim, int x, int y, int z) {
        return dim + "|" + x + "," + y + "," + z;
    }
}
