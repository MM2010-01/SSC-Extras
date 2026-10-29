package sscextras.golem;

import io.github.apace100.apoli.component.PowerHolderComponent;
import io.github.apace100.apoli.power.Power;
import io.github.apace100.apoli.power.PowerType;
import io.github.apace100.apoli.power.factory.PowerFactory;
import io.github.apace100.calio.data.SerializableData;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import sscextras.player.AuthoredFormDimensions;

/** Apoli owns persistence and tracking synchronization for this form's appearance and reserve. */
public final class DrakeGolemBody extends Power {
    public static final double ENERGY_CAPACITY = 100;
    private double energy = ENERGY_CAPACITY;
    private boolean weathered, runesOff, coreAbsent, manualStatue, pedestalRest, pedestalChargeDirty;
    public DrakeGolemBody(PowerType<?> type, LivingEntity entity) { super(type, entity); setTicking(); }
    public static DrakeGolemBody get(PlayerEntity player) {
        return PowerHolderComponent.getPowers(player, DrakeGolemBody.class).stream().findFirst().orElse(null);
    }
    public boolean weathered() { return weathered; }
    public double energy() { return energy; }
    public boolean charge(double amount) {
        if (!addEnergy(amount)) return false;
        sync(); return true;
    }
    private boolean addEnergy(double amount) {
        if (entity.getWorld().isClient || !Double.isFinite(amount) || amount <= 0) return false;
        double next = Math.min(ENERGY_CAPACITY, energy + amount);
        if (next == energy) return false;
        energy = next; return true;
    }
    private void sync() { pedestalChargeDirty = false; PowerHolderComponent.syncPower(entity, getType()); }
    public boolean statue() { return manualStatue || runesOff || coreAbsent; }
    public boolean resting() { return pedestalRest && manualStatue; }
    public boolean runesOn() { return !statue() && !entity.isInPose(net.minecraft.entity.EntityPose.SLEEPING); }
    private boolean canRest(net.minecraft.server.network.ServerPlayerEntity player) {
        return player.isAlive() && !player.isSpectator() && !player.isSleeping() && !player.hasVehicle() && !player.hasPassengers()
                && !sscextras.statue.StatueCrates.packed(player) && !sscextras.drake.DrakeFeralization.controlled(player);
    }
    private void manualStatue(net.minecraft.server.network.ServerPlayerEntity player, boolean enabled, boolean resting) {
        manualStatue = enabled; pedestalRest = enabled && resting;
        player.clearActiveItem(); player.closeHandledScreen();
        // Publish the selected pose before issuing the shared frozen-pose capture token.
        sync();
        sscextras.petrification.Petrification.state(player).updateLock();
    }
    public boolean toggleStatue() {
        if (!(entity instanceof net.minecraft.server.network.ServerPlayerEntity player) || !canRest(player)
                || !manualStatue && !player.isOnGround()) return false;
        if (!manualStatue && !statue()) {
            var pedestal = DrakePedestal.beneath(player);
            if (pedestal != null) return restOnPedestal(pedestal);
        }
        manualStatue(player, !manualStatue, false);
        player.sendMessage(net.minecraft.text.Text.translatable("message.ssc-extras.golem." + (statue() ? "statue_on" : "statue_off")), true);
        return true;
    }
    public boolean restOnPedestal(net.minecraft.util.math.BlockPos corner) {
        if (!(entity instanceof net.minecraft.server.network.ServerPlayerEntity player) || !DrakeGolem.is(player)
                || !canRest(player) || statue()) return false;
        var position = DrakePedestal.restPosition(player, corner);
        if (position == null) return false;
        float yaw = player.getWorld().getBlockState(corner).get(DrakePedestal.FACING).asRotation();
        player.networkHandler.requestTeleport(position.x, position.y, position.z, yaw, 0);
        player.bodyYaw = player.prevBodyYaw = player.headYaw = player.prevHeadYaw = yaw;
        player.setVelocity(net.minecraft.util.math.Vec3d.ZERO); player.setOnGround(true); player.setSprinting(false);
        manualStatue(player, true, true);
        player.sendMessage(net.minecraft.text.Text.translatable("message.ssc-extras.drake_pedestal.rest"), true);
        return true;
    }
    public boolean corePresent() { return !coreAbsent; }
    public void appearance(boolean weathered, boolean runesOn, boolean corePresent) {
        if (entity.getWorld().isClient) return;
        this.weathered = weathered; runesOff = !runesOn || !corePresent; coreAbsent = !corePresent;
        sscextras.petrification.Petrification.state(entity).updateLock();
        PowerHolderComponent.syncPower(entity, getType());
    }
    public void resize() { AuthoredFormDimensions.apply(entity, 1.14f, 1.97f, 1.67f); }
    @Override public void tick() {
        if (!(entity instanceof net.minecraft.server.network.ServerPlayerEntity player)) return;
        boolean charging = player.isAlive() && !player.isCreative() && !player.isSpectator() && !player.hasVehicle()
                && statue() && !sscextras.statue.StatueCrates.packed(player) && DrakePedestal.standing(player);
        if (charging) pedestalChargeDirty |= addEnergy(DrakePedestal.RECHARGE_PER_TICK);
        if (pedestalChargeDirty && (!charging || player.age % 20 == 0 || energy == ENERGY_CAPACITY)) sync();
        if (!statue()) sscextras.drake.EarthenDrake.eatHeldMeat(player);
    }
    @Override public void onAdded() { resize(); }
    @Override public void onRespawn() {
        if (pedestalRest) { pedestalRest = false; manualStatue = false; }
        resize();
    }
    @Override public void onRemoved() { AuthoredFormDimensions.reset(entity); }
    @Override public NbtElement toTag() {
        var tag = new NbtCompound(); tag.putBoolean("Weathered", weathered);
        tag.putDouble("RuneEnergy", energy);
        tag.putBoolean("PedestalRest", resting());
        tag.putBoolean("RunesOff", runesOff); tag.putBoolean("CoreAbsent", coreAbsent); tag.putBoolean("StatueMode", manualStatue); return tag;
    }
    @Override public void fromTag(NbtElement value) {
        if (value instanceof NbtCompound tag) {
            double saved = tag.contains("RuneEnergy") ? tag.getDouble("RuneEnergy") : ENERGY_CAPACITY;
            energy = Double.isFinite(saved) ? net.minecraft.util.math.MathHelper.clamp(saved, 0, ENERGY_CAPACITY) : ENERGY_CAPACITY;
            weathered = tag.getBoolean("Weathered"); runesOff = tag.getBoolean("RunesOff"); coreAbsent = tag.getBoolean("CoreAbsent");
            manualStatue = tag.getBoolean("StatueMode");
            pedestalRest = manualStatue && tag.getBoolean("PedestalRest");
        }
    }
    public static PowerFactory<DrakeGolemBody> factory() {
        return new PowerFactory<>(DrakeGolem.id("drake_golem_body"), new SerializableData(), data -> DrakeGolemBody::new);
    }
}
