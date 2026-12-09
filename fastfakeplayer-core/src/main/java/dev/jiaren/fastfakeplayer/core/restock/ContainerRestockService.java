package dev.jiaren.fastfakeplayer.core.restock;

import dev.jiaren.fastfakeplayer.api.BoundContainer;
import dev.jiaren.fastfakeplayer.core.bot.FakePlayerInstance;
import dev.jiaren.fastfakeplayer.core.bot.InventoryGuiManager;
import dev.jiaren.fastfakeplayer.core.config.PluginConfig;
import dev.jiaren.fastfakeplayer.core.nav.NavigationService;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ContainerRestockService {
    private static final Set<Material> RAW_FISH_LOOT = EnumSet.of(
        Material.COD,
        Material.SALMON,
        Material.TROPICAL_FISH,
        Material.PUFFERFISH
    );

    private static final Set<Material> UNIVERSAL_PROTECTED_ITEMS = Set.of(
        Material.FISHING_ROD,
        Material.TORCH,
        Material.SOUL_TORCH,
        Material.SHIELD,
        Material.TOTEM_OF_UNDYING,
        Material.WATER_BUCKET,
        Material.FLINT_AND_STEEL,
        Material.SHEARS
    );

    private final PluginConfig config;
    private final NavigationService navigationService;
    private final Map<UUID, Long> cooldownUntilTick = new ConcurrentHashMap<>();
    private InventoryGuiManager guiManager;
    private long currentTick;

    public ContainerRestockService(PluginConfig config, NavigationService navigationService) {
        this.config = config;
        this.navigationService = navigationService;
    }

    public void setGuiManager(InventoryGuiManager guiManager) {
        this.guiManager = guiManager;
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
            if (!bot.isOnline()) {
                continue;
            }
            if (navigationService.isBusyWithLogistics(bot.getUniqueId()) || bot.isActionsPaused()) {
                continue;
            }
            long cd = cooldownUntilTick.getOrDefault(bot.getUniqueId(), 0L);
            if (currentTick < cd) {
                continue;
            }

            // 1. Supply restock if enabled & targets configured.
            if (bot.getSettings().isContainerRestock() && !bot.getRestockTargets().isEmpty()) {
                Map<Material, Integer> deficits = computeDeficits(bot, false);
                if (!deficits.isEmpty()) {
                    if (executeRestock(bot, deficits) > 0) {
                        continue;
                    }
                }
            }

            // 2. Universal full-bag auto-store for miners / mob farms / farmers / fishers.
            if (bot.getSettings().isAutoStore()) {
                Player bp = bot.getBukkitPlayer();
                if (bp != null && !bp.isDead()) {
                    int freeSlots = countFreeMainSlots(bp.getInventory());
                    if (freeSlots <= config.getAutoStoreFreeSlots()) {
                        triggerDepositLoot(bot, UNIVERSAL_PROTECTED_ITEMS, config.getAutoStoreSearchRadius());
                    }
                }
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
        if (navigationService.isBusyWithLogistics(bot.getUniqueId()) || bot.isActionsPaused()) {
            return -4;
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
        return executeRestock(bot, needs) > 0;
    }

    public boolean triggerDepositLoot(
        FakePlayerInstance bot,
        Set<Material> protectedMaterials,
        int searchRadius
    ) {
        if (navigationService.isBusyWithLogistics(bot.getUniqueId()) || bot.isActionsPaused()) {
            return false;
        }
        long cd = cooldownUntilTick.getOrDefault(bot.getUniqueId(), 0L);
        if (currentTick < cd) {
            return false;
        }
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return false;
        }
        if (!hasDepositableLoot(bot, protectedMaterials)) {
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 80L);
            return false;
        }

        List<Container> containers = findCandidateContainers(bot, BoundContainer.Role.DEPOSIT, searchRadius);
        Container targetContainer = null;
        for (Container container : containers) {
            if (hasAnyFreeSlot(container.getInventory()) && canAccessContainer(bot, container.getBlock())) {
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
            cooldownUntilTick.put(bot.getUniqueId(), currentTick + 60L);
            return true;
        }

        Location origin = player.getLocation().clone();
        float originYaw = origin.getYaw();
        float originPitch = origin.getPitch();
        bot.addPauseReason(FakePlayerInstance.PauseReason.STORING);

        int steps = navigationService.navigateTo(
            bot,
            containerLoc,
            2.8,
            NavigationService.NavKind.STORE_TO_CONTAINER,
            () -> {
                Block block = containerLoc.getBlock();
                if (isAllowedContainerType(block.getType()) && canAccessContainer(bot, block)) {
                    BlockState state = block.getState(false);
                    if (state instanceof Container liveContainer) {
                        faceLocation(bot, containerLoc);
                        depositLootIntoContainer(bot, liveContainer, protectedMaterials);
                    }
                }
                returnToWorkOrigin(
                    bot,
                    origin,
                    originYaw,
                    originPitch,
                    NavigationService.NavKind.STORE_RETURN,
                    FakePlayerInstance.PauseReason.STORING
                );
            },
            () -> {
                bot.removePauseReason(FakePlayerInstance.PauseReason.STORING);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 100L);
            }
        );

        if (steps < 0) {
            bot.removePauseReason(FakePlayerInstance.PauseReason.STORING);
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
        List<Container> containers = findCandidateContainers(bot, BoundContainer.Role.SUPPLY, config.getRestockSearchRadius());
        Container chosen = null;
        for (Container container : containers) {
            if (containerContainsSafeAny(bot, container.getInventory(), deficits.keySet())
                && canAccessContainer(bot, container.getBlock())) {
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
        bot.addPauseReason(FakePlayerInstance.PauseReason.RESTOCKING);

        int steps = navigationService.navigateTo(
            bot,
            containerLoc,
            2.8,
            NavigationService.NavKind.RESTOCK_TO_CONTAINER,
            () -> {
                Block block = containerLoc.getBlock();
                if (isAllowedContainerType(block.getType()) && canAccessContainer(bot, block)) {
                    BlockState state = block.getState(false);
                    if (state instanceof Container liveContainer) {
                        faceLocation(bot, containerLoc);
                        pullFromContainer(bot, liveContainer, deficits);
                    }
                }
                returnToWorkOrigin(
                    bot,
                    origin,
                    originYaw,
                    originPitch,
                    NavigationService.NavKind.RESTOCK_RETURN,
                    FakePlayerInstance.PauseReason.RESTOCKING
                );
            },
            () -> {
                bot.removePauseReason(FakePlayerInstance.PauseReason.RESTOCKING);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 100L);
            }
        );

        if (steps < 0) {
            bot.removePauseReason(FakePlayerInstance.PauseReason.RESTOCKING);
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
        NavigationService.NavKind returnKind,
        FakePlayerInstance.PauseReason pauseReason
    ) {
        int backSteps = navigationService.navigateTo(
            bot,
            origin,
            0.9,
            returnKind,
            () -> {
                bot.getBridge().setRotation(originYaw, originPitch);
                bot.removePauseReason(pauseReason);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 40L);
            },
            () -> {
                bot.removePauseReason(pauseReason);
                cooldownUntilTick.put(bot.getUniqueId(), currentTick + 80L);
            }
        );
        if (backSteps < 0) {
            bot.getBridge().setRotation(originYaw, originPitch);
            bot.removePauseReason(pauseReason);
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
                if (!isSafeToolDurability(bot, stack)) {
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
                        ItemStack updated = stack.clone();
                        updated.setAmount(leftInSource);
                        source.setItem(slot, updated);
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
                    if (found != null) {
                        botInv.setItem(foundSlot, null);
                        botInv.setItemInMainHand(found.clone());
                    }
                    break;
                }
            }
        }
        if (totalPulled > 0 && guiManager != null) {
            guiManager.notifyExternalInventoryChange(bot.getUniqueId());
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
            if (!isDepositableItem(bot, item, protectedMaterials)) {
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
                    botInv.setItem(slot, leftover.clone());
                }
            }
        }
        if (totalStored > 0 && guiManager != null) {
            guiManager.notifyExternalInventoryChange(bot.getUniqueId());
        }
        return totalStored;
    }

    private boolean hasDepositableLoot(FakePlayerInstance bot, Set<Material> protectedMaterials) {
        Player player = bot.getBukkitPlayer();
        if (player == null) {
            return false;
        }
        PlayerInventory botInv = player.getInventory();
        int heldSlot = botInv.getHeldItemSlot();
        for (int slot = 0; slot < 36; slot++) {
            if (slot == heldSlot) {
                continue;
            }
            if (isDepositableItem(bot, botInv.getItem(slot), protectedMaterials)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDepositableItem(
        FakePlayerInstance bot,
        ItemStack item,
        Set<Material> protectedMaterials
    ) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Material mat = item.getType();
        if (protectedMaterials.contains(mat)
            || bot.getRestockTargets().containsKey(mat)
            || isProtectedToolOrGear(mat)) {
            return false;
        }
        // Keep prepared/cooked foods for auto-eat, but allow depositing raw fish catches.
        if (mat.isEdible() && !RAW_FISH_LOOT.contains(mat)) {
            return false;
        }
        return true;
    }

    private static boolean isProtectedToolOrGear(Material mat) {
        if (mat == Material.FISHING_ROD
            || mat == Material.SHEARS
            || mat == Material.FLINT_AND_STEEL
            || mat == Material.SHIELD
            || mat == Material.TOTEM_OF_UNDYING
            || mat == Material.TRIDENT
            || mat == Material.MACE
            || mat == Material.BRUSH) {
            return true;
        }
        String name = mat.name();
        return name.endsWith("_PICKAXE")
            || name.endsWith("_AXE")
            || name.endsWith("_SHOVEL")
            || name.endsWith("_HOE")
            || name.endsWith("_SWORD");
    }

    private static boolean isSafeToolDurability(FakePlayerInstance bot, ItemStack stack) {
        if (!bot.getSettings().isToolGuard() || stack == null) {
            return true;
        }
        int maxDur = stack.getType().getMaxDurability();
        if (maxDur <= 0) {
            return true;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || meta.isUnbreakable() || !(meta instanceof Damageable dmg)) {
            return true;
        }
        int remaining = maxDur - dmg.getDamage();
        return remaining > bot.getSettings().getToolGuardThreshold();
    }

    private boolean canAccessContainer(FakePlayerInstance bot, Block block) {
        if (!config.isRestockRespectProtectionPlugins()) {
            return true;
        }
        if (block == null || !isAllowedContainerType(block.getType())) {
            return false;
        }
        Player actor = null;
        if (bot.getOwnerUuid() != null) {
            Player owner = Bukkit.getPlayer(bot.getOwnerUuid());
            if (owner != null && owner.isOnline() && owner.getWorld().equals(block.getWorld())) {
                actor = owner;
            }
        }
        if (actor == null) {
            actor = bot.getBukkitPlayer();
        }
        if (actor == null) {
            return false;
        }
        PlayerInteractEvent interactEvent = new PlayerInteractEvent(
            actor,
            Action.RIGHT_CLICK_BLOCK,
            null,
            block,
            BlockFace.UP,
            EquipmentSlot.HAND
        );
        Bukkit.getPluginManager().callEvent(interactEvent);
        return interactEvent.useInteractedBlock() != Event.Result.DENY;
    }

    private List<Container> findCandidateContainers(
        FakePlayerInstance bot,
        BoundContainer.Role requiredRole,
        int fallbackRadius
    ) {
        Player player = bot.getBukkitPlayer();
        if (player == null || player.getWorld() == null) {
            return List.of();
        }
        Location center = player.getLocation();
        World world = center.getWorld();
        double maxBoundDistSq = (double) config.getRestockBoundMaxDistance() * config.getRestockBoundMaxDistance();

        List<Container> boundFound = new ArrayList<>();
        Set<Location> seenInventories = new HashSet<>();

        for (BoundContainer bc : bot.getBoundContainers()) {
            boolean roleMatches = requiredRole == BoundContainer.Role.SUPPLY
                ? bc.role().allowsSupply()
                : bc.role().allowsDeposit();
            if (!roleMatches || !world.getName().equals(bc.worldName())) {
                continue;
            }
            if (!world.isChunkLoaded(bc.x() >> 4, bc.z() >> 4)) {
                continue;
            }
            Block block = world.getBlockAt(bc.x(), bc.y(), bc.z());
            if (!isAllowedContainerType(block.getType())) {
                continue;
            }
            if (block.getLocation().distanceSquared(center) > maxBoundDistSq) {
                continue;
            }
            BlockState state = block.getState(false);
            if (state instanceof Container container) {
                Location dedupKey = inventoryDedupKey(container);
                if (seenInventories.add(dedupKey)) {
                    boundFound.add(container);
                }
            }
        }
        boundFound.sort(Comparator.comparingDouble(c -> c.getLocation().distanceSquared(center)));

        if (config.isRestockBindOnlyMode()) {
            return boundFound;
        }

        List<Container> nearbyFound = findNearbyContainers(center, fallbackRadius, seenInventories);
        if (boundFound.isEmpty()) {
            return nearbyFound;
        }
        List<Container> combined = new ArrayList<>(boundFound.size() + nearbyFound.size());
        combined.addAll(boundFound);
        combined.addAll(nearbyFound);
        return combined;
    }

    private List<Container> findNearbyContainers(Location center, int radius, Set<Location> seenInventories) {
        World world = center.getWorld();
        if (world == null) {
            return List.of();
        }
        int minChunkX = (center.getBlockX() - radius) >> 4;
        int maxChunkX = (center.getBlockX() + radius) >> 4;
        int minChunkZ = (center.getBlockZ() - radius) >> 4;
        int maxChunkZ = (center.getBlockZ() + radius) >> 4;
        double maxDistSq = (double) radius * radius;

        List<Container> found = new ArrayList<>();
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                if (!world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                Chunk chunk = world.getChunkAt(cx, cz);
                for (BlockState tile : chunk.getTileEntities(block -> isAllowedContainerType(block.getType()), false)) {
                    if (tile instanceof Container container) {
                        double distSq = tile.getLocation().distanceSquared(center);
                        if (distSq <= maxDistSq) {
                            Location dedupKey = inventoryDedupKey(container);
                            if (seenInventories.add(dedupKey)) {
                                found.add(container);
                            }
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(c -> c.getLocation().distanceSquared(center)));
        return found;
    }

    private static Location inventoryDedupKey(Container container) {
        Location invKey = container.getInventory().getLocation();
        return invKey != null ? invKey : container.getLocation();
    }

    public static Location resolveCanonicalBlockLocation(Block block) {
        if (block == null) {
            return null;
        }
        BlockState state = block.getState(false);
        if (state instanceof Container container) {
            InventoryHolder holder = container.getInventory().getHolder();
            if (holder instanceof DoubleChest dc) {
                InventoryHolder left = dc.getLeftSide();
                if (left instanceof Container leftContainer) {
                    return leftContainer.getLocation();
                }
            }
        }
        return block.getLocation();
    }

    public static boolean isAllowedContainerType(Material type) {
        if (type == Material.CHEST || type == Material.TRAPPED_CHEST || type == Material.BARREL) {
            return true;
        }
        return Tag.SHULKER_BOXES.isTagged(type);
    }

    private static boolean containerContainsSafeAny(FakePlayerInstance bot, Inventory inv, Set<Material> materials) {
        for (ItemStack item : inv.getContents()) {
            if (item != null && !item.getType().isAir()
                && materials.contains(item.getType())
                && isSafeToolDurability(bot, item)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAnyFreeSlot(Inventory inv) {
        return inv.firstEmpty() != -1;
    }

    private static int countFreeMainSlots(PlayerInventory inv) {
        int free = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType().isAir()) {
                free++;
            }
        }
        return free;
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
