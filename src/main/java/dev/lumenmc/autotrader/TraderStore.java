package dev.lumenmc.autotrader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ordered list of traders with O(1) lookup by lectern position. Server thread only. */
public final class TraderStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final List<Trader> list = new ArrayList<>();
    private final Map<String, Trader> byKey = new HashMap<>();

    private static final class Data {
        List<Trader> traders = new ArrayList<>();
    }

    public int size() {
        return list.size();
    }

    public Trader get(int index) {
        return list.get(index);
    }

    public List<Trader> all() {
        return List.copyOf(list);
    }

    public Trader find(String dim, int x, int y, int z) {
        return byKey.get(Trader.key(dim, x, y, z));
    }

    public int countOwned(String owner) {
        int n = 0;
        for (Trader t : list) if (owner != null && owner.equals(t.owner)) n++;
        return n;
    }

    /** Adds, or replaces the trader already on that lectern. */
    public void put(Trader t) {
        Trader old = byKey.put(t.key(), t);
        if (old != null) list.set(list.indexOf(old), t);
        else list.add(t);
    }

    public Trader remove(Trader t) {
        if (byKey.remove(t.key(), t)) {
            list.remove(t);
            return t;
        }
        return null;
    }

    public int clear() {
        int n = list.size();
        list.clear();
        byKey.clear();
        return n;
    }

    public String toJson() {
        Data d = new Data();
        d.traders = new ArrayList<>(list);
        return GSON.toJson(d);
    }

    /** Parses the file text. Blank gives an empty store; malformed JSON throws. Invalid entries are skipped. */
    public static TraderStore fromJson(String json) {
        TraderStore store = new TraderStore();
        Data d = json == null || json.isBlank() ? null : GSON.fromJson(json, Data.class);
        if (d == null || d.traders == null) return store;
        for (Trader t : d.traders) {
            if (t == null || t.dim == null || t.villager == null) continue;
            t.status = t.on ? Trader.Status.UNLOADED : Trader.Status.OFF; // Gson skips field initializers: reset runtime state
            t.traded = 0;
            store.put(t);
        }
        return store;
    }
}
