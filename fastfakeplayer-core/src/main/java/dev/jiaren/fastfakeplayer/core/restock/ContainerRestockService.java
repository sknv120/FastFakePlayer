package dev.jiaren.fastfakeplayer.core.restock;

import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.nav.NavigationService;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ContainerRestockService {
    private final PluginConfig config;
    private final NavigationService navigationService;
    private final Map<UUID, Long> cooldownUntilTick = new ConcurrentHashMap<>();
    private long currentTick;

    public ContainerRestockService(PluginConfig config, NavigationService navigationService) {
        this.config = config;
        this.navigationService = navigationService;
    }

    public void tick(Collection<FakePlayerInstance> bots) {
        currentTick++;
        if (!config.isRestockEnabled()) {
            return;
        }
        int interval = config.getRestockCheckIntervalTicks();
        if (currentTick % interval != 0) {
            return;
        }

        for (FakePlayerInstance bot : bots) {
            if (!bot.isOnline() || !bot.getSettings().isContainerRestock()) {
                continue;
            }
            if (bot.getRestockTargets().isEmpty()) {
                continue;
            }
            if (navigationService.isBusyWithLogistics(bot.getUniqueId()) || bot.isActionsPaused()) {
                continue;
            }
            long cd = cooldownUntilTick.getOrDefault(bot.getUniqueId(), 0L);
            if (currentTick < cd) {
                continue;
            }

            Map<Material, Integer> deficits = computeDeficits(bot, false);
            if (!deficits.isEmpty()) {
                executeRestock(bot, deficits);
            }
        }
    }

    public int triggerManualRestock(FakePlayerInstance bot) {
        if (!config.isRestockEnabled() || !bot.getSettings().isContainerRestock()) {
            return -2;
        }
        if (bot.getRestockTargets().isEmpty()) {
            return -3;
        }
        Map<Material, Integer> deficits = computeDeficits(bot, true);
        if (deficits.isEmpty()) {
            return 0;
        }
        return executeRestock(bot, deficits);
    }

    public boolean requestImmediateMaterial(FakePlayerInstance bot, Material material, int amount) {
        if (!config.isRestockEnabled() || !bot.getSettings().isContainerRestock()) {
            return false;
        }
        if (navigationService.isBusyWithLogistics(bot.getUniqueId()) || bot.isActionsPaused()) {
            return false;
        }
        long cd = cooldownUntilTick.getOrDefault(bot.getUniqueId(), 0L);
        if (currentTick < cd) {
            return false;
        }
        Map<Material, Integer> needs = Map.of(material, Math.max(1, amount));
        return executeRestock(bot, needs) >= 0;
    }

    public boolean triggerDepositLoot(
        FakePlayerInstance bot,
        Set<Material> protectedMaterials,
        int searchRadius
    ) {
        if (navigationService.isBusyWithLogistics(bot.getUniqueId()) || bot.isActionsPaused()) {
            return false;
        }
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return false;
        }

        List<Container> containers = findNearbyContainers(player.getLocation(), searchRadius);
        Container targetContainer = null;
        for (Container container : containers) {
            if (hasAnyFreeSlot(container.getInventory())) {
                targetContainer = container;
                break;
            }
        }
        if (targetContainer == null) {
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 100L);
            return false;
        }

        final Location containerLoc = targetContainer.getLocation().add(0.5, 0.5, 0.5);
        if (!config.isRestockWalkToContainer()) {
            depositLootIntoContainer(bot, targetContainer, protectedMaterials);
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 40L);
            return true;
        }

        Location origin = player.getLocation().clone();
        float originYaw = origin.getYaw();
        float originPitch = origin.getPitch();
        bot.setActionsPaused(true);

        int steps = navigationService.navigateTo(
            bot,
            containerLoc,
            2.8,
            NavigationService.NavKind.STORE_TO_CONTAINER,
            () -> {
                BlockState state = containerLoc.getBlock().getState();
                if (state instanceof Container liveContainer) {
                    faceLocation(bot, containerLoc);
                    depositLootIntoContainer(bot, liveContainer, protectedMaterials);
                }
                returnToWorkOrigin(bot, origin, originYaw, originPitch, NavigationService.NavKind.STORE_RETURN);
            },
            () -> {
                bot.setActionsPaused(false);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 100L);
            }
        );

        if (steps < 0) {
            bot.setActionsPaused(false);
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 100L);
            return false;
        }
        return true;
    }

    private int executeRestock(FakePlayerInstance bot, Map<Material, Integer> deficits) {
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return -1;
        }
        List<Container> containers = findNearbyContainers(player.getLocation(), config.getRestockSearchRadius());
        Container chosen = null;
        for (Container container : containers) {
            if (containerContainsAny(container.getInventory(), deficits.keySet())) {
                chosen = container;
                break;
            }
        }
        if (chosen == null) {
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 80L);
            return -1;
        }

        final Location containerLoc = chosen.getLocation().add(0.5, 0.5, 0.5);
        if (!config.isRestockWalkToContainer()) {
            int taken = pullFromContainer(bot, chosen, deficits);
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 40L);
            return taken;
        }

        Location origin = player.getLocation().clone();
        float originYaw = origin.getYaw();
        float originPitch = origin.getPitch();
        bot.setActionsPaused(true);

        int steps = navigationService.navigateTo(
            bot,
            containerLoc,
            2.8,
            NavigationService.NavKind.RESTOCK_TO_CONTAINER,
            () -> {
                BlockState state = containerLoc.getBlock().getState();
                if (state instanceof Container liveContainer) {
                    faceLocation(bot, containerLoc);
                    pullFromContainer(bot, liveContainer, deficits);
                }
                returnToWorkOrigin(bot, origin, originYaw, originPitch, NavigationService.NavKind.RESTOCK_RETURN);
            },
            () -> {
                bot.setActionsPaused(false);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 100L);
            }
        );

        if (steps < 0) {
            bot.setActionsPaused(false);
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 100L);
            return -1;
        }
        return 1;
    }

    private void returnToWorkOrigin(
        FakePlayerInstance bot,
        Location origin,
        float originYaw,
        float originPitch,
        NavigationService.NavKind returnKind
    ) {
        int backSteps = navigationService.navigateTo(
            bot,
            origin,
            0.9,
            returnKind,
            () -> {
                bot.getBridge().setRotation(originYaw, originPitch);
                bot.setActionsPaused(false);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 40L);
            },
            () -> {
                bot.getBridge().setRotation(originYaw, originPitch);
                bot.setActionsPaused(false);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 80L);
            }
        );
        if (backSteps < 0) {
            bot.getBridge().setRotation(originYaw, originPitch);
            bot.setActionsPaused(false);
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 60L);
        }
    }

    private Map<Material, Integer> computeDeficits(FakePlayerInstance bot, boolean forceFull) {
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return Map.of();
        }
        Map<Material, Integer> deficits = new LinkedHashMap<>();
        double triggerRatio = config.getRestockTriggerRatio();

        for (Map.Entry<Material, Integer> entry : bot.getRestockTargets().entrySet()) {
            Material mat = entry.getKey();
            int target = entry.getValue();
            int have = countMaterial(player.getInventory(), mat);
            if (have >= target) {
                continue;
            }
            int threshold = (int) Math.floor(target * triggerRatio);
            if (forceFull || have == 0 || have <= threshold) {
                deficits.put(mat, target - have);
            }
        }
        return deficits;
    }

    private int pullFromContainer(FakePlayerInstance bot, Container container, Map<Material, Integer> deficits) {
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return 0;
        }
        Inventory source = container.getInventory();
        PlayerInventory botInv = player.getInventory();
        int totalPulled = 0;

        for (Map.Entry<Material, Integer> need : deficits.entrySet()) {
            Material mat = need.getKey();
            int remaining = need.getValue();
            if (remaining <= 0) {
                continue;
            }

            for (int slot = 0; slot < source.getSize() && remaining > 0; slot++) {
                ItemStack stack = source.getItem(slot);
                if (stack == null || stack.getType() != mat || stack.getAmount() <= 0) {
                    continue;
                }
                int take = Math.min(remaining, stack.getAmount());
                ItemStack toGive = stack.clone();
                toGive.setAmount(take);

                Map<Integer, ItemStack> overflow = botInv.addItem(toGive);
                int notAdded = 0;
                for (ItemStack leftover : overflow.values()) {
                    notAdded += leftover.getAmount();
                }
                int actuallyMoved = take - notAdded;
                if (actuallyMoved > 0) {
                    int leftInSource = stack.getAmount() - actuallyMoved;
                    if (leftInSource <= 0) {
                        source.setItem(slot, null);
                    } else {
                        stack.setAmount(leftInSource);
                        source.setItem(slot, stack);
                    }
                    remaining -= actuallyMoved;
                    totalPulled += actuallyMoved;
                }
                if (notAdded > 0) {
                    break;
                }
            }
        }

        if (botInv.getItemInMainHand().getType().isAir() && totalPulled > 0) {
            for (Material mat : deficits.keySet()) {
                int foundSlot = findSlot(botInv, mat);
                if (foundSlot >= 0) {
                    ItemStack found = botInv.getItem(foundSlot);
                    botInv.setItem(foundSlot, null);
                    botInv.setItemInMainHand(found);
                    break;
                }
            }
        }
        return totalPulled;
    }

    private int depositLootIntoContainer(
        FakePlayerInstance bot,
        Container container,
        Set<Material> protectedMaterials
    ) {
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return 0;
        }
        PlayerInventory botInv = player.getInventory();
        Inventory dest = container.getInventory();
        int heldSlot = botInv.getHeldItemSlot();
        int totalStored = 0;

        for (int slot = 0; slot < 36; slot++) {
            if (slot == heldSlot) {
                continue;
            }
            ItemStack item = botInv.getItem(slot);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            Material mat = item.getType();
            if (protectedMaterials.contains(mat)
                || bot.getRestockTargets().containsKey(mat)
                || mat == Material.FISHING_ROD
                || mat.isEdible()) {
                continue;
            }

            Map<Integer, ItemStack> overflow = dest.addItem(item.clone());
            if (overflow.isEmpty()) {
                totalStored += item.getAmount();
                botInv.setItem(slot, null);
            } else {
                ItemStack leftover = overflow.values().iterator().next();
                int moved = item.getAmount() - leftover.getAmount();
                if (moved > 0) {
                    totalStored += moved;
                    botInv.setItem(slot, leftover);
                }
            }
        }
        return totalStored;
    }

    private List<Container> findNearbyContainers(Location center, int radius) {
        World world = center.getWorld();
        if (world == null) {
            return List.of();
        }
        int minChunkX = (center.getBlockX() - radius) >> 4;
        int maxChunkX = (center.getBlockX() + radius) >> 4;
        int minChunkZ = (center.getBlockZ() - radius) >> 4;
        int maxChunkZ = (center.getBlockZ() + radius) >> 4;
        double maxDistSq = radius * radius;

        List<Container> found = new ArrayList<>();
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                if (!world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                Chunk chunk = world.getChunkAt(cx, cz);
                for (BlockState tile : chunk.getTileEntities()) {
                    if (tile instanceof Container container) {
                        double distSq = tile.getLocation().distanceSquared(center);
                        if (distSq <= maxDistSq) {
                            found.add(container);
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(c -> c.getLocation().distanceSquared(center)));
        return found;
    }

    private static boolean containerContainsAny(Inventory inv, Set<Material> materials) {
        for (ItemStack item : inv.getContents()) {
            if (item != null && !item.getType().isAir() && materials.contains(item.getType())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAnyFreeSlot(Inventory inv) {
        return inv.firstEmpty() != -1;
    }

    private static int countMaterial(PlayerInventory inv, Material material) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() == material) {
                count += item.getAmount();
            }
        }
        ItemStack off = inv.getItemInOffHand();
        if (off.getType() == material) {
            count += off.getAmount();
        }
        return count;
    }

    private static int findSlot(PlayerInventory inv, Material material) {
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() == material && item.getAmount() > 0) {
                return i;
            }
        }
        return -1;
    }

    private static void faceLocation(FakePlayerInstance bot, Location target) {
        Location eye = bot.getBukkitPlayer().getEyeLocation();
        double dx = target.getX() - eye.getX();
        double dy = target.getY() - eye.getY();
        double dz = target.getZ() - eye.getZ();
        double horiz = Math.hypot(dx, dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));
        bot.getBridge().setRotation(yaw, pitch);
    }

    public void removeBot(UUID botUuid) {
        cooldownUntilTick.remove(botUuid);
    }
}
