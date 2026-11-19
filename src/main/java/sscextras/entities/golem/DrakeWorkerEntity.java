package sscextras.entities.golem;

import java.util.EnumSet;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import sscextras.structures.farm.FarmSite;
import sscextras.blocks.pedestal.DrakePedestal;

/** The farm's native Drake Golem resident, using the existing authored body and pedestal. */
public final class DrakeWorkerEntity extends PathAwareEntity {
    private static final TrackedData<Boolean> RESTING = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> POWERED = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> EYELESS = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> COMMAND = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private FarmSite farm;
    private BlockPos home;
    private double energy = DrakeGolemBody.ENERGY_CAPACITY;
    private Vec3d previousPosition;
    public DrakeWorkerEntity(EntityType<? extends DrakeWorkerEntity> type, World world) {
        super(type, world); setPersistent(); setStepHeight(1); getNavigation().setCanSwim(true);
    }
    public static DefaultAttributeContainer.Builder attributes() {
        return createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 30)
                .add(EntityAttributes.GENERIC_ARMOR, 15).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, .23).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 256);
    }
    @Override protected void initDataTracker() {
        super.initDataTracker(); dataTracker.startTracking(RESTING, false); dataTracker.startTracking(POWERED, true);
        dataTracker.startTracking(EYELESS, false); dataTracker.startTracking(COMMAND, false);
    }
    public boolean resting() { return dataTracker.get(RESTING); }
    public boolean powered() { return dataTracker.get(POWERED); }
    public boolean eyeless() { return dataTracker.get(EYELESS); }
    public void eyeless(boolean value) { if (!getWorld().isClient) dataTracker.set(EYELESS, value); }
    public boolean commandCollar() { return dataTracker.get(COMMAND); }
    public void commandCollar(boolean value) { if (!getWorld().isClient) dataTracker.set(COMMAND, value); }
    public double energy() { return energy; }
    public void spendEnergy(double amount) {
        if (!getWorld().isClient && Double.isFinite(amount) && amount > 0) energy = Math.max(0, energy - amount);
    }
    public void wakeFromPedestal() { if (!getWorld().isClient && energy >= 2) dataTracker.set(RESTING, false); }
    public void stopWorkRoute() {
        getNavigation().stop(); getMoveControl().moveTo(getX(), getY(), getZ(), 0); setMovementSpeed(0);
    }
    public void walkTo(Vec3d target, boolean straight) {
        if (getWorld().isClient || resting() || energy <= 0) return;
        if (straight) { getNavigation().stop(); getMoveControl().moveTo(target.x, target.y, target.z, .85); }
        else if (age % 10 == 0 || getNavigation().isIdle()) getNavigation().startMovingTo(target.x, target.y, target.z, .85);
    }
    public boolean restOnPedestal() {
        if (getWorld().isClient || home == null) return false;
        var at = DrakePedestal.restPosition(this, home); if (at == null) return false;
        if (!getWorld().isSpaceEmpty(this, getBoundingBox().stretch(at.subtract(getPos())))) return false;
        stopWorkRoute(); setPosition(at); setVelocity(Vec3d.ZERO); dataTracker.set(RESTING, true);
        float yaw = getWorld().getBlockState(home).get(DrakePedestal.FACING).asRotation(); setYaw(yaw); bodyYaw = headYaw = yaw; return true;
    }
    public FarmSite farm() { return farm; }
    public void setFarm(FarmSite site, BlockPos pedestal, net.minecraft.block.BlockState state) {
        farm = site; home = pedestal.toImmutable();
        var at = DrakePedestal.isPedestal(state) ? DrakePedestal.position(home, state) : Vec3d.ofBottomCenter(home.up());
        float yaw = DrakePedestal.isPedestal(state) ? state.get(DrakePedestal.FACING).asRotation() : 0;
        refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0); bodyYaw = headYaw = yaw;
        setCustomName(Text.translatable("entity.ssc-extras.drake_worker.designation", GolemDesignations.suffix(getRandom())));
    }
    @Override protected void initGoals() { goalSelector.add(0, new Routine()); }
    @Override protected void mobTick() {
        super.mobTick();
        if (resting() && (home == null || !getWorld().isChunkLoaded(home) || !DrakePedestal.intact(getWorld(), home))) dataTracker.set(RESTING, false);
        double distance = previousPosition == null ? 0 : getPos().subtract(previousPosition).horizontalLength();
        if (resting()) energy = Math.min(DrakeGolemBody.ENERGY_CAPACITY, energy + sscextras.entities.guardian.GuardianEnergy.PEDESTAL_RECHARGE);
        else spendEnergy(sscextras.entities.guardian.GuardianEnergy.activity(3, distance <= 4 ? distance : 0, false, false));
        previousPosition = getPos(); dataTracker.set(POWERED, energy > 0);
        if (!powered()) stopWorkRoute();
    }
    @Override public boolean canImmediatelyDespawn(double distance) { return false; }
    @Override public boolean isPushable() { return !resting(); }
    @Override public boolean damage(DamageSource source, float amount) {
        boolean damaged = super.damage(source, amount);
        if (damaged && farm != null && getWorld() instanceof ServerWorld server)
            sscextras.events.farm.FarmProtection.offence(server, source.getAttacker(), getBlockPos());
        return damaged;
    }
    @Override public void writeCustomDataToNbt(NbtCompound tag) {
        super.writeCustomDataToNbt(tag);
        if (farm != null) tag.putLong("FarmOrigin", farm.origin().asLong());
        if (home != null) tag.putLong("FarmHome", home.asLong());
        tag.putBoolean("FarmResting", resting());
        tag.putDouble("RuneEnergy", energy);
    }
    @Override public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        farm = tag.contains("FarmOrigin") ? new FarmSite(BlockPos.fromLong(tag.getLong("FarmOrigin"))) : null;
        home = tag.contains("FarmHome") ? BlockPos.fromLong(tag.getLong("FarmHome")) : null;
        dataTracker.set(RESTING, tag.getBoolean("FarmResting"));
        energy = tag.contains("RuneEnergy") ? sscextras.entities.guardian.GuardianEnergy.clamp(tag.getDouble("RuneEnergy"), DrakeGolemBody.ENERGY_CAPACITY) : DrakeGolemBody.ENERGY_CAPACITY;
        dataTracker.set(POWERED, energy > 0); previousPosition = null;
    }
    private final class Routine extends Goal {
        Routine() { setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP)); }
        @Override public boolean canStart() { return farm != null && home != null && !hasVehicle(); }
        @Override public boolean shouldRunEveryTick() { return true; }
        @Override public void stop() { stopWorkRoute(); sscextras.events.farm.FarmLabor.interrupt(DrakeWorkerEntity.this); }
        @Override public void tick() {
            sscextras.events.farm.FarmLabor.tick(DrakeWorkerEntity.this);
        }
    }
}
