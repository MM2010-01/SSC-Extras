package sscextras.entities.golem;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.GuardianEnergy;
import sscextras.items.golem.GolemCoreItem;

/** NPC implementation of the shared golem contract. The entity owns its socket and reserve. */
public abstract class AbstractGolemEntity extends PathAwareEntity implements Golem {
    private static final TrackedData<Boolean> CORE_PRESENT = DataTracker.registerData(AbstractGolemEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Float> RESERVE = DataTracker.registerData(AbstractGolemEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private static final TrackedData<Float> CAPACITY = DataTracker.registerData(AbstractGolemEntity.class, TrackedDataHandlerRegistry.FLOAT);
    private final boolean startsWithCore;
    public ItemStack core = ItemStack.EMPTY;
    protected double energy;

    protected AbstractGolemEntity(EntityType<? extends AbstractGolemEntity> type, World world, boolean startsWithCore) {
        super(type, world);
        this.startsWithCore = startsWithCore;
        if (startsWithCore && !world.isClient) { core = newResidentCore(); syncCore(); }
    }

    @Override protected void initDataTracker() {
        super.initDataTracker();
        dataTracker.startTracking(CORE_PRESENT, false);
        dataTracker.startTracking(RESERVE, 0f);
        dataTracker.startTracking(CAPACITY, 0f);
    }

    @Override public final boolean hasCoreSocket() { return true; }
    @Override public final boolean corePresent() { return getWorld().isClient ? dataTracker.get(CORE_PRESENT) : !core.isEmpty(); }
    @Override public final ItemStack installedCore() { return core; }
    protected final void syncCore() { dataTracker.set(CORE_PRESENT, !core.isEmpty()); }
    protected final ItemStack newResidentCore() { return GolemCoreItem.resident(getType(), getName()); }
    protected boolean socketAccessible() { return true; }
    protected boolean acceptsResidentCore() { return true; }
    protected ItemStack coreForDrop() { return core; }
    protected void onCoreRemoved(ServerPlayerEntity actor) { }
    protected void onResidentCoreInstalled() { }

    @Override public final boolean canChiselCore() { return !getWorld().isClient && isAlive() && socketAccessible() && corePresent(); }

    @Override public final boolean chiselCore(ServerPlayerEntity actor) {
        if (actor.getWorld() != getWorld() || !canChiselCore() || !dropCore(getHeight() * .5f)) return false;
        onCoreRemoved(actor);
        return true;
    }

    private boolean dropCore(float height) {
        if (core.isEmpty()) return false;
        var drop = dropStack(coreForDrop(), height);
        if (drop == null) return false;
        core = ItemStack.EMPTY;
        syncCore();
        GuardianCores.observe(drop);
        return true;
    }

    @Override public boolean insertCore(ItemStack held) {
        if (getWorld().isClient || !isAlive() || !socketAccessible() || corePresent() || !acceptsResidentCore()) return false;
        var name = GolemCoreItem.residentName(held, getType());
        if (name == null) return false;
        core = held.split(1);
        setCustomName(name);
        syncCore();
        onResidentCoreInstalled();
        return true;
    }

    @Override protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        var held = player.getStackInHand(hand);
        if (!corePresent() && socketAccessible() && GolemCoreItem.residentName(held, getType()) != null) {
            if (!acceptsResidentCore()) return ActionResult.FAIL;
            if (getWorld().isClient) return ActionResult.SUCCESS;
            return insertCore(held) ? ActionResult.CONSUME : ActionResult.FAIL;
        }
        return super.interactMob(player, hand);
    }

    @Override public void onDeath(DamageSource source) {
        if (!getWorld().isClient) dropCore(0);
        super.onDeath(source);
    }

    protected abstract double reserveCapacity();
    @Override public final double energyCapacity() { return getWorld().isClient ? dataTracker.get(CAPACITY) : reserveCapacity(); }
    @Override public final double energy() { return getWorld().isClient ? dataTracker.get(RESERVE) : energy; }
    protected final void syncEnergy() {
        dataTracker.set(CAPACITY, (float)reserveCapacity());
        dataTracker.set(RESERVE, (float)energy);
    }
    /** Initialize or restore this body's reserve before it is exposed to tracking players. */
    public final void restoreEnergy(double value) {
        if (getWorld().isClient) return;
        energy = GuardianEnergy.clamp(value, reserveCapacity());
        syncEnergy();
    }
    @Override public final boolean chargeEnergy(double amount) {
        if (getWorld().isClient || !Double.isFinite(amount) || amount <= 0) return false;
        double next = GuardianEnergy.clamp(energy + amount, energyCapacity());
        if (next <= energy) return false;
        energy = next;
        syncEnergy();
        return true;
    }
    @Override public final void spendEnergy(double amount) {
        if (getWorld().isClient || !Double.isFinite(amount) || amount <= 0) return;
        energy = Math.max(0, energy - amount);
        syncEnergy();
    }

    @Override public void writeCustomDataToNbt(NbtCompound tag) {
        super.writeCustomDataToNbt(tag);
        tag.put("Core", core.writeNbt(new NbtCompound()));
    }

    @Override public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        if (tag.contains("Core")) core = ItemStack.fromNbt(tag.getCompound("Core"));
        else core = startsWithCore ? newResidentCore() : ItemStack.EMPTY;
        syncCore();
    }
}
