package sscextras.entities.player;

import java.util.function.Supplier;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import sscextras.events.drakes.DrakeFeralization;
import sscextras.events.drakes.DrakeSoulbinding;
import sscextras.entities.guardian.RuneboundGuardian;

public final class PlayerControl {
    public static final Identifier MOVEMENT = new Identifier("ssc-extras", "controlled_movement");
    public interface State {
        Runtime sscExtras$bodyControl();
        boolean sscExtras$controlFreeLook();
        void sscExtras$controlFreeLook(boolean value);
        boolean sscExtras$controlIndependentLook();
        void sscExtras$controlIndependentLook(boolean value);
    }
    public static final class Runtime { private Handle active; }
    public static final class Handle implements AutoCloseable {
        private final ServerPlayerEntity player;
        private final Identifier source;
        private final PlayerBrain brain;
        private int remaining;
        private final boolean timed;
        private boolean stopped;
        private Handle(ServerPlayerEntity player, Identifier source, PlayerBrain brain, int ticks) {
            this.player = player; this.source = source; this.brain = brain; remaining = ticks;
            timed = ticks > 0;
        }
        public Identifier source() { return source; }
        public PlayerBrain brain() { return brain; }
        public int remainingTicks() { return remaining; }
        public boolean active() { return !stopped && runtime(player).active == this; }
        @Override public void close() {
            if (!active()) return;
            stopped = true;
            runtime(player).active = null;
            try { brain.stop(); }
            finally {
                player.setJumping(false); player.setSprinting(false); player.setVelocity(Vec3d.ZERO);
                // Finish at the authoritative position before ordinary client movement resumes.
                if (!player.isDisconnected()) syncPosition(player);
                ((DrakeFeralization.State)player).sscExtras$feralControl(false);
                ((State)player).sscExtras$controlFreeLook(false);
                ((State)player).sscExtras$controlIndependentLook(false);
            }
        }
    }
    private PlayerControl() { }
    private static Runtime runtime(PlayerEntity player) { return ((State)player).sscExtras$bodyControl(); }
    public static boolean active(PlayerEntity player) { return ((DrakeFeralization.State)player).sscExtras$feralControl(); }
    public static boolean freeLook(PlayerEntity player) { return active(player) && ((State)player).sscExtras$controlFreeLook(); }
    public static boolean independentLook(PlayerEntity player) { return freeLook(player) && ((State)player).sscExtras$controlIndependentLook(); }
    public static Handle current(ServerPlayerEntity player) { return runtime(player).active; }
    public static void look(ServerPlayerEntity player, float yaw, float pitch) {
        var handle = current(player);
        if (handle == null || !handle.brain.freeLook() || handle.brain.independentLook() || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        player.setYaw(net.minecraft.util.math.MathHelper.wrapDegrees(yaw));
        player.setPitch(net.minecraft.util.math.MathHelper.clamp(pitch, -90, 90));
    }
    public static void syncPosition(ServerPlayerEntity player) {
        teleport(player, freeLook(player));
    }
    private static void teleport(ServerPlayerEntity player, boolean freeLook) {
        var flags = freeLook
                ? java.util.Set.of(net.minecraft.network.packet.s2c.play.PositionFlag.X_ROT, net.minecraft.network.packet.s2c.play.PositionFlag.Y_ROT)
                : java.util.Set.<net.minecraft.network.packet.s2c.play.PositionFlag>of();
        player.networkHandler.requestTeleport(player.getX(), player.getY(), player.getZ(), player.getYaw(), player.getPitch(), flags);
    }
    public static void syncMovement(ServerPlayerEntity player) { syncMovement(player, freeLook(player)); }
    /** Continuous server-owned movement; explicit placements still use syncPosition. */
    public static void syncMovement(ServerPlayerEntity player, boolean freeLook) {
        if (!net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, MOVEMENT)) {
            teleport(player, freeLook); return;
        }
        var buffer = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
        buffer.writeVarInt(player.getId());
        buffer.writeDouble(player.getX()).writeDouble(player.getY()).writeDouble(player.getZ());
        buffer.writeFloat(player.getYaw()).writeFloat(player.getPitch());
        buffer.writeBoolean(player.isOnGround()).writeBoolean(freeLook);
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, MOVEMENT, buffer);
    }
    public static boolean owns(ServerPlayerEntity player, Identifier source) {
        var handle = current(player); return handle != null && handle.source.equals(source);
    }
    public static boolean available(ServerPlayerEntity player) {
        if (!player.isAlive() || player.isSpectator() || player.isSleeping() || player.hasVehicle() || player.hasPassengers()
                || DrakeSoulbinding.ritualActive(player) || DrakeSoulbinding.restrained(player)
                || sscextras.entities.petrification.StatueBodies.locked(player)) return false;
        var guardian = RuneboundGuardian.state(player);
        return !guardian.detached && !guardian.deactivated && !guardian.protecting && guardian.ritualTicks == 0;
    }
    public static Handle tryStart(ServerPlayerEntity player, Identifier source, Supplier<? extends PlayerBrain> factory, int ticks) {
        if (ticks < 0) throw new IllegalArgumentException("Negative body-control duration");
        if (current(player) != null || !available(player)) return null;
        PlayerBrain brain = java.util.Objects.requireNonNull(factory.get());
        if (brain.world() != player.getWorld()) { brain.stop(); return null; }
        var handle = new Handle(player, source, brain, ticks);
        runtime(player).active = handle;
        player.clearActiveItem(); player.closeHandledScreen(); player.setSprinting(false); player.setSneaking(false);
        ((State)player).sscExtras$controlFreeLook(brain.freeLook());
        ((State)player).sscExtras$controlIndependentLook(brain.independentLook());
        ((DrakeFeralization.State)player).sscExtras$feralControl(true);
        return handle;
    }
    public static void stop(ServerPlayerEntity player, Identifier source) {
        var handle = current(player); if (handle != null && handle.source.equals(source)) handle.close();
    }
    public static void clear(ServerPlayerEntity player) {
        var handle = current(player); if (handle != null) handle.close();
        else {
            ((DrakeFeralization.State)player).sscExtras$feralControl(false);
            ((State)player).sscExtras$controlFreeLook(false);
            ((State)player).sscExtras$controlIndependentLook(false);
        }
    }
    public static void tick(ServerPlayerEntity player) {
        var handle = current(player);
        if (handle == null) return;
        if (!available(player) || handle.brain.world() != player.getWorld() || handle.timed && handle.remaining == 0) { handle.close(); return; }
        try { handle.brain.think(); }
        catch (RuntimeException | Error error) { handle.close(); throw error; }
        if (handle.remaining > 0) handle.remaining--;
    }
    public static Vec3d movement(PlayerEntity player) {
        if (player.getWorld().isClient || !active(player)) return Vec3d.ZERO;
        var handle = runtime(player).active;
        return handle == null ? Vec3d.ZERO : handle.brain.movement();
    }
}
