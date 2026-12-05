package dev.sprintbridge.client;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** Select the next hotbar slot using the same local selection as the scroll wheel. */
final class BlockStackCycle {
    private int slot = -1;
    private int switchAt, visitLeft;
    private final Item[] items = new Item[PlayerInventory.getHotbarSize()];
    private final int[] remaining = new int[items.length];
    private final long[] lastUse = new long[items.length];

    void reset() {
        slot = -1;
        Arrays.fill(items, null);
        Arrays.fill(lastUse, -100);
    }

    void placed(PlayerInventory inventory, long tick, boolean creative) {
        int selected = inventory.getSelectedSlot();
        if (slot == selected && visitLeft > 0) visitLeft--;
        if (!creative) remaining[selected] = Math.max(0, remaining[selected] - 1);
        lastUse[selected] = tick;
        update(inventory, tick);
    }

    boolean update(PlayerInventory inventory, long tick) {
        int selected = inventory.getSelectedSlot();
        for (int i = 0; i < items.length; i++) {
            ItemStack observed = inventory.getStack(i);
            // Between inventory acknowledgements the client can briefly show a
            // count from before the last use. Keep our own count of confirmed
            // placements. An idle slot can resync after a pickup or refill.
            boolean idle = tick - lastUse[i] > 20;
            if ((!observed.isEmpty() && observed.getItem() != items[i]) || idle) {
                if (i == slot && observed.getItem() != items[i]) slot = -1;
                items[i] = observed.getItem();
                remaining[i] = observed.getCount();
            } else {
                remaining[i] = Math.min(remaining[i], observed.getCount());
            }
        }
        ItemStack stack = inventory.getStack(selected);
        if (!stack.isEmpty()) {
            if (!(stack.getItem() instanceof BlockItem)) {
                slot = -1;
                return false;
            }
            if (selected != slot) track(selected);
            if (remaining[selected] > switchAt && visitLeft > 0) return true;
        }
        for (int offset = 1; offset < items.length; offset++) {
            int next = (selected + offset) % items.length;
            if (remaining[next] > 0 && items[next] instanceof BlockItem) {
                inventory.setSelectedSlot(next);
                track(next);
                return true;
            }
        }
        return remaining[selected] > 0;
    }

    private void track(int selected) {
        slot = selected;
        int count = remaining[selected];
        // Consume small remnants on this visit so every stack can eventually finish.
        switchAt = count <= 4 ? 0 : (int)Math.round(count * ThreadLocalRandom.current().nextDouble(.40, .60));
        visitLeft = count - switchAt;
    }
}
