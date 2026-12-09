package dev.jiaren.fastfakeplayer.api;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;

public interface NmsBotBridge {
    Player getBukkitPlayer();

    UUID getUniqueId();

    String getName();

    boolean isConnected();

    void setInteractionReach(double reach);

    void resetFreshPlayerState();

    boolean respawn();

    void tick();

    void setMoveInput(float forward, float strafe);

    void setRotation(float yaw, float pitch);

    void setSneaking(boolean sneaking);

    void setSprinting(boolean sprinting);

    void jump();

    boolean attack();

    boolean attack(boolean respectCooldown);

    boolean useItemOrInteract();

    boolean useMainHandItem();

    boolean isUsingItem();

    void stopUsingItem();

    boolean tickMineBlock();

    void stopMining();

    boolean dropItem(boolean entireStack);

    void swapHands();

    void setHeldSlot(int slot);

    void teleportTo(Location location);

    void applySkin(BotSkin skin);

    void disconnect(String reason);
}
