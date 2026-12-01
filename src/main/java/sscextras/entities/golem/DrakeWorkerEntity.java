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
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import sscextras.structures.farm.FarmSite;
import sscextras.blocks.pedestal.DrakePedestal;

/** The farm's native Drake Golem resident, using the existing authored body and pedestal. */
public final class DrakeWorkerEntity extends AbstractGolemEntity {
    private static final TrackedData<Boolean> RESTING = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> EYELESS = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> COMMAND = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> WEATHERED = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private FarmSite farm;
    private BlockPos home;
    private Vec3d previousPosition;
    public DrakeWorkerEntity(EntityType<? extends DrakeWorkerEntity> type, World world) {
        this(type, world, true);
    }
    DrakeWorkerEntity(EntityType<? extends DrakeWorkerEntity> type, World world, boolean startsWithCore) {
        super(type, world, startsWithCore); setPersistent(); setStepHeight(1); getNavigation().setCanSwim(true);
        restoreEnergy(DrakeGolemBody.ENERGY_CAPACITY);
    }
    public static DefaultAttributeContainer.Builder attributes() {
        return createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 30)
                .add(EntityAttributes.GENERIC_ARMOR, 15).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, .23).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 256);
    }
    @Override protected void initDataTracker() {
        super.initDataTracker(); dataTracker.startTracking(RESTING, false);
        dataTracker.startTracking(EYELESS, false); dataTracker.startTracking(COMMAND, false);
        dataTracker.startTracking(WEATHERED, false);
    }
    public boolean weathered() { return dataTracker.get(WEATHERED); }
    void weathered(boolean value) { dataTracker.set(WEATHERED, value); }
    @Override public net.minecraft.item.ItemStack getPickBlockStack() {
        return sscextras.items.golem.DrakeGolemSpawnEgg.variant(!corePresent(), weathered()).getDefaultStack();
    }
    public boolean resting() { return dataTracker.get(RESTING); }
    public boolean powered() { return corePresent() && energy() > 0; }
    public boolean eyeless() { return dataTracker.get(EYELESS); }
    public void eyeless(boolean value) { if (!getWorld().isClient) dataTracker.set(EYELESS, value); }
    public boolean commandCollar() { return dataTracker.get(COMMAND); }
    public void commandCollar(boolean value) { if (!getWorld().isClient) dataTracker.set(COMMAND, value); }
    @Override protected double reserveCapacity() { return DrakeGolemBody.ENERGY_CAPACITY; }
    @Override protected String residentRole() { return sscextras.items.golem.GolemCoreItem.WORKER_NAME; }
    @Override protected sscextras.entities.guardian.GuardianShellEntity playerVessel(ServerWorld world) {
        return sscextras.entities.guardian.GuardianShellEntity.fromWorker(world, this);
    }
    public void wakeFromPedestal() { if (!getWorld().isClient && corePresent() && energy >= 2) dataTracker.set(RESTING, false); }
    @Override protected void onCapturedCoreInstalled() { super.onCapturedCoreInstalled(); wakeFromPedestal(); }
    public void stopWorkRoute() {
        getNavigation().stop(); getMoveControl().moveTo(getX(), getY(), getZ(), 0); setMovementSpeed(0);
    }
    public void walkTo(Vec3d target, boolean straight) {
        if (getWorld().isClient || !corePresent() || resting() || energy <= 0) return;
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
    public void leaveFarm() {
        farm = null; home = null; commandCollar(false); dataTracker.set(RESTING, false); stopWorkRoute();
    }
    public void setFarm(FarmSite site, BlockPos pedestal, net.minecraft.block.BlockState state) {
        farm = site; home = pedestal.toImmutable();
        DrakePedestal.positionNewBody(this, home, state);
        nameResident(false);
    }
    @Override protected void onCoreRemoved(ServerPlayerEntity actor) {
        setCustomName(null);
        sscextras.events.farm.FarmLabor.interrupt(this);
        stopWorkRoute();
        if (farm != null) sscextras.events.farm.FarmProtection.offence(actor, farm);
    }
    @Override protected void initGoals() { goalSelector.add(0, new Routine()); }
    @Override protected void mobTick() {
        super.mobTick();
        if (resting() && (home == null || !getWorld().isChunkLoaded(home) || !DrakePedestal.intact(getWorld(), home))) dataTracker.set(RESTING, false);
        double distance = previousPosition == null ? 0 : getPos().subtract(previousPosition).horizontalLength();
        if (resting()) chargeEnergy(sscextras.entities.guardian.GuardianEnergy.PEDESTAL_RECHARGE);
        else if (corePresent()) spendEnergy(sscextras.entities.guardian.GuardianEnergy.activity(3, distance <= 4 ? distance : 0, false, false));
        previousPosition = getPos();
        if (!powered()) stopWorkRoute();
    }
    @Override public boolean canImmediatelyDespawn(double distance) { return false; }
    @Override public boolean isPushable() { return corePresent() && !resting(); }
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
        tag.putBoolean("Weathered", weathered());
        tag.putDouble("RuneEnergy", energy);
    }
    @Override public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        farm = tag.contains("FarmOrigin") ? new FarmSite(BlockPos.fromLong(tag.getLong("FarmOrigin"))) : null;
        home = tag.contains("FarmHome") ? BlockPos.fromLong(tag.getLong("FarmHome")) : null;
        dataTracker.set(RESTING, tag.getBoolean("FarmResting"));
        weathered(tag.getBoolean("Weathered"));
        restoreEnergy(tag.contains("RuneEnergy") ? tag.getDouble("RuneEnergy") : DrakeGolemBody.ENERGY_CAPACITY);
        previousPosition = null;
    }
    private final class Routine extends Goal {
        Routine() { setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP)); }
        @Override public boolean canStart() { return hasResidentAi() && farm != null && home != null && !hasVehicle(); }
        @Override public boolean shouldRunEveryTick() { return true; }
        @Override public void stop() { stopWorkRoute(); sscextras.events.farm.FarmLabor.interrupt(DrakeWorkerEntity.this); }
        @Override public void tick() {
            sscextras.events.farm.FarmLabor.tick(DrakeWorkerEntity.this);
        }
    }
}
