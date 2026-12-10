package dev.lumenmc.autotrader;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import java.util.ArrayList;
import java.util.List;

/**
 * Packing of the output: 9 emeralds become an emerald block, and the blocks are stored in shulker boxes taken from another chest.
 * A box being filled stays in that chest until it is full, then it moves to the output chests. Boxes are only ever filled, never emptied.
 */
public final class Packing {
    /** Emerald blocks in a full shulker box: 27 slots of 64. */
    public static final int BOX_CAPACITY = 27 * 64;

    private Packing() {}

    /** Pure: the new block count of a box that held {@code have} and receives {@code add}, and how many did not fit. */
    public static int[] fill(int have, int add) {
        int total = Math.min(BOX_CAPACITY, have + add);
        return new int[]{total, have + add - total};
    }

    /** Pure: the stack sizes (64 each, the last one the rest) that hold a block total. */
    public static List<Integer> stackSizes(int blocks) {
        List<Integer> out = new ArrayList<>();
        for (int left = blocks; left > 0; left -= 64) out.add(Math.min(64, left));
        return out;
    }

    static List<ItemStack> stacks(int blocks) {
        List<ItemStack> out = new ArrayList<>();
        for (int n : stackSizes(blocks)) out.add(new ItemStack(Items.EMERALD_BLOCK, n));
        return out;
    }

    static boolean isShulker(ItemStack s) {
        return !s.isEmpty() && s.getItem() instanceof BlockItem b && b.getBlock() instanceof ShulkerBoxBlock;
    }

    /** Blocks inside a box if it holds only emerald blocks (an empty box gives 0), else -1. */
    static int emeraldBlocksIn(ItemStack box) {
        ItemContainerContents c = box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        int n = 0;
        for (ItemStack s : c.nonEmptyItemCopyStream().toList()) {
            if (!s.is(Items.EMERALD_BLOCK)) return -1;
            n += s.getCount();
        }
        return n;
    }

    /** One packing pass over the output chests. {@code shulkers} is the chest with the boxes, or null for emerald blocks only. */
    public static void pack(List<Container> outputs, Container shulkers) {
        int emeralds = Trading.countAll(outputs, s -> s.is(Items.EMERALD));
        int blocks = emeralds / 9;
        if (blocks > 0) {
            int taken = Trading.takeAll(outputs, s -> s.is(Items.EMERALD), blocks * 9);
            int made = taken / 9;
            int rest = taken - made * 9;
            int notFit = made > 0 ? Trading.insertAll(outputs, new ItemStack(Items.EMERALD_BLOCK, made), false) : 0;
            // never lose items: whatever did not fit goes back as emeralds
            int back = rest + notFit * 9;
            if (back > 0) Trading.insertAll(outputs, new ItemStack(Items.EMERALD, back), false);
        }
        if (shulkers != null) store(outputs, shulkers);
    }

    private static void store(List<Container> outputs, Container shulkers) {
        int loose = Trading.countAll(outputs, s -> s.is(Items.EMERALD_BLOCK));
        if (loose <= 0) return;
        int slot = -1;
        int have = 0;
        // a box already being filled
        for (int i = 0; i < shulkers.getContainerSize(); i++) {
            ItemStack s = shulkers.getItem(i);
            if (!isShulker(s) || s.getCount() != 1) continue;
            int n = emeraldBlocksIn(s);
            if (n > 0 && n < BOX_CAPACITY) { slot = i; have = n; break; }
        }
        ItemStack box;
        if (slot >= 0) {
            box = shulkers.getItem(slot);
        } else {
            // else a new one from the empty boxes
            int src = -1;
            for (int i = 0; i < shulkers.getContainerSize(); i++) {
                ItemStack s = shulkers.getItem(i);
                if (isShulker(s) && emeraldBlocksIn(s) == 0) { src = i; break; }
            }
            if (src < 0) return;
            ItemStack stack = shulkers.getItem(src);
            if (stack.getCount() == 1) {
                slot = src;
                box = stack;
            } else {
                int free = -1;
                for (int i = 0; i < shulkers.getContainerSize(); i++) if (shulkers.getItem(i).isEmpty()) { free = i; break; }
                if (free < 0) return; // no room to set the box being filled apart
                box = stack.split(1);
                shulkers.setItem(free, box);
                slot = free;
            }
        }
        int[] r = fill(have, loose);
        int moved = r[0] - have;
        if (moved <= 0) return;
        Trading.takeAll(outputs, s -> s.is(Items.EMERALD_BLOCK), moved);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(stacks(r[0])));
        shulkers.setChanged();
        if (r[0] >= BOX_CAPACITY) {
            // full: out to the output chests (it stays here if they have no room, and is not touched again)
            if (Trading.insertAll(outputs, box.copy(), true) == 0) {
                Trading.insertAll(outputs, box.copy(), false);
                shulkers.setItem(slot, ItemStack.EMPTY);
                shulkers.setChanged();
            }
        }
    }
}
