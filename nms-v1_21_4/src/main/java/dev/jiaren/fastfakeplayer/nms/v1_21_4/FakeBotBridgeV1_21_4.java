package dev.jiaren.fastfakeplayer.nms.v1_21_4;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.jiaren.fastfakeplayer.api.BotSkin;
import dev.jiaren.fastfakeplayer.api.NmsBotBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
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
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.RayTraceResult;

import java.util.Set;
import java.util.UUID;

public final class FakeBotBridgeV1_21_4 implements NmsBotBridge {
    private static final double INTERACT_REACH = 4.5;

    private final MinecraftServer server;
    private final ServerPlayer player;
    private final FakeConnectionV1_21_4 fakeConnection;

    private float moveForward;
    private float moveStrafe;

    private BlockPos miningPos;
    private Direction miningFace;
    private float miningProgress;
    private int actionSequence;

    public FakeBotBridgeV1_21_4(
        MinecraftServer server,
        ServerPlayer player,
        FakeConnectionV1_21_4 fakeConnection
    ) {
        this.server = server;
        this.player = player;
        this.fakeConnection = fakeConnection;
    }

    @Override
    public Player getBukkitPlayer() {
        return player.getBukkitEntity();
    }

    @Override
    public UUID getUniqueId() {
        return player.getUUID();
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
        player.serverLevel().getChunkSource().move(player);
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
            double speed = player.isSprinting() ? 0.28 : (player.isShiftKeyDown() ? 0.065 : 0.215);
            double yawRad = Math.toRadians(player.getYRot());
            double sin = Math.sin(yawRad);
            double cos = Math.cos(yawRad);

            double dx = (moveStrafe * cos - moveForward * sin);
            double dz = (moveForward * cos + moveStrafe * sin);
            double len = Math.hypot(dx, dz);
            if (len > 1.0e-4) {
                vx = (dx / len) * speed;
                vz = (dz / len) * speed;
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
            player.move(MoverType.SELF, step);
        }

        double drag = player.onGround() ? 0.546 : 0.91;
        double nextVx = Math.abs(vx * drag) < 0.003 ? 0.0 : vx * drag;
        double nextVz = Math.abs(vz * drag) < 0.003 ? 0.0 : vz * drag;
        double nextVy = player.onGround() && vy < 0.0 ? 0.0 : vy;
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
            player.setDeltaMovement(v.x, 0.04, v.z);
        }
    }

    @Override
    public boolean attack() {
        Player bukkit = getBukkitPlayer();
        RayTraceResult entityHit = rayTraceTargetEntity(bukkit);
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
        ServerLevel level = player.serverLevel();

        RayTraceResult entityHit = rayTraceTargetEntity(bukkit);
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
        ServerLevel level = player.serverLevel();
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
        ServerLevel level = player.serverLevel();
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
            if (player.isCreative()) {
                this.miningPos = null;
                this.miningFace = null;
                return true;
            }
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
        org.bukkit.inventory.ItemStack main = inv.getItemInMainHand();
        org.bukkit.inventory.ItemStack off = inv.getItemInOffHand();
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
            profile.setProperty(new ProfileProperty("textures", skin.textureValue(), skin.textureSignature()));
        }
        bukkit.setPlayerProfile(profile);
    }

    @Override
    public void disconnect(String reason) {
        stopMining();
        if (!player.hasDisconnected() && server.getPlayerList().getPlayer(player.getUUID()) != null) {
            server.getPlayerList().remove(player);
        }
        fakeConnection.closeSilently();
    }

    private RayTraceResult rayTraceTargetEntity(Player bukkit) {
        World world = bukkit.getWorld();
        Location eye = bukkit.getEyeLocation();
        return world.rayTraceEntities(
            eye,
            eye.getDirection(),
            INTERACT_REACH,
            0.25,
            entity -> !entity.getUniqueId().equals(bukkit.getUniqueId())
        );
    }

    private RayTraceResult rayTraceTargetBlock(Player bukkit) {
        World world = bukkit.getWorld();
        Location eye = bukkit.getEyeLocation();
        return world.rayTraceBlocks(eye, eye.getDirection(), INTERACT_REACH, FluidCollisionMode.NEVER, true);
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
