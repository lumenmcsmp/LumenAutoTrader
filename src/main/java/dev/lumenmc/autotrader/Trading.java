package dev.lumenmc.autotrader;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/** One work cycle of a trader: pulls payment from the input chest, pushes results to the output chest, via the villager's real offers. */
public final class Trading {
    private Trading() {}

    // ---- containers ----------------------------------------------------------------------------------------------

    /** The inventory at pos (a double chest is seen as one), or null if the chunk is unloaded or nothing inventory-like is there. */
    public static Container containerAt(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof ChestBlock cb) return ChestBlock.getContainer(cb, s, level, pos, true);
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof Container c ? c : null;
    }

    /** Total items in c matching the predicate. */
    public static int count(Container c, Predicate<ItemStack> match) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty() && match.test(s)) n += s.getCount();
        }
        return n;
    }

    /** Removes up to n matching items; returns how many were removed. */
    public static int take(Container c, Predicate<ItemStack> match, int n) {
        int left = n;
        for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty() || !match.test(s)) continue;
            int t = Math.min(left, s.getCount());
            s.shrink(t);
            if (s.isEmpty()) c.setItem(i, ItemStack.EMPTY);
            left -= t;
        }
        if (left != n) c.setChanged();
        return n - left;
    }

    /** Puts the stack into c (or only counts, when simulating). Returns how many items did not fit. */
    public static int insert(Container c, ItemStack stack, boolean simulate) {
        int left = stack.getCount();
        int max = Math.min(stack.getMaxStackSize(), c.getMaxStackSize(stack));
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
                ItemStack cur = c.getItem(i);
                if (pass == 0 ? (cur.isEmpty() || !ItemStack.isSameItemSameComponents(cur, stack)) : !cur.isEmpty()) continue;
                if (!c.canPlaceItem(i, stack)) continue;
                int room = max - cur.getCount();
                if (room <= 0) continue;
                int t = Math.min(room, left);
                if (!simulate) {
                    if (cur.isEmpty()) c.setItem(i, stack.copyWithCount(t));
                    else cur.grow(t);
                }
                left -= t;
            }
        }
        if (!simulate && left != stack.getCount()) c.setChanged();
        return left;
    }

    // ---- several containers as one pool ----------------------------------------------------------------------------

    public static int countAll(List<Container> cs, Predicate<ItemStack> match) {
        int n = 0;
        for (Container c : cs) n += count(c, match);
        return n;
    }

    public static int takeAll(List<Container> cs, Predicate<ItemStack> match, int n) {
        int left = n;
        for (Container c : cs) {
            if (left <= 0) break;
            left -= take(c, match, left);
        }
        return n - left;
    }

    /** Inserts into the first containers with room; returns how many items did not fit anywhere. */
    public static int insertAll(List<Container> cs, ItemStack stack, boolean simulate) {
        int left = stack.getCount();
        for (Container c : cs) {
            if (left <= 0) break;
            left = insert(c, stack.copyWithCount(left), simulate);
        }
        return left;
    }

    /** The containers at these positions that are loaded and still hold items; chests that were removed are skipped. */
    public static List<Container> containersAt(ServerLevel level, List<int[]> positions) {
        List<Container> out = new ArrayList<>();
        for (int[] p : positions) {
            Container c = containerAt(level, new BlockPos(p[0], p[1], p[2]));
            if (c != null) out.add(c);
        }
        return out;
    }

    static Predicate<ItemStack> matcher(ItemCost cost) {
        return s -> cost.test(s.copyWithCount(cost.count()));
    }

    // ---- one cycle -----------------------------------------------------------------------------------------------

    /** Runs one work cycle and returns the status; the number of trades is added to {@code t.traded}. */
    public static Trader.Status work(ServerLevel level, Trader t, Config cfg) {
        BlockPos lectern = new BlockPos(t.x, t.y, t.z);
        BlockPos in = new BlockPos(t.inX, t.inY, t.inZ);
        BlockPos out = new BlockPos(t.outX, t.outY, t.outZ);
        if (!level.hasChunkAt(lectern) || !level.hasChunkAt(in) || !level.hasChunkAt(out)) return Trader.Status.UNLOADED;
        Container input0 = containerAt(level, in);
        Container output0 = containerAt(level, out);
        if (input0 == null || output0 == null) return Trader.Status.BROKEN_LINK;
        List<Container> input = new ArrayList<>();
        input.add(input0);
        List<Container> output = new ArrayList<>();
        output.add(output0);
        if (t.moreIn != null) input.addAll(containersAt(level, t.moreIn));
        if (t.moreOut != null) output.addAll(containersAt(level, t.moreOut));
        Container shulkers = t.hasShulkers ? containerAt(level, new BlockPos(t.shX, t.shY, t.shZ)) : null;
        if (t.compress) Packing.pack(output, shulkers);
        Villager v = villager(level, t);
        if (v == null) return Trader.Status.VILLAGER_MISSING;
        double r = cfg.range + 0.5;
        if (v.distanceToSqr(lectern.getX() + 0.5, lectern.getY() + 0.5, lectern.getZ() + 0.5) > r * r) return Trader.Status.VILLAGER_FAR;
        if (v.isTrading()) return Trader.Status.BUSY;

        int done = 0;
        Trader.Status why = Trader.Status.NO_OFFER;
        int limit = cfg.tradesPerCycle(t.tradesPerCycle);
        while (done < limit) {
            Trader.Status s = tradeOnce(level, v, t, input, output, cfg);
            if (s == Trader.Status.TRADED) { done++; continue; }
            why = s;
            break;
        }
        if (t.compress && done > 0) Packing.pack(output, shulkers);
        if (done > 0) {
            t.traded += done;
            if (cfg.effects) {
                level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 1.2, v.getZ(), 3, 0.3, 0.3, 0.3, 0.0);
            }
            return Trader.Status.TRADED;
        }
        return why;
    }

    public static Villager villager(ServerLevel level, Trader t) {
        try {
            return level.getEntity(UUID.fromString(t.villager)) instanceof Villager v && v.isAlive() ? v : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Does the first offer that can be done. Returns TRADED, or why nothing could be done. */
    private static Trader.Status tradeOnce(ServerLevel level, Villager v, Trader t, List<Container> input, List<Container> output, Config cfg) {
        MerchantOffers offers = v.getOffers();
        boolean eligible = false;
        boolean blockedByOutput = false;
        int chosen = t.tradeIndex == null ? -2 : chosenOffer(offers, t);
        if (chosen == -1) return Trader.Status.NO_OFFER;
        for (int oi = 0; oi < offers.size(); oi++) {
            if (chosen >= 0 && oi != chosen) continue;
            MerchantOffer offer = offers.get(oi);
            if (offer.isOutOfStock()) continue;
            if (t.filter != null && !t.filter.equals(BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).toString())) continue;
            eligible = true;
            ItemCost costA = offer.getItemCostA();
            int needA = offer.getCostA().getCount();
            Optional<ItemCost> costB = offer.getItemCostB();
            int needB = costB.isPresent() ? offer.getCostB().getCount() : 0;
            Predicate<ItemStack> mA = matcher(costA);
            Predicate<ItemStack> mB = costB.map(Trading::matcher).orElse(s -> false);
            // Same item on both sides: the pool must cover both at once.
            int haveA = countAll(input, mA);
            if (haveA < needA) continue;
            if (needB > 0 && countAll(input, mB) < needB + (mA.test(offer.getCostB()) ? needA : 0)) continue;
            ItemStack result = offer.assemble();
            if (insertAll(output, result, true) > 0) {
                blockedByOutput = true;
                continue;
            }
            takeAll(input, mA, needA);
            if (needB > 0) takeAll(input, mB, needB);
            insertAll(output, result, false);
            v.notifyTrade(offer);
            if (!cfg.xpOrbs) {
                for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, v.getBoundingBox().inflate(2.0), o -> o.tickCount == 0)) {
                    orb.discard();
                }
            }
            return Trader.Status.TRADED;
        }
        if (blockedByOutput) return Trader.Status.OUTPUT_FULL;
        return eligible ? Trader.Status.NO_INPUT : Trader.Status.NO_OFFER;
    }

    /** The key of what an offer gives and asks, to recognise it again after the villager's list changes. */
    public static String resultId(MerchantOffer o) {
        return BuiltInRegistries.ITEM.getKey(o.getResult().getItem()).toString();
    }

    public static String costId(MerchantOffer o) {
        return BuiltInRegistries.ITEM.getKey(o.getItemCostA().item().value()).toString();
    }

    /** Index of the offer the trader was set to: at its remembered position if it still looks the same, else wherever it moved to; -1 if gone. */
    static int chosenOffer(MerchantOffers offers, Trader t) {
        int i = t.tradeIndex;
        if (i >= 0 && i < offers.size() && same(offers.get(i), t)) return i;
        for (int k = 0; k < offers.size(); k++) if (same(offers.get(k), t)) return k;
        return -1;
    }

    private static boolean same(MerchantOffer o, Trader t) {
        return (t.tradeResult == null || t.tradeResult.equals(resultId(o))) && (t.tradeCost == null || t.tradeCost.equals(costId(o)));
    }

    /** True if both blocks are the same chest (the two halves of a double chest) or the same position. */
    public static boolean sameContainer(ServerLevel level, BlockPos a, BlockPos b) {
        if (a.equals(b)) return true;
        BlockState sa = level.getBlockState(a);
        return sa.getBlock() instanceof ChestBlock && sa.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && a.relative(ChestBlock.getConnectedDirection(sa)).equals(b);
    }

    public static boolean isLectern(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof LecternBlock;
    }
}
