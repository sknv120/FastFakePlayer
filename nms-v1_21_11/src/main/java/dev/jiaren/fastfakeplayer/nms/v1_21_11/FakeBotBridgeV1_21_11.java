package dev.jiaren.fastfakeplayer.nms.v1_21_11;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.api.NmsBotBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Damageable;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.RayTraceResult;

import java.util.Set;
import java.util.UUID;

public final class FakeBotBridgeV1_21_11 implements NmsBotBridge {
    private final MinecraftServer server;
    private final UUID uuid;
    private final FakeConnectionV1_21_11 fakeConnection;

    private ServerPlayer player;
    private double interactionReach = 4.5;

    private float moveForward;
    private float moveStrafe;

    private BlockPos miningPos;
    private Direction miningFace;
    private float miningProgress;
    private int actionSequence;

    public FakeBotBridgeV1_21_11(
        MinecraftServer server,
        ServerPlayer player,
        FakeConnectionV1_21_11 fakeConnection
    ) {
        this.server = server;
        this.player = player;
        this.uuid = player.getUUID();
        this.fakeConnection = fakeConnection;
    }

    @Override
    public Player getBukkitPlayer() {
        return player.getBukkitEntity();
    }

    @Override
    public UUID getUniqueId() {
        return uuid;
    }

    @Override
    public String getName() {
        return player.getBukkitEntity().getName();
    }

    @Override
    public boolean isConnected() {
        return fakeConnection.isConnected() && !player.hasDisconnected();
    }

    @Override
    public void setInteractionReach(double reach) {
        this.interactionReach = Math.max(2.0, Math.min(8.0, reach));
    }

    @Override
    public void resetFreshPlayerState() {
        Player bukkit = getBukkitPlayer();
        bukkit.getInventory().clear();
        bukkit.getInventory().setArmorContents(new org.bukkit.inventory.ItemStack[4]);
        bukkit.getInventory().setItemInOffHand(null);
        bukkit.getEnderChest().clear();
        bukkit.setExp(0.0f);
        bukkit.setLevel(0);
        bukkit.setFireTicks(0);
        bukkit.setFreezeTicks(0);
        bukkit.setFallDistance(0.0f);
        for (PotionEffect effect : bukkit.getActivePotionEffects()) {
            bukkit.removePotionEffect(effect.getType());
        }
        player.setHealth(player.getMaxHealth());
        bukkit.setFoodLevel(20);
        bukkit.setSaturation(5.0f);
    }

    @Override
    public boolean respawn() {
        stopMining();
        if (!fakeConnection.isConnected()) {
            return false;
        }
        getBukkitPlayer().spigot().respawn();
        ServerPlayer fresh = server.getPlayerList().getPlayer(uuid);
        if (fresh == null) {
            return false;
        }
        this.player = fresh;
        if (this.player.connection != null) {
            this.player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            this.player.connection.resetPosition();
        }
        return true;
    }

    @Override
    public void tick() {
        if (!isConnected()) {
            return;
        }
        if (player.isDeadOrDying()) {
            stopMining();
            return;
        }

        if (!player.isPassenger()) {
            simulatePhysicsStep();
        }

        player.doTick();
        player.level().getChunkSource().move(player);
        player.setYHeadRot(player.getYRot());
        if (player.connection != null) {
            player.connection.resetPosition();
        }
    }

    private void simulatePhysicsStep() {
        Vec3 velocity = player.getDeltaMovement();
        double vx = velocity.x;
        double vy = velocity.y;
        double vz = velocity.z;

        if (moveForward != 0.0f || moveStrafe != 0.0f) {
            double baseSpeed = Math.max(0.05, player.getSpeed() * 2.15);
            double speed = player.isSprinting()
                ? baseSpeed * 1.3
                : (player.isShiftKeyDown() ? baseSpeed * 0.3 : baseSpeed);
            double yawRad = Math.toRadians(player.getYRot());
            double sin = Math.sin(yawRad);
            double cos = Math.cos(yawRad);

            double dx = (moveStrafe * cos - moveForward * sin);
            double dz = (moveForward * cos + moveStrafe * sin);
            double len = Math.hypot(dx, dz);
            if (len > 1.0e-4) {
                double targetVx = (dx / len) * speed;
                double targetVz = (dz / len) * speed;
                double accel = player.onGround() ? 0.65 : 0.25;
                vx = vx * (1.0 - accel) + targetVx * accel;
                vz = vz * (1.0 - accel) + targetVz * accel;
            }
        }

        if (!player.isNoGravity()) {
            if (player.isInWater()) {
                vy = (vy - 0.02) * 0.8;
            } else {
                vy = (vy - 0.08) * 0.98;
            }
        }

        Vec3 step = new Vec3(vx, vy, vz);
        if (step.lengthSqr() > 1.0e-7 || !player.onGround()) {
            player.setDeltaMovement(step);
            player.move(MoverType.SELF, step);
        }

        Vec3 afterMove = player.getDeltaMovement();
        double drag = player.onGround() ? 0.546 : 0.91;
        double nextVx = Math.abs(afterMove.x * drag) < 0.003 ? 0.0 : afterMove.x * drag;
        double nextVz = Math.abs(afterMove.z * drag) < 0.003 ? 0.0 : afterMove.z * drag;
        double nextVy = player.onGround() && afterMove.y < 0.0 ? 0.0 : afterMove.y;
        player.setDeltaMovement(nextVx, nextVy, nextVz);
    }

    @Override
    public void setMoveInput(float forward, float strafe) {
        this.moveForward = forward;
        this.moveStrafe = strafe;
        player.zza = forward;
        player.xxa = strafe;
    }

    @Override
    public void setRotation(float yaw, float pitch) {
        float clampedPitch = Math.max(-90.0f, Math.min(90.0f, pitch));
        player.setYRot(yaw);
        player.setXRot(clampedPitch);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
    }

    @Override
    public void setSneaking(boolean sneaking) {
        player.setShiftKeyDown(sneaking);
    }

    @Override
    public void setSprinting(boolean sprinting) {
        player.setSprinting(sprinting);
    }

    @Override
    public void jump() {
        if (player.onGround()) {
            player.jumpFromGround();
        } else if (player.isInWater()) {
            Vec3 v = player.getDeltaMovement();
            player.setDeltaMovement(v.x, Math.min(0.18, v.y + 0.06), v.z);
        }
    }

    @Override
    public boolean attack() {
        return attack(false);
    }

    @Override
    public boolean attack(boolean respectCooldown) {
        if (respectCooldown && player.getAttackStrengthScale(0.5f) < 1.0f) {
            return false;
        }
        Player bukkit = getBukkitPlayer();
        RayTraceResult entityHit = rayTraceVisibleAttackTarget(bukkit);
        player.swing(InteractionHand.MAIN_HAND);
        if (entityHit != null && entityHit.getHitEntity() != null) {
            Entity nmsTarget = ((CraftEntity) entityHit.getHitEntity()).getHandle();
            player.attack(nmsTarget);
            return true;
        }
        player.resetAttackStrengthTicker();
        return false;
    }

    @Override
    public boolean useItemOrInteract() {
        Player bukkit = getBukkitPlayer();
        ServerLevel level = player.level();

        RayTraceResult entityHit = rayTraceVisibleEntity(bukkit);
        if (entityHit != null && entityHit.getHitEntity() != null) {
            Entity nmsTarget = ((CraftEntity) entityHit.getHitEntity()).getHandle();
            for (InteractionHand hand : InteractionHand.values()) {
                InteractionResult result = player.interactOn(nmsTarget, hand);
                if (result.consumesAction()) {
                    player.swing(hand);
                    return true;
                }
            }
        }

        RayTraceResult blockHit = rayTraceTargetBlock(bukkit);
        if (blockHit != null && blockHit.getHitBlock() != null && blockHit.getHitBlockFace() != null) {
            Block hitBlock = blockHit.getHitBlock();
            Direction dir = toDirection(blockHit.getHitBlockFace());
            BlockPos pos = new BlockPos(hitBlock.getX(), hitBlock.getY(), hitBlock.getZ());
            Vec3 hitVec = new Vec3(
                blockHit.getHitPosition().getX(),
                blockHit.getHitPosition().getY(),
                blockHit.getHitPosition().getZ()
            );
            BlockHitResult nmsHit = new BlockHitResult(hitVec, dir, pos, false);
            for (InteractionHand hand : InteractionHand.values()) {
                ItemStack stack = player.getItemInHand(hand);
                InteractionResult result = player.gameMode.useItemOn(player, level, stack, hand, nmsHit);
                if (result.consumesAction()) {
                    player.swing(hand);
                    return true;
                }
            }
        }

        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.isEmpty()) {
                InteractionResult result = player.gameMode.useItem(player, level, stack, hand);
                if (result.consumesAction()) {
                    player.swing(hand);
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean useMainHandItem() {
        ServerLevel level = player.level();
        ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (stack.isEmpty()) {
            return false;
        }
        InteractionResult result = player.gameMode.useItem(player, level, stack, InteractionHand.MAIN_HAND);
        if (result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    @Override
    public boolean isUsingItem() {
        return player.isUsingItem();
    }

    @Override
    public void stopUsingItem() {
        if (player.isUsingItem()) {
            player.stopUsingItem();
        }
    }

    @Override
    public boolean tickMineBlock() {
        Player bukkit = getBukkitPlayer();
        ServerLevel level = player.level();
        RayTraceResult blockHit = rayTraceTargetBlock(bukkit);

        if (blockHit == null || blockHit.getHitBlock() == null || blockHit.getHitBlockFace() == null) {
            stopMining();
            return false;
        }

        Block hitBlock = blockHit.getHitBlock();
        BlockPos targetPos = new BlockPos(hitBlock.getX(), hitBlock.getY(), hitBlock.getZ());
        Direction targetFace = toDirection(blockHit.getHitBlockFace());
        BlockState state = level.getBlockState(targetPos);

        if (state.isAir()) {
            stopMining();
            return false;
        }

        int maxHeight = bukkit.getWorld().getMaxHeight();
        if (!targetPos.equals(miningPos)) {
            stopMining();
            this.miningPos = targetPos;
            this.miningFace = targetFace;
            this.miningProgress = 0.0f;
            player.gameMode.handleBlockBreakAction(
                targetPos,
                ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                targetFace,
                maxHeight,
                ++actionSequence
            );
            player.swing(InteractionHand.MAIN_HAND);
            if (player.isCreative() || level.getBlockState(targetPos).isAir()) {
                this.miningPos = null;
                this.miningFace = null;
                this.miningProgress = 0.0f;
                return true;
            }
            return false;
        }

        float destroyDelta = state.getDestroyProgress(player, level, targetPos);
        if (destroyDelta <= 0.0f) {
            return false;
        }

        this.miningProgress += destroyDelta;
        player.swing(InteractionHand.MAIN_HAND);
        if (this.miningProgress >= 1.0f) {
            player.gameMode.handleBlockBreakAction(
                targetPos,
                ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
                targetFace,
                maxHeight,
                ++actionSequence
            );
            this.miningPos = null;
            this.miningFace = null;
            this.miningProgress = 0.0f;
            return true;
        }
        return false;
    }

    @Override
    public void stopMining() {
        if (miningPos != null && miningFace != null) {
            int maxHeight = getBukkitPlayer().getWorld().getMaxHeight();
            player.gameMode.handleBlockBreakAction(
                miningPos,
                ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                miningFace,
                maxHeight,
                ++actionSequence
            );
            this.miningPos = null;
            this.miningFace = null;
            this.miningProgress = 0.0f;
        }
    }

    @Override
    public boolean dropItem(boolean entireStack) {
        return player.drop(entireStack);
    }

    @Override
    public void swapHands() {
        PlayerInventory inv = getBukkitPlayer().getInventory();
        org.bukkit.inventory.ItemStack main = inv.getItemInMainHand().clone();
        org.bukkit.inventory.ItemStack off = inv.getItemInOffHand().clone();
        inv.setItemInMainHand(off);
        inv.setItemInOffHand(main);
        player.swing(InteractionHand.MAIN_HAND);
    }

    @Override
    public void setHeldSlot(int slot) {
        int clamped = Math.max(0, Math.min(8, slot));
        getBukkitPlayer().getInventory().setHeldItemSlot(clamped);
    }

    @Override
    public void teleportTo(Location location) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        stopMining();
        if (player.isPassenger()) {
            player.stopRiding();
        }
        ServerLevel targetLevel = ((CraftWorld) location.getWorld()).getHandle();
        player.teleportTo(
            targetLevel,
            location.getX(),
            location.getY(),
            location.getZ(),
            Set.of(),
            location.getYaw(),
            location.getPitch(),
            true
        );
        if (player.connection != null) {
            player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        }
        setRotation(location.getYaw(), location.getPitch());
        if (player.connection != null) {
            player.connection.resetPosition();
        }
    }

    @Override
    public void applySkin(BotSkin skin) {
        Player bukkit = getBukkitPlayer();
        PlayerProfile profile = bukkit.getPlayerProfile();
        profile.removeProperty("textures");
        if (skin != null && skin.isValid()) {
            String sig = (skin.textureSignature() == null || skin.textureSignature().isBlank()) ? null : skin.textureSignature();
            profile.setProperty(new ProfileProperty("textures", skin.textureValue(), sig));
        }
        bukkit.setPlayerProfile(profile);
    }

    @Override
    public void disconnect(String reason) {
        stopMining();
        ServerPlayer active = server.getPlayerList().getPlayer(uuid);
        if (active != null && !active.hasDisconnected()) {
            server.getPlayerList().remove(active);
        } else if (!player.hasDisconnected() && server.getPlayerList().getPlayer(player.getUUID()) != null) {
            server.getPlayerList().remove(player);
        }
        fakeConnection.closeSilently();
    }

    private RayTraceResult rayTraceVisibleAttackTarget(Player bukkit) {
        World world = bukkit.getWorld();
        Location eye = bukkit.getEyeLocation();
        RayTraceResult blockHit = rayTraceTargetBlock(bukkit);
        double maxDist = blockHit != null
            ? eye.toVector().distance(blockHit.getHitPosition())
            : interactionReach;
        if (maxDist <= 0.1) {
            return null;
        }
        return world.rayTraceEntities(
            eye,
            eye.getDirection(),
            Math.min(interactionReach, maxDist),
            0.25,
            entity -> !entity.getUniqueId().equals(bukkit.getUniqueId())
                && entity instanceof Damageable
                && entity instanceof LivingEntity
                && !(entity instanceof ArmorStand)
        );
    }

    private RayTraceResult rayTraceVisibleEntity(Player bukkit) {
        World world = bukkit.getWorld();
        Location eye = bukkit.getEyeLocation();
        RayTraceResult blockHit = rayTraceTargetBlock(bukkit);
        double maxDist = blockHit != null
            ? eye.toVector().distance(blockHit.getHitPosition())
            : interactionReach;
        if (maxDist <= 0.1) {
            return null;
        }
        return world.rayTraceEntities(
            eye,
            eye.getDirection(),
            Math.min(interactionReach, maxDist),
            0.25,
            entity -> !entity.getUniqueId().equals(bukkit.getUniqueId())
        );
    }

    private RayTraceResult rayTraceTargetBlock(Player bukkit) {
        World world = bukkit.getWorld();
        Location eye = bukkit.getEyeLocation();
        return world.rayTraceBlocks(eye, eye.getDirection(), interactionReach, FluidCollisionMode.NEVER, true);
    }

    private static Direction toDirection(BlockFace face) {
        return switch (face) {
            case DOWN -> Direction.DOWN;
            case NORTH -> Direction.NORTH;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
            case EAST -> Direction.EAST;
            default -> Direction.UP;
        };
    }
}
