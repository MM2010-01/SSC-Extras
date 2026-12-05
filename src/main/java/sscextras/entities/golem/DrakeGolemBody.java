package sscextras.entities.golem;

import io.github.apace100.apoli.component.PowerHolderComponent;
import io.github.apace100.apoli.power.Power;
import io.github.apace100.apoli.power.PowerType;
import io.github.apace100.apoli.power.factory.PowerFactory;
import io.github.apace100.calio.data.SerializableData;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import sscextras.events.farm.FarmProtection;
import sscextras.entities.player.Announce;
import sscextras.entities.player.AuthoredFormDimensions;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianSleep;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.blocks.pedestal.DrakePedestal;

/** Apoli owns appearance/rest pose; the shared golem component owns the reserve and physical core. */
public final class DrakeGolemBody extends Power {
    public static final double ENERGY_CAPACITY = 100;
    public static final float WIDTH = 1.14f, HEIGHT = 1.97f, EYE_HEIGHT = 1.67f;
    private Double legacyEnergy;
    final FarmProtection.ChargingAccess charging = new FarmProtection.ChargingAccess();
    private boolean weathered, runesOff, coreAbsent, manualStatue, pedestalRest, eyeless;
    public DrakeGolemBody(PowerType<?> type, LivingEntity entity) { super(type, entity); }
    public static DrakeGolemBody get(PlayerEntity player) {
        return PowerHolderComponent.getPowers(player, DrakeGolemBody.class).stream().findFirst().orElse(null);
    }
    public boolean weathered() { return weathered; }
    public boolean eyeless() { return eyeless; }
    /** Sight belongs to the living, occupied vessel. The seal itself stays on the body during extraction. */
    public static boolean sealedSight(PlayerEntity player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return false;
        var body = get(player);
        return body != null && body.eyeless() && !RuneboundGuardian.state(player).detached;
    }
    public void eyeless(boolean value) {
        if (entity.getWorld().isClient || eyeless == value) return;
        eyeless = value; sync();
    }
    public double energy() {
        var golem = Golem.of(entity);
        return golem == null ? 0 : golem.energy();
    }
    public boolean charge(double amount) {
        var golem = Golem.of(entity);
        return entity instanceof ServerPlayerEntity player && DrakeGolem.is(player) && golem != null && golem.chargeEnergy(amount);
    }
    /** Import pre-shared-state saves once, after CCA and Apoli have both restored their data. */
    public void migrateEnergy() {
        if (legacyEnergy == null || !(entity instanceof net.minecraft.server.network.ServerPlayerEntity player)) return;
        var state = RuneboundGuardian.state(player); state.energy = legacyEnergy; legacyEnergy = null; state.sync();
    }
    private void sync() { PowerHolderComponent.syncPower(entity, getType()); }
    public boolean canPowerOn() { return !manualStatue && !runesOff && !coreAbsent; }
    public boolean statue() { return !canPowerOn() || entity instanceof PlayerEntity player && RuneboundGuardian.state(player).deactivated; }
    public boolean resting() { return pedestalRest && manualStatue; }
    public boolean runesOn() { return !statue() && !entity.isInPose(net.minecraft.entity.EntityPose.SLEEPING); }
    private boolean canRest(net.minecraft.server.network.ServerPlayerEntity player) {
        return player.isAlive() && !player.isSpectator() && (!player.isSleeping() || resting()) && !player.hasVehicle() && !player.hasPassengers()
                && !sscextras.items.statue.StatueCrates.packed(player) && !sscextras.events.drakes.DrakeFeralization.controlled(player);
    }
    private void manualStatue(net.minecraft.server.network.ServerPlayerEntity player, boolean enabled, boolean resting) {
        manualStatue = enabled; pedestalRest = enabled && resting;
        player.clearActiveItem(); player.closeHandledScreen();
        if (pedestalRest) GuardianSleep.tick(player);
        // Publish the selected pose before issuing the shared frozen-pose capture token.
        sync();
        sscextras.entities.petrification.Petrification.state(player).updateLock();
    }
    public boolean toggleStatue() {
        if (!(entity instanceof ServerPlayerEntity player) || !canRest(player)) return false;
        // Already occupied saves can still have the empty vessel's rune shutdown.
        boolean waking = manualStatue || runesOff && corePresent();
        if (!waking && !player.isOnGround()) return false;
        if (!waking && !statue()) {
            var pedestal = DrakePedestal.beneath(player);
            if (pedestal != null) return restOnPedestal(pedestal);
        }
        if (waking) runesOff = false;
        if (resting()) GuardianSleep.wake(player);
        else manualStatue(player, !waking, false);
        player.sendMessage(net.minecraft.text.Text.translatable("message.ssc-extras.golem." + (statue() ? "statue_on" : "statue_off")), true);
        return true;
    }
    /** The sleep callback can arrive before Minecraft clears its sleeping position. */
    public void finishPedestalRest() {
        if (resting() && entity instanceof ServerPlayerEntity player) manualStatue(player, false, false);
    }
    public boolean restOnPedestal(BlockPos corner) { return restOnPedestal(corner, false); }
    public boolean restOnPedestal(BlockPos corner, boolean reportObstruction) {
        if (!(entity instanceof ServerPlayerEntity player)) return false;
        var position = DrakeGolem.is(player) && canRest(player) && !statue() ? DrakePedestal.restPosition(player, corner) : null;
        if (position == null) {
            if (reportObstruction) player.sendMessage(net.minecraft.text.Text.translatable("message.ssc-extras.drake_pedestal.blocked"), true);
            return false;
        }
        if (!charging.allow(player, corner)) return false;
        float yaw = player.getWorld().getBlockState(corner).get(DrakePedestal.FACING).asRotation();
        DrakePedestal.align(player, position, yaw);
        player.networkHandler.requestTeleport(position.x, position.y, position.z, yaw, 0);
        player.setSprinting(false);
        manualStatue(player, true, true);
        GuardianCores.rememberDrakePedestal(player, corner);
        Announce.status(player, Announce.readable(Text.translatable("message.ssc-extras.drake_pedestal.rest")));
        return true;
    }
    public boolean corePresent() {
        var golem = Golem.of(entity);
        return !coreAbsent && golem != null && golem.corePresent();
    }
    public void appearance(boolean weathered, boolean runesOn, boolean corePresent) {
        if (entity.getWorld().isClient) return;
        this.weathered = weathered; runesOff = corePresent && !runesOn; coreAbsent = !corePresent;
        sscextras.entities.petrification.Petrification.state(entity).updateLock();
        PowerHolderComponent.syncPower(entity, getType());
    }
    public void resize() { AuthoredFormDimensions.apply(entity, WIDTH, HEIGHT, EYE_HEIGHT); }
    @Override public void onAdded() {
        if (entity instanceof PlayerEntity player) GuardianCores.setSlotEnabled(player, true);
        resize();
    }
    @Override public void onRespawn() {
        if (pedestalRest) { pedestalRest = false; manualStatue = false; }
        onAdded();
    }
    @Override public void onRemoved() {
        if (pedestalRest && entity.isSleeping()) entity.wakeUp();
        AuthoredFormDimensions.reset(entity);
    }
    @Override public NbtElement toTag() {
        var tag = new NbtCompound(); tag.putBoolean("Weathered", weathered);
        // Retain the legacy field as a compatibility snapshot, never as a second reserve owner.
        tag.putDouble("RuneEnergy", legacyEnergy == null ? energy() : legacyEnergy);
        tag.putBoolean("SharedEnergy", legacyEnergy == null);
        tag.putBoolean("PedestalRest", resting());
        tag.putBoolean("Eyeless", eyeless);
        tag.putBoolean("RunesOff", runesOff); tag.putBoolean("CoreAbsent", coreAbsent); tag.putBoolean("StatueMode", manualStatue); return tag;
    }
    @Override public void fromTag(NbtElement value) {
        if (value instanceof NbtCompound tag) {
            double saved = tag.contains("RuneEnergy") ? tag.getDouble("RuneEnergy") : ENERGY_CAPACITY;
            legacyEnergy = !tag.getBoolean("SharedEnergy")
                    ? Double.isFinite(saved) ? net.minecraft.util.math.MathHelper.clamp(saved, 0, ENERGY_CAPACITY) : ENERGY_CAPACITY : null;
            weathered = tag.getBoolean("Weathered"); runesOff = tag.getBoolean("RunesOff"); coreAbsent = tag.getBoolean("CoreAbsent");
            eyeless = tag.getBoolean("Eyeless");
            manualStatue = tag.getBoolean("StatueMode");
            pedestalRest = manualStatue && tag.getBoolean("PedestalRest");
        }
    }
    public static PowerFactory<DrakeGolemBody> factory() {
        return new PowerFactory<>(DrakeGolem.id("drake_golem_body"), new SerializableData(), data -> DrakeGolemBody::new);
    }
}
