package sscextras.entities.guardian;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import java.util.UUID;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.items.guardian.GuardianSpawnEgg;
import sscextras.events.guardian.GuardianCaptureEvent;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.items.golem.GolemCoreItem;

/** An empty vessel has no player consciousness and keeps the body's inventory until occupied again. */
public final class GuardianShellEntity extends PathAwareEntity {
    private static final TrackedData<NbtCompound> DRAKE_BODY = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    private boolean drakeBody;
    private sscextras.items.drakes.DrakeGearVisuals drakeGear = sscextras.items.drakes.DrakeGearVisuals.read(new NbtCompound());
    private final java.util.Map<net.minecraft.entity.EquipmentSlot, ItemStack> drakeArmor = new java.util.EnumMap<>(net.minecraft.entity.EquipmentSlot.class);
    private static final TrackedData<NbtCompound> BODY_PARTS = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    private final sscextras.entities.player.bodymorph.BodyMorphState bodyParts = new sscextras.entities.player.bodymorph.BodyMorphState();
    private NbtCompound lastBodyParts;
    public sscextras.entities.player.bodymorph.BodyMorphState bodyParts() {
        if(getWorld().isClient && lastBodyParts!=dataTracker.get(BODY_PARTS)) {
            lastBodyParts=dataTracker.get(BODY_PARTS);bodyParts.readSnapshot(lastBodyParts);
        }
        return bodyParts;
    }
    public void bodyParts(NbtCompound snapshot) {
        bodyParts.readSnapshot(snapshot);dataTracker.set(BODY_PARTS,snapshot.copy());
    }
    private static final TrackedData<Integer> STAGE = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> WORK = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> WEATHERED = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> AWAKE = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> CORE_PRESENT = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> GRABBING = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Integer> EQUIPMENT = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> FLYING = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Float> RESERVE = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.FLOAT);
    public UUID formerOwner;
    public NbtList inventory = new NbtList(), accessories = new NbtList();
    public ItemStack core = ItemStack.EMPTY;
    public double energy;
    public int weatherTicks;
    private BlockPos home;
    private sscextras.structures.farm.FarmSite farm;
    private net.minecraft.registry.RegistryKey<World> farmWorld;
    private boolean sentry, placedStatue;
    boolean closingPen;
    private boolean depleted, recharging;
    private int sunlightTicks;
    private net.minecraft.util.math.Vec3d previousPosition;
    public final GuardianMobNavigation routes;
    UUID offender;
    GuardianPursuit pursuit;
    long alertUntil, recaptureAfter;
    GuardianCaptureEvent capture;

    public GuardianShellEntity(EntityType<? extends GuardianShellEntity> type, World world) {
        super(type, world); setPersistent(); setAiDisabled(true); setStepHeight(1);
        getNavigation().setCanSwim(true);
        routes = new GuardianMobNavigation(this);
    }
    @Override protected void initGoals() { goalSelector.add(0, new GuardianVillageGoal(this)); }
    @Override protected net.minecraft.entity.ai.pathing.EntityNavigation createNavigation(World world) {
        return GuardianMobNavigation.ground(this,world);
    }
    public static DefaultAttributeContainer.Builder attributes() {
        return createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 26).add(EntityAttributes.GENERIC_ARMOR, 15)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 1).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, .27)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 6).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48)
                .add(EntityAttributes.GENERIC_FLYING_SPEED, .3);
    }
    @Override protected void initDataTracker() {
        dataTracker.startTracking(DRAKE_BODY, new NbtCompound());
        dataTracker.startTracking(BODY_PARTS,new NbtCompound());
        super.initDataTracker(); dataTracker.startTracking(STAGE, 3); dataTracker.startTracking(WORK, 0); dataTracker.startTracking(WEATHERED, false);
        dataTracker.startTracking(AWAKE, false); dataTracker.startTracking(CORE_PRESENT, false);
        dataTracker.startTracking(GRABBING, false); dataTracker.startTracking(EQUIPMENT, 0);
        dataTracker.startTracking(FLYING, false); dataTracker.startTracking(RESERVE, 0f);
    }
    public int stage() { return dataTracker.get(STAGE); }
    /** The shared vessel retains the body's species; inserting a core does not turn a Drake into a Guardian. */
    public boolean drake() { return drakeBody; }
    public boolean drakeResting() { return dataTracker.get(DRAKE_BODY).getBoolean("PedestalRest"); }
    public boolean drakeEyeless() { return drake() && dataTracker.get(DRAKE_BODY).getBoolean("Eyeless"); }
    public sscextras.items.drakes.DrakeGearVisuals drakeGear() { return drakeGear; }
    public ItemStack drakeArmor(net.minecraft.entity.EquipmentSlot slot) { return drakeArmor.getOrDefault(slot, ItemStack.EMPTY); }
    public net.onixary.shapeShifterCurseFabric.player_form.IForm bodyForm() {
        return drake() ? sscextras.entities.golem.DrakeGolem.FORM : RuneboundGuardian.FORMS[3];
    }
    public void captureForm(PlayerEntity player) {
        var body = sscextras.entities.golem.DrakeGolemBody.get(player);
        var snapshot = body == null ? new NbtCompound() : (NbtCompound)body.toTag();
        if (body != null) {
            snapshot.put("GearVisuals", sscextras.items.drakes.DrakeGearVisuals.of(player).write());
            var armor = new NbtCompound();
            for (var slot : net.minecraft.entity.EquipmentSlot.values()) if (slot.getType() == net.minecraft.entity.EquipmentSlot.Type.ARMOR)
                armor.put(slot.getName(), player.getEquippedStack(slot).writeNbt(new NbtCompound()));
            snapshot.put("ArmorVisuals", armor);
        }
        dataTracker.set(DRAKE_BODY, snapshot);
        if (drake()) {
            getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(player.getMaxHealth());
            getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(10);
        }
    }
    /** An unoccupied farm model uses the same saved body and socket as an extracted Drake. */
    public void prepareDrakeModel(BlockPos home, net.minecraft.block.BlockState pedestal) {
        var body = new NbtCompound();
        body.putBoolean("CoreAbsent", true);
        body.putBoolean("PedestalRest", true);
        dataTracker.set(DRAKE_BODY, body);
        energy = sscextras.entities.golem.DrakeGolemBody.ENERGY_CAPACITY;
        sscextras.blocks.pedestal.DrakePedestal.positionNewBody(this, home, pedestal);
        setCustomName(net.minecraft.text.Text.translatable("entity.ssc-extras.vacant_drake_model"));
        syncAppearance();
    }
    public void restoreForm(PlayerEntity player) {
        var body = sscextras.entities.golem.DrakeGolemBody.get(player);
        if (!drake() || body == null) return;
        var tag = dataTracker.get(DRAKE_BODY).copy();
        tag.putBoolean("SharedEnergy", true); tag.putBoolean("CoreAbsent", false);
        tag.putBoolean("StatueMode", false); tag.putBoolean("PedestalRest", false);
        body.fromTag(tag);
        io.github.apace100.apoli.component.PowerHolderComponent.syncPower(player, body.getType());
    }
    @Override public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (DRAKE_BODY.equals(data)) {
            var snapshot = dataTracker.get(DRAKE_BODY);
            drakeBody = !snapshot.isEmpty(); calculateDimensions();
            drakeGear = sscextras.items.drakes.DrakeGearVisuals.read(snapshot.getCompound("GearVisuals"));
            drakeArmor.clear();
            for (var slot : net.minecraft.entity.EquipmentSlot.values()) if (slot.getType() == net.minecraft.entity.EquipmentSlot.Type.ARMOR)
                drakeArmor.put(slot, ItemStack.fromNbt(snapshot.getCompound("ArmorVisuals").getCompound(slot.getName())));
        }
    }
    @Override public net.minecraft.entity.EntityDimensions getDimensions(net.minecraft.entity.EntityPose pose) {
        return drake() ? net.minecraft.entity.EntityDimensions.fixed(sscextras.entities.golem.DrakeGolemBody.WIDTH,
                sscextras.entities.golem.DrakeGolemBody.HEIGHT) : super.getDimensions(pose);
    }
    @Override protected float getActiveEyeHeight(net.minecraft.entity.EntityPose pose, net.minecraft.entity.EntityDimensions dimensions) {
        return drake() ? sscextras.entities.golem.DrakeGolemBody.EYE_HEIGHT : super.getActiveEyeHeight(pose, dimensions);
    }
    public void stage(int value) { dataTracker.set(STAGE, value); }
    public int work() { return dataTracker.get(WORK); }
    public void work(int value) { dataTracker.set(WORK, value); }
    public boolean weathered() { return drake() ? dataTracker.get(DRAKE_BODY).getBoolean("Weathered") : dataTracker.get(WEATHERED); }
    public boolean awake() { return dataTracker.get(AWAKE); }
    void awake(boolean value) { dataTracker.set(AWAKE, value && !core.isEmpty()); }
    public boolean corePresent() { return dataTracker.get(CORE_PRESENT); }
    public boolean grabbing() { return dataTracker.get(GRABBING); }
    public void grabbing(boolean value) { dataTracker.set(GRABBING, value); }
    public int equipment() { return dataTracker.get(EQUIPMENT); }
    public BlockPos home() { return home; }
    public boolean sentry() { return sentry; }
    public boolean resident() { return home != null; }
    public sscextras.structures.farm.FarmSite farm() { return farm; }
    public net.minecraft.util.math.GlobalPos farmPost() {
        return farm == null || home == null ? null : net.minecraft.util.math.GlobalPos.create(farmWorld, home);
    }
    public void closeTrainingPen() {
        closingPen = farm != null && !farm.closeWaitingGates(this);
    }
    public final sscextras.structures.farm.FarmMaintenance.Work farmMaintenance = new sscextras.structures.farm.FarmMaintenance.Work();
    public static final double FARM_SIGHT_RANGE = 320;
    /** Called only by the reserved farm repair event, through the village goal's navigation owner. */
    public boolean repairApproach(Vec3d target) {
        awake(true);
        if (squaredDistanceTo(target) < 1.44) { routes.stop(false); return true; }
        if (age % 10 == 0 || getNavigation().isIdle()) routes.moveTo(target, .9, false);
        return false;
    }
    public void stopRepair() { routes.stop(false); }
    public boolean canReachRepair(Vec3d target) { return squaredDistanceTo(target) < 1.44 || routes.reachable(target); }
    public double energyCapacity() { return farm == null ? GuardianEnergy.PERMANENT_CAPACITY : 1000; }
    public void farmDuty(sscextras.structures.farm.FarmSite site) {
        serveFarmPost(site, home); energy = energyCapacity();
        setCustomName(net.minecraft.text.Text.translatable("entity.ssc-extras.farm_guardian",
                sscextras.entities.golem.GolemDesignations.suffix(getRandom())));
        if (core.isOf(GuardianCores.INACTIVE_CORE)) core = GolemCoreItem.farmGuardian(getName());
        syncAppearance();
    }
    public void serveFarmPost(sscextras.structures.farm.FarmSite site, BlockPos pedestal) {
        farm = site; farmWorld = getWorld().getRegistryKey(); home = pedestal.toImmutable(); sentry = false; setAiDisabled(false);
        getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE).setBaseValue(FARM_SIGHT_RANGE);
    }
    public boolean respondingTo(net.minecraft.entity.LivingEntity target) {
        return target.getUuid().equals(offender) && getWorld().getTime() <= alertUntil;
    }
    public boolean seesFarmTarget(net.minecraft.entity.LivingEntity target) {
        return farm != null && GuardianPursuit.detects(this, target);
    }
    public boolean canRespond() {
        return resident() && powered() && !core.isEmpty() && !recharging && isAlive() && work() == 0
                && GuardianCores.id(core) == null && capture == null
                && (offender == null || getWorld().getTime() > alertUntil);
    }
    public void clearOffender(UUID id) {
        if (id.equals(offender)) { offender = null; alertUntil = 0; pursuit = null; }
    }
    public void clearCaptureAlert() {
        offender = null;
        alertUntil = 0;
    }
    public void finishCapture(GuardianCaptureEvent event, boolean delayRecapture, ServerWorld eventWorld) {
        if (capture == event) capture = null;
        grabbing(false);
        // Keep the flight controller until the home route lands when returning to recharge.
        routes.stop(!recharging() || !powered());
        if (delayRecapture) recaptureAfter = eventWorld.getTime() + 100;
    }
    public boolean flying() { return dataTracker.get(FLYING); }
    public double energyReserve() { return getWorld().isClient ? dataTracker.get(RESERVE) : energy; }
    public boolean powered() { return energy > 0 && !depleted; }
    public boolean recharging() { return recharging; }
    @Override protected float getOffGroundSpeed() {
        // Use the native flight controller's speed: ordinary mob air acceleration made flight crawl.
        return flying() ? getMovementSpeed() * .25f : super.getOffGroundSpeed();
    }
    void flightMode(boolean enabled) {
        enabled &= resident() && powered() && !core.isEmpty();
        if (enabled != flying()) {
            navigation.stop();
            navigation = enabled ? routes.air : routes.ground;
            moveControl = enabled ? routes.flight : routes.walking;
            dataTracker.set(FLYING, enabled);
        }
        setNoGravity(enabled); if (enabled) fallDistance = 0;
    }
    @Override public ItemStack getPickBlockStack() {
        if (!resident()) return ItemStack.EMPTY;
        return (sentry ? (weathered() ? GuardianSpawnEgg.WEATHERED_SENTRY : GuardianSpawnEgg.SENTRY)
                : (weathered() ? GuardianSpawnEgg.WEATHERED_GUARDIAN : GuardianSpawnEgg.GUARDIAN)).getDefaultStack();
    }
    public boolean statue() { return stage() == 3 && work() == 0 && !awake(); }
    public boolean placedStatue() { return placedStatue; }
    /** Crate placement preserves a resting resident until its next village alarm. */
    public void holdPlacedStatue() {
        if (!resident() || !statue()) return;
        placedStatue = true; routes.stop(true);
    }
    public void villageResident(BlockPos pedestal, boolean statue, boolean weathered) {
        home = pedestal.toImmutable(); sentry = statue; weatherTicks = weathered ? 72000 : 0;
        energy = GuardianEnergy.PERMANENT_CAPACITY; accessories = GuardianEquipment.bodySet();
        core = statue ? ItemStack.EMPTY : GuardianCores.INACTIVE_CORE.getDefaultStack();
        setAiDisabled(false); syncAppearance();
        setCustomName(net.minecraft.text.Text.translatable(statue ? "entity.ssc-extras.guardian_sentry" : "entity.ssc-extras.village_guardian"));
    }
    private void syncAppearance() {
        dataTracker.set(WEATHERED, weatherTicks >= 72000); dataTracker.set(CORE_PRESENT, !core.isEmpty());
        dataTracker.set(EQUIPMENT, GuardianEquipment.bodyVisuals(accessories));
        dataTracker.set(RESERVE, (float)energy);
    }
    public void alarm(net.minecraft.entity.LivingEntity player) {
        if (!resident() || !powered() || core.isEmpty() || recharging || !isAlive() || work() != 0 || GuardianCores.id(core) != null || capture != null) return;
        placedStatue = false; offender = player.getUuid(); alertUntil = getWorld().getTime() + 1200; awake(true);
        if (farm != null) {
            pursuit = new GuardianPursuit(this, player);
            alertUntil = getWorld().getTime() + GuardianPursuit.LOCATION_MEMORY + GuardianPursuit.SEARCH_TIME;
        }
    }
    void releaseHome() {
        if (home != null && getWorld().getBlockEntity(home) instanceof GuardianOffering offering) offering.releaseResident(getUuid());
    }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isInsideWall() { return work() == 0 && super.isInsideWall(); }
    @Override public boolean canImmediatelyDespawn(double distance) { return false; }
    @Override public void tick() {
        if (!getWorld().isClient && resident()) {
            if (core.isEmpty()) {
                if (capture != null) capture.finish();
                if (flying()) routes.stop(true);
                if (farm != null && offender != null) clearOffender(offender);
            }
            boolean atHome = squaredDistanceTo(GuardianPedestal.position(home)) < .1 && GuardianPedestal.intact(getWorld(), home);
            if (energy < returnReserve()) recharging = true;
            else if (atHome && energy >= energyCapacity() / 2) recharging = false;
            if (recharging) {
                if (capture != null) capture.finish();
                offender = null;
                pursuit = null;
            }
            // Resting stone bodies skip movement AI, but their existing sight alarm must still wake them.
            if (farm != null && offender == null && !placedStatue && !isAiDisabled() && getWorld().getTime() % 20 == 0) {
                sscextras.events.farm.FarmProtection.observePlayers(this);
                sscextras.events.farm.FarmProtection.observeMobs(this);
            }
            awake(powered() && !placedStatue && GuardianCores.id(core) == null && (capture != null || offender != null && getWorld().getTime() <= alertUntil
                    && !recharging || closingPen || !atHome || !sentry && !getWorld().isDay() && !recharging));
        }
        super.tick();
        if (!getWorld().isClient && resident() && isAlive()) tickEnergy();
        if (!getWorld().isClient && !core.isEmpty()) {
            GuardianCores.observe(core, this, "shell");
            var owner = GuardianCores.owner(getServer(), core);
            if (owner != null) GuardianCores.occupy(owner, this, core);
        }
        if (!getWorld().isClient) syncAppearance();
    }
    private double returnReserve() {
        // Budget the homeward trip at walking pace, allowing for prolonged sunlight and a short detour.
        double ticks = getPos().distanceTo(GuardianPedestal.position(home)) / .1;
        double sunlight = GuardianBodyPower.sunlit(this)
                ? GuardianEnergy.sunlight(GuardianEnergy.PERMANENT_CAPACITY, GuardianEnergy.SUNLIGHT_ESCALATION_TICKS + 1) : 0;
        return 20 + ticks * (GuardianEnergy.activity(3, .1, false, true) + sunlight);
    }
    private void tickEnergy() {
        boolean pedestal = GuardianPedestal.intact(getWorld(), home)
                && squaredDistanceTo(GuardianPedestal.position(home)) < .1;
        if (pedestal && !awake()) energy += GuardianEnergy.PEDESTAL_RECHARGE;
        else if (awake()) {
            double distance = previousPosition != null && squaredDistanceTo(previousPosition) < 16 ? getPos().distanceTo(previousPosition) : 0;
            energy -= GuardianEnergy.activity(3, distance, false, flying());
        }
        sunlightTicks = !pedestal && GuardianBodyPower.sunlit(this)
                ? Math.min(sunlightTicks + 1, GuardianEnergy.SUNLIGHT_ESCALATION_TICKS + 1) : 0;
        // The farm capacitor stores more charges; the same stone body has the ordinary exposure cost.
        energy = GuardianEnergy.clamp(energy - GuardianEnergy.sunlight(GuardianEnergy.PERMANENT_CAPACITY, sunlightTicks), energyCapacity());
        if (energy <= 0 && !depleted) {
            depleted = true; if (capture != null) capture.finish();
            routes.stop(true); awake(false); offender = null; pursuit = null;
        } else if (depleted && energy >= GuardianEnergy.RESTART) depleted = false;
        previousPosition = getPos();
        if (flying()) fallDistance = 0;
    }
    public boolean chiselResidentCore(ServerPlayerEntity actor) {
        if (!isAlive() || drake() || work() != 0 || core.isEmpty()) return false;
        // Existing farm residents have their serial on the body and an ordinary inactive cube.
        var removed = farm != null && core.isOf(GuardianCores.INACTIVE_CORE) ? GolemCoreItem.farmGuardian(getName()) : core;
        if (GolemCoreItem.farmGuardianName(removed) == null) return false;
        if (farm != null) GolemCoreItem.markPost(removed, farm, farmPost(), getUuid());
        if (dropStack(removed, getHeight() * .5f) == null) return false;
        core = ItemStack.EMPTY;
        if (capture != null) capture.finish();
        clearCaptureAlert();
        pursuit = null;
        routes.stop(true);
        awake(false);
        syncAppearance();
        if (farm != null) sscextras.events.farm.FarmProtection.offence(actor, farm);
        return true;
    }
    @Override protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        var held = player.getStackInHand(hand);
        if (held.isOf(GuardianCores.CORE) && (getWorld().isClient ? !corePresent() : core.isEmpty()) && work() == 0) {
            var residentName = GolemCoreItem.farmGuardianName(held);
            if (residentName != null && drake()) return ActionResult.FAIL;
            if (!getWorld().isClient) {
                if (residentName != null) return installFarmCore(held) ? ActionResult.CONSUME : ActionResult.FAIL;
                if (!GuardianCores.valid(getServer(), held)) return ActionResult.FAIL;
                core = held.split(1);
                syncAppearance();
                GuardianCores.observe(core, this, "shell");
                var owner = GuardianCores.owner(getServer(), core);
                if (owner != null) GuardianCores.occupy(owner, this, core);
            }
            return ActionResult.success(getWorld().isClient);
        }
        return super.interactMob(player, hand);
    }
    public boolean installFarmCore(ItemStack stack) {
        var name = GolemCoreItem.farmGuardianName(stack);
        if (name == null || !isAlive() || drake() || !core.isEmpty() || work() != 0) return false;
        core = stack.split(1);
        if (!resident()) {
            home = GuardianPedestal.beneath(this);
            if (home == null) home = getBlockPos();
            setAiDisabled(false);
        }
        setCustomName(name); placedStatue = false; syncAppearance(); return true;
    }
    @Override public void onDeath(DamageSource source) {
        if (!getWorld().isClient) {
            if (capture != null) capture.finish();
            sscextras.events.farm.FarmCoreRecovery.bodyBroken(this);
            if (farm != null && !core.isEmpty() && GuardianCores.id(core) == null) {
                if (core.isOf(GuardianCores.INACTIVE_CORE)) core = GolemCoreItem.farmGuardian(getName());
                if (GolemCoreItem.farmGuardianName(core) != null)
                    GolemCoreItem.markPost(core, farm, farmPost(), getUuid());
            }
            releaseHome();
            for (int i = 0; i < inventory.size(); i++) dropStack(ItemStack.fromNbt(inventory.getCompound(i)));
            for (int i = 0; i < accessories.size(); i++) dropStack(ItemStack.fromNbt(accessories.getCompound(i).getCompound("Stack")));
            if (!core.isEmpty()) dropStack(core);
            inventory.clear(); accessories.clear(); core = ItemStack.EMPTY;
        }
        super.onDeath(source);
    }
    @Override public boolean damage(DamageSource source, float amount) {
        boolean damaged = super.damage(source, amount);
        if (damaged && farm != null && getWorld() instanceof ServerWorld server)
            sscextras.events.farm.FarmProtection.offence(server, source.getAttacker(), getBlockPos());
        return damaged;
    }
    @Override public void remove(RemovalReason reason) {
        if (!getWorld().isClient && capture != null) capture.finish();
        super.remove(reason);
    }
    @Override public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        bodyParts.write(nbt);
        if (formerOwner != null) nbt.putUuid("FormerOwner", formerOwner);
        nbt.put("BodyItems", inventory); nbt.put("BodyAccessories", accessories); nbt.put("Core", core.writeNbt(new NbtCompound()));
        if (drake()) nbt.put("DrakeBody", dataTracker.get(DRAKE_BODY).copy());
        nbt.putInt("GuardianStage", stage()); nbt.putInt("Work", work()); nbt.putInt("Weather", weatherTicks); nbt.putDouble("Energy", energy);
        if (home != null) nbt.putLong("VillageHome", home.asLong());
        if (farm != null) {
            nbt.putLong("FarmOrigin", farm.origin().asLong());
            nbt.putString("FarmPostWorld", farmWorld.getValue().toString());
        }
        if (closingPen) nbt.putBoolean("ClosingTrainingPen", true);
        nbt.putBoolean("VillageSentry", sentry);
        nbt.putBoolean("VillageAwake", awake()); nbt.putBoolean("VillagePlacedStatue", placedStatue);
        nbt.putBoolean("VillageDepleted", depleted); nbt.putBoolean("VillageRecharging", recharging);
        nbt.putInt("VillageSunlightTicks", sunlightTicks);
        if (offender != null) nbt.putUuid("VillageOffender", offender);
        nbt.putLong("VillageAlertUntil", alertUntil); nbt.putLong("RecaptureAfter", recaptureAfter);
    }
    @Override public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        dataTracker.set(DRAKE_BODY, nbt.getCompound("DrakeBody").copy());
        bodyParts(nbt.getCompound(sscextras.entities.player.bodymorph.BodyMorphState.SAVE_KEY));
        formerOwner = nbt.containsUuid("FormerOwner") ? nbt.getUuid("FormerOwner") : null;
        inventory = nbt.getList("BodyItems", 10); accessories = nbt.getList("BodyAccessories", 10); core = ItemStack.fromNbt(nbt.getCompound("Core"));
        stage(nbt.contains("GuardianStage") ? nbt.getInt("GuardianStage") : 3); work(nbt.getInt("Work"));
        weatherTicks = nbt.getInt("Weather"); energy = nbt.getDouble("Energy");
        home = nbt.contains("VillageHome") ? BlockPos.fromLong(nbt.getLong("VillageHome")) : null;
        farm = nbt.contains("FarmOrigin") && resident() ? new sscextras.structures.farm.FarmSite(BlockPos.fromLong(nbt.getLong("FarmOrigin"))) : null;
        var dimension = nbt.contains("FarmPostWorld") ? net.minecraft.util.Identifier.tryParse(nbt.getString("FarmPostWorld")) : null;
        farmWorld = dimension == null ? getWorld().getRegistryKey() : net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.WORLD, dimension);
        closingPen = farm != null && nbt.getBoolean("ClosingTrainingPen");
        if (farm != null) getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE).setBaseValue(FARM_SIGHT_RANGE);
        if (resident()) energy = GuardianEnergy.clamp(energy, energyCapacity());
        depleted = nbt.getBoolean("VillageDepleted") || resident() && energy <= 0;
        recharging = nbt.getBoolean("VillageRecharging") || resident() && energy < 20;
        sunlightTicks = net.minecraft.util.math.MathHelper.clamp(nbt.getInt("VillageSunlightTicks"), 0, GuardianEnergy.SUNLIGHT_ESCALATION_TICKS + 1);
        previousPosition = null; flightMode(false);
        sentry = nbt.getBoolean("VillageSentry"); offender = nbt.containsUuid("VillageOffender") ? nbt.getUuid("VillageOffender") : null;
        placedStatue = resident() && nbt.getBoolean("VillagePlacedStatue"); awake(!placedStatue && nbt.getBoolean("VillageAwake"));
        alertUntil = nbt.getLong("VillageAlertUntil"); recaptureAfter = nbt.getLong("RecaptureAfter");
        // Farm sightings are transient; a reloaded UUID is not knowledge of the player's current position.
        pursuit = null;
        if (farm != null) { offender = null; alertUntil = 0; }
        setAiDisabled(!resident()); syncAppearance();
    }
}
