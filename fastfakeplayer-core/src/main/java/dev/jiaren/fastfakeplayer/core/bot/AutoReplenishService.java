package dev.jiaren.fastfakeplayer.core.bot;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class AutoReplenishService {
    public void replenishIfNeeded(FakePlayerInstance instance, Material previousMain, Material previousOff) {
        if (!instance.getSettings().isAutoReplenish()) {
            return;
        }
        Player player = instance.getBukkitPlayer();
        if (player == null) {
            return;
        }
        PlayerInventory inv = player.getInventory();

        if (previousMain != null && !previousMain.isAir()) {
            ItemStack currentMain = inv.getItemInMainHand();
            if (currentMain.getType().isAir() || currentMain.getAmount() <= 0) {
                int sourceSlot = findReplacementSlot(inv, previousMain, inv.getHeldItemSlot());
                if (sourceSlot >= 0) {
                    ItemStack replacement = inv.getItem(sourceSlot);
                    inv.setItem(sourceSlot, null);
                    inv.setItemInMainHand(replacement);
                }
            }
        }

        if (previousOff != null && !previousOff.isAir()) {
            ItemStack currentOff = inv.getItemInOffHand();
            if (currentOff.getType().isAir() || currentOff.getAmount() <= 0) {
                int sourceSlot = findReplacementSlot(inv, previousOff, -1);
                if (sourceSlot >= 0) {
                    ItemStack replacement = inv.getItem(sourceSlot);
                    inv.setItem(sourceSlot, null);
                    inv.setItemInOffHand(replacement);
                }
            }
        }
    }

    private int findReplacementSlot(PlayerInventory inv, Material targetMaterial, int excludedSlot) {
        for (int slot = 9; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack != null && stack.getType() == targetMaterial && stack.getAmount() > 0) {
                return slot;
            }
        }
        for (int slot = 0; slot < 9; slot++) {
            if (slot == excludedSlot) {
                continue;
            }
            ItemStack stack = inv.getItem(slot);
            if (stack != null && stack.getType() == targetMaterial && stack.getAmount() > 0) {
                return slot;
            }
        }
        return -1;
    }
}
