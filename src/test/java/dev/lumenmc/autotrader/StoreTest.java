package dev.lumenmc.autotrader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StoreTest {
    private static Trader trader(int x) {
        Trader t = new Trader();
        t.dim = "minecraft:overworld"; t.x = x; t.y = 64; t.z = 0;
        t.villager = "00000000-0000-0000-0000-000000000001";
        t.owner = "o"; t.on = true; t.filter = "minecraft:emerald";
        return t;
    }

    @Test
    void roundTripKeepsEverythingButRuntimeState() {
        TraderStore s = new TraderStore();
        Trader t = trader(1);
        t.traded = 9;
        s.put(t);
        s.put(trader(2));
        TraderStore back = TraderStore.fromJson(s.toJson());
        assertEquals(2, back.size());
        Trader b = back.find("minecraft:overworld", 1, 64, 0);
        assertNotNull(b);
        assertTrue(b.on);
        assertEquals("minecraft:emerald", b.filter);
        assertEquals(0, b.traded);
        assertEquals(Trader.Status.UNLOADED, b.status);
    }

    @Test
    void putReplacesTheTraderOnTheSameLectern() {
        TraderStore s = new TraderStore();
        s.put(trader(1));
        Trader again = trader(1);
        again.filter = null;
        s.put(again);
        assertEquals(1, s.size());
        assertNull(s.find("minecraft:overworld", 1, 64, 0).filter);
    }

    @Test
    void removeAndOwnership() {
        TraderStore s = new TraderStore();
        Trader t = trader(1);
        s.put(t);
        s.put(trader(2));
        assertEquals(2, s.countOwned("o"));
        assertNotNull(s.remove(t));
        assertNull(s.remove(t));
        assertEquals(1, s.size());
    }

    @Test
    void brokenEntriesAreSkipped() {
        assertEquals(0, TraderStore.fromJson("{\"traders\":[{\"x\":1}]}").size());
        assertEquals(0, TraderStore.fromJson("").size());
        assertThrows(RuntimeException.class, () -> TraderStore.fromJson("{oops"));
    }

    @Test
    void configIsClamped() {
        Config c = Config.parse("{\"intervalSeconds\":0,\"tradesPerCycle\":9999,\"range\":-5}");
        assertEquals(0.5, c.intervalSeconds);
        assertEquals(64, c.tradesPerCycle);
        assertEquals(10, c.intervalTicks(0));
        assertEquals(10, c.intervalTicks(0.1));
        assertEquals(40, c.intervalTicks(2));
        assertEquals(64, c.tradesPerCycle(9999));
        assertEquals(3, c.tradesPerCycle(3));
        assertEquals(1, c.range);
        assertTrue(Config.parse("").enabled);
    }
}
