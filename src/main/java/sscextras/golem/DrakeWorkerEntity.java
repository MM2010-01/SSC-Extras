package sscextras.golem;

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
import sscextras.farm.FarmSite;

/** The farm's native Drake Golem resident, using the existing authored body and pedestal. */
public final class DrakeWorkerEntity extends PathAwareEntity {
    private static final TrackedData<Boolean> RESTING = DataTracker.registerData(DrakeWorkerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private FarmSite farm;
    private BlockPos home;
    public DrakeWorkerEntity(EntityType<? extends DrakeWorkerEntity> type, World world) {
        super(type, world); setPersistent(); setStepHeight(1); getNavigation().setCanSwim(true);
    }
    public static DefaultAttributeContainer.Builder attributes() {
        return createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 30)
                .add(EntityAttributes.GENERIC_ARMOR, 15).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, .23).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64);
    }
    @Override protected void initDataTracker() { super.initDataTracker(); dataTracker.startTracking(RESTING, false); }
    public boolean resting() { return dataTracker.get(RESTING); }
    public FarmSite farm() { return farm; }
    public void setFarm(FarmSite site, BlockPos pedestal, net.minecraft.block.BlockState state) {
        farm = site; home = pedestal.toImmutable();
        var at = state.isOf(DrakePedestal.BLOCK) ? DrakePedestal.position(home, state) : Vec3d.ofBottomCenter(home.up());
        float yaw = state.isOf(DrakePedestal.BLOCK) ? state.get(DrakePedestal.FACING).asRotation() : 0;
        refreshPositionAndAngles(at.x, at.y, at.z, yaw, 0); bodyYaw = headYaw = yaw;
        setCustomName(Text.translatable("entity.ssc-extras.drake_worker.designation", GolemDesignations.suffix(getRandom())));
    }
    @Override protected void initGoals() { goalSelector.add(0, new Routine()); }
    @Override public boolean canImmediatelyDespawn(double distance) { return false; }
    @Override public boolean isPushable() { return !resting(); }
    @Override public boolean damage(DamageSource source, float amount) {
        boolean damaged = super.damage(source, amount);
        if (damaged && farm != null && getWorld() instanceof ServerWorld server)
            sscextras.farm.FarmProtection.offence(server, source.getAttacker(), getBlockPos());
        return damaged;
    }
    @Override public void writeCustomDataToNbt(NbtCompound tag) {
        super.writeCustomDataToNbt(tag);
        if (farm != null) tag.putLong("FarmOrigin", farm.origin().asLong());
        if (home != null) tag.putLong("FarmHome", home.asLong());
        tag.putBoolean("FarmResting", resting());
    }
    @Override public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        farm = tag.contains("FarmOrigin") ? new FarmSite(BlockPos.fromLong(tag.getLong("FarmOrigin"))) : null;
        home = tag.contains("FarmHome") ? BlockPos.fromLong(tag.getLong("FarmHome")) : null;
        dataTracker.set(RESTING, tag.getBoolean("FarmResting"));
    }
    private final class Routine extends Goal {
        private int nextRoute;
        Routine() { setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP)); }
        @Override public boolean canStart() { return farm != null && home != null && !hasVehicle(); }
        @Override public boolean shouldRunEveryTick() { return true; }
        @Override public void stop() { getNavigation().stop(); dataTracker.set(RESTING, false); }
        @Override public void tick() {
            if (nextRoute > 0) nextRoute--;
            boolean returnHome = !getWorld().isDay() || squaredDistanceTo(Vec3d.ofCenter(home)) > 32 * 32;
            if (returnHome && DrakePedestal.intact(getWorld(), home)) {
                Vec3d destination = DrakePedestal.position(home, getWorld().getBlockState(home));
                // Native paths finish at block centers; the authored rest anchor is offset within that block.
                if (squaredDistanceTo(destination) < 1 && DrakePedestal.restPosition(DrakeWorkerEntity.this, home) != null
                        && getWorld().isSpaceEmpty(DrakeWorkerEntity.this, getBoundingBox().stretch(destination.subtract(getPos())))) {
                    getNavigation().stop(); setPosition(destination); setVelocity(Vec3d.ZERO); dataTracker.set(RESTING, true);
                    float yaw = getWorld().getBlockState(home).get(DrakePedestal.FACING).asRotation();
                    setYaw(yaw); bodyYaw = headYaw = yaw; return;
                }
                dataTracker.set(RESTING, false);
                if (nextRoute == 0) { getNavigation().startMovingTo(destination.x, destination.y, destination.z, .75); nextRoute = 30; }
                return;
            }
            dataTracker.set(RESTING, false);
            if (nextRoute == 0 && getNavigation().isIdle()) {
                var at = farm.origin().add(40 + getRandom().nextInt(23), 3, 27 + getRandom().nextInt(10));
                getNavigation().startMovingTo(at.getX() + .5, at.getY(), at.getZ() + .5, .6);
                nextRoute = 80 + getRandom().nextInt(100);
            }
        }
    }
}
