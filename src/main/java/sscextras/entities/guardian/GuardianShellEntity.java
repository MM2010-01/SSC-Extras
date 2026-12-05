package sscextras.entities.guardian;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import java.util.UUID;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.drakes.StableDrakeEntity;
import sscextras.entities.golem.AbstractGolemEntity;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.petrification.Petrification;
import sscextras.entities.player.training.TrainerState;
import sscextras.items.guardian.GuardianSpawnEgg;
import sscextras.items.collar.CollarItem;
import sscextras.items.drakes.DrakeAccessoryItem;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.items.drakes.DrakeGearVisuals;
import sscextras.events.guardian.GuardianCaptureEvent;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.items.golem.GolemCoreItem;

/** An empty vessel has no player consciousness and keeps the body's inventory until occupied again. */
public final class GuardianShellEntity extends AbstractGolemEntity {
    private static final TrackedData<NbtCompound> CARVED = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    private CarvedBody carved;
    public CarvedBody carved() { return carved; }
    private boolean hasCustomShape() { return carved != null && carved.hasCustomShape(); }
    void retainOriginal(UUID soul) {
        var body = carved == null ? new CarvedBody(new NbtCompound()) : carved;
        body.retain(soul, this);
        carved(body);
    }
    public ItemStack releaseOriginal() {
        if (!(getWorld() instanceof ServerWorld world) || corePresent() || carved == null) return ItemStack.EMPTY;
        var soul = carved.releaseOriginal(world);
        carved(hasCustomShape() ? carved : null);
        return soul;
    }
    public void carved(CarvedBody body) {
        carved = body;
        dataTracker.set(CARVED, body == null ? new NbtCompound() : body.visual());
        calculateDimensions();
    }
    private boolean drakeBody;
    private DrakeGearVisuals drakeGear = DrakeGearVisuals.read(new NbtCompound());
    private final java.util.Map<EquipmentSlot, ItemStack> drakeArmor = new java.util.EnumMap<>(EquipmentSlot.class);
    private static final TrackedData<NbtCompound> BODY_PARTS = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.NBT_COMPOUND);
    private final sscextras.entities.player.bodymorph.BodyMorphState bodyParts = new sscextras.entities.player.bodymorph.BodyMorphState();
    private NbtCompound lastBodyParts;
    private NbtCompound training;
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
    private static final TrackedData<Boolean> GRABBING = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Integer> EQUIPMENT = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> FLYING = DataTracker.registerData(GuardianShellEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    public UUID formerOwner;
    public NbtList inventory = new NbtList();
    int selectedSlot = -1;
    private NbtList accessories = new NbtList();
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
        super(type, world, false); setPersistent(); setAiDisabled(true); setStepHeight(1);
        getNavigation().setCanSwim(true);
        routes = new GuardianMobNavigation(this);
        if (!world.isClient) syncEnergy();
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
        dataTracker.startTracking(CARVED, new NbtCompound());
        dataTracker.startTracking(BODY_PARTS,new NbtCompound());
        super.initDataTracker(); dataTracker.startTracking(STAGE, 3); dataTracker.startTracking(WORK, 0); dataTracker.startTracking(WEATHERED, false);
        dataTracker.startTracking(AWAKE, false);
        dataTracker.startTracking(GRABBING, false); dataTracker.startTracking(EQUIPMENT, 0);
        dataTracker.startTracking(FLYING, false);
    }
    public int stage() { return dataTracker.get(STAGE); }
    /** The shared vessel retains the body's species; inserting a core does not turn a Drake into a Guardian. */
    @Override public boolean drake() { return drakeBody; }
    public boolean drakeResting() { return dataTracker.get(DRAKE_BODY).getBoolean("PedestalRest"); }
    public boolean drakeEyeless() { return eyeless(); }
    public DrakeGearVisuals drakeGear() { return drakeGear; }
    public ItemStack drakeArmor(EquipmentSlot slot) { return drakeArmor.getOrDefault(slot, ItemStack.EMPTY); }
    private static IForm savedForm(NbtCompound appearance) {
        return RegPlayerForms.playerForms.getOrDefault(Identifier.tryParse(appearance.getString("Form")), RegPlayerForms.ORIGINAL_SHIFTER);
    }
    public IForm bodyForm() {
        if (hasCustomShape()) return savedForm(carved.appearance);
        return drake() ? DrakeGolem.FORM : RuneboundGuardian.FORMS[3];
    }
    void placeAt(LivingEntity source, float facing) {
        refreshPositionAndAngles(source.getX(), source.getY(), source.getZ(), facing, 0);
        prevBodyYaw = bodyYaw = prevHeadYaw = headYaw = facing;
        setHealth(Math.max(1, source.getHealth()));
        setCustomName(source.getName());
    }
    static GuardianShellEntity fromHollow(HollowPlayerEntity hollow) {
        var look = hollow.appearance();
        var form = GuardianCores.carvingForm(savedForm(look));
        if (form == null) return CarvedBody.prepare(hollow, new CarvedBody(look.copy()));

        // The original soul is already in a physical core. Only the body changes here.
        var shell = carveNative(hollow, form, look.getCompound("GearVisuals"));
        if (shell == null) return null;
        shell.training = look.getCompound("Training").copy();
        shell.bodyParts(look.getCompound("Parts"));
        return shell;
    }
    static GuardianShellEntity fromStableDrake(StableDrakeEntity drake) {
        var gear = new DrakeGearVisuals(drake.hasReins(), drake.hasBlinkers(), drake.hasClosedBlinkers(),
                drake.hasChest(), false, false, false, false, drake.isSaddled(), drake.hasVanillaSaddle());
        return carveNative(drake, DrakeGolem.FORM, gear.write());
    }
    private static GuardianShellEntity carveNative(LivingEntity source, IForm form, NbtCompound gear) {
        var shell = GuardianCores.SHELL.create(source.getWorld());
        if (shell == null) return null;
        if (form == DrakeGolem.FORM) {
            var body = new NbtCompound();
            body.putBoolean("CoreAbsent", true);
            shell.captureDrake(source, body, gear);
        }
        shell.placeAt(source, Petrification.state(source).bodyYaw);
        shell.restoreEnergy(shell.energyCapacity());
        return shell;
    }
    public void captureForm(PlayerEntity player) {
        training = TrainerState.get(player).snapshot();
        var origin = CarvedBody.attached(player);
        if (origin != null && origin.hasCustomShape()) {
            origin.appearance.putInt("Selected", player.getInventory().selectedSlot);
            origin.equipment(player);
            carved(origin);
            getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(player.getMaxHealth());
            return;
        }
        if (origin != null) carved(origin);
        var body = sscextras.entities.golem.DrakeGolemBody.get(player);
        if (body == null) dataTracker.set(DRAKE_BODY, new NbtCompound());
        else captureDrake(player, (NbtCompound)body.toTag(), DrakeGearVisuals.of(player).write());
    }
    private void captureDrake(LivingEntity source, NbtCompound snapshot, NbtCompound gear) {
        snapshot.put("GearVisuals", gear);
        var armor = new NbtCompound();
        for (var slot : EquipmentSlot.values()) if (slot.getType() == EquipmentSlot.Type.ARMOR)
            armor.put(slot.getName(), source.getEquippedStack(slot).writeNbt(new NbtCompound()));
        snapshot.put("ArmorVisuals", armor);
        dataTracker.set(DRAKE_BODY, snapshot);
        getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(source.getMaxHealth());
        getAttributeInstance(EntityAttributes.GENERIC_ARMOR).setBaseValue(10);
    }
    /** An unoccupied farm model uses the same saved body and socket as an extracted Drake. */
    public void prepareDrakeModel(BlockPos home, net.minecraft.block.BlockState pedestal) {
        prepareDrakeModel(home, pedestal, false);
    }
    public void prepareDrakeModel(BlockPos home, net.minecraft.block.BlockState pedestal, boolean weathered) {
        setDrakeModel(weathered, true, false);
        energy = sscextras.entities.golem.DrakeGolemBody.ENERGY_CAPACITY;
        sscextras.blocks.pedestal.DrakePedestal.positionNewBody(this, home, pedestal);
        setCustomName(net.minecraft.text.Text.translatable("entity.ssc-extras.vacant_drake_model"));
        syncAppearance();
    }
    private void setDrakeModel(boolean weathered, boolean resting, boolean eyeless) {
        var body = new NbtCompound();
        body.putBoolean("StockModel", true);
        body.putBoolean("Weathered", weathered);
        body.putBoolean("CoreAbsent", true);
        body.putBoolean("PedestalRest", resting);
        body.putBoolean("Eyeless", eyeless);
        dataTracker.set(DRAKE_BODY, body);
    }
    void takeStableEquipment(StableDrakeEntity drake) {
        var gear = new NbtList();
        addTack(gear, DrakeEquipment.SADDLE, drake.saddle());
        addTack(gear, DrakeEquipment.REINS, drake.reins());
        addTack(gear, DrakeEquipment.RIDERS_CHEST, drake.chest());
        var collar = drake.getEquippedStack(EquipmentSlot.HEAD);
        if (collar.getItem() instanceof CollarItem) {
            gear.add(GuardianEquipment.bodyAccessory("necklace", collar));
            drake.equipStack(EquipmentSlot.HEAD, ItemStack.EMPTY);
        }
        setAccessories(gear);
        store(takeDrakeEquipment(drake));
    }
    private static void addTack(NbtList gear, DrakeAccessoryItem slot, ItemStack stack) {
        if (!stack.isEmpty()) gear.add(GuardianEquipment.bodyAccessory(slot.activeGroup(), slot.activeSlot(), 0, stack));
    }
    private SimpleInventory takeDrakeEquipment(MobEntity source) {
        var storage = new SimpleInventory(35);
        CarvedBody.takeEquipment(source, (slot, stack) -> {
            // An occupied Drake can keep Morphscale gear equipped. Stow items its form would eject.
            if (slot == EquipmentSlot.MAINHAND
                    || net.onixary.shapeShifterCurseFabric.additional_power.IsMorphScaleItemCondition.MSI_condition(null, stack))
                CarvedBody.putSlot(inventory, stack, CarvedBody.slot(slot, 0));
            else storage.addStack(stack);
        });
        return storage;
    }
    private void store(SimpleInventory storage) {
        for (int i = 0; i < storage.size(); i++) CarvedBody.putSlot(inventory, storage.getStack(i), i + 1);
    }
    /** Move a worker's physical body to the same player-ready vessel used by an empty Drake pedestal. */
    public static GuardianShellEntity fromWorker(ServerWorld world, sscextras.entities.golem.DrakeWorkerEntity worker) {
        var shell = GuardianCores.SHELL.create(world);
        if (shell == null) return null;
        shell.setDrakeModel(worker.weathered(), worker.resting(), worker.eyeless());
        shell.copyPositionAndRotation(worker);
        shell.prevBodyYaw = shell.bodyYaw = worker.bodyYaw;
        shell.prevHeadYaw = shell.headYaw = worker.headYaw;
        shell.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(worker.getMaxHealth());
        shell.setHealth(worker.getHealth());
        shell.restoreEnergy(worker.energy());
        if (!world.spawnEntity(shell)) return null;
        if (!shell.canFillSocket()) { shell.discard(); return null; }
        var storage = shell.takeDrakeEquipment(worker);
        if (worker.commandCollar() && worker.farm() != null) {
            var binding = new sscextras.items.farm.FarmEquipment.Binding(world.getRegistryKey(), worker.farm());
            var collar = sscextras.items.farm.FarmEquipment.stack(true, binding);
            sscextras.items.farm.FarmEquipment.upgradeCommand(collar);
            var accessories = new NbtList();
            accessories.add(GuardianEquipment.bodyAccessory("necklace", collar));
            shell.setAccessories(accessories);
        }
        sscextras.events.farm.FarmLabor.freeNative(worker, stack -> {
            var overflow = storage.addStack(stack);
            if (!overflow.isEmpty()) worker.dropStack(overflow);
        });
        shell.store(storage);
        worker.detachLeash(true, true);
        worker.discard();
        shell.syncAppearance();
        return shell;
    }
    public void restoreTraining(PlayerEntity player, boolean sameForm) {
        if (hasCustomShape() && training == null) { TrainerState.get(player).restoreTraining(carved.appearance.getCompound("Training")); return; }
        // Before training was saved in vessels it remained on the detached owner.
        if (training != null || !sameForm || !player.getUuid().equals(formerOwner))
            TrainerState.get(player).restoreTraining(training == null ? new NbtCompound() : training);
    }
    public void restoreForm(PlayerEntity player) {
        // Manual insertion restores the body's hand. A live Switcher keeps the user's selection.
        int slot = hasCustomShape() ? carved.selected() : selectedSlot;
        if (!RuneboundGuardian.state(player).switchingBody && PlayerInventory.isValidHotbarIndex(slot))
            player.getInventory().selectedSlot = slot;
        if (hasCustomShape()) {
            if (carved.appearance.contains("Skin")) {
                net.onixary.shapeShifterCurseFabric.player_form.skin.RegPlayerSkinComponent.SKIN_SETTINGS.get(player).readFromNbt(carved.appearance.getCompound("Skin"));
                net.onixary.shapeShifterCurseFabric.player_form.skin.RegPlayerSkinComponent.SKIN_SETTINGS.sync(player);
                player.getDataTracker().set(sscextras.mixin.PlayerSkinLayersAccessor.sscExtras$layers(),carved.appearance.getByte("Layers"));
                player.setMainArm(carved.appearance.getBoolean("LeftHand") ? net.minecraft.util.Arm.LEFT : net.minecraft.util.Arm.RIGHT);
            }
            return;
        }
        var body = sscextras.entities.golem.DrakeGolemBody.get(player);
        if (!drake() || body == null) return;
        var tag = dataTracker.get(DRAKE_BODY).copy();
        // Insertion wakes the vessel, including older carved shells saved with their runes off.
        tag.putBoolean("SharedEnergy", true);
        tag.putBoolean("CoreAbsent", false); tag.putBoolean("RunesOff", false);
        tag.putBoolean("StatueMode", false); tag.putBoolean("PedestalRest", false);
        body.fromTag(tag);
        io.github.apace100.apoli.component.PowerHolderComponent.syncPower(player, body.getType());
    }
    @Override public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (CARVED.equals(data) && getWorld().isClient) {
            var look = dataTracker.get(CARVED);
            carved = look.isEmpty() ? null : new CarvedBody(look);
            calculateDimensions();
        }
        if (DRAKE_BODY.equals(data)) {
            var snapshot = dataTracker.get(DRAKE_BODY);
            drakeBody = !snapshot.isEmpty(); calculateDimensions();
            drakeGear = DrakeGearVisuals.read(snapshot.getCompound("GearVisuals"));
            drakeArmor.clear();
            for (var slot : EquipmentSlot.values()) if (slot.getType() == EquipmentSlot.Type.ARMOR)
                drakeArmor.put(slot, ItemStack.fromNbt(snapshot.getCompound("ArmorVisuals").getCompound(slot.getName())));
        }
    }
    @Override public net.minecraft.entity.EntityDimensions getDimensions(net.minecraft.entity.EntityPose pose) {
        if (hasCustomShape()) return net.minecraft.entity.EntityDimensions.fixed(carved.appearance.getFloat("Width"), carved.appearance.getFloat("Height"));
        return drake() ? net.minecraft.entity.EntityDimensions.fixed(sscextras.entities.golem.DrakeGolemBody.WIDTH,
                sscextras.entities.golem.DrakeGolemBody.HEIGHT) : super.getDimensions(pose);
    }
    @Override protected float getActiveEyeHeight(net.minecraft.entity.EntityPose pose, net.minecraft.entity.EntityDimensions dimensions) {
        if (hasCustomShape()) return carved.appearance.getFloat("Eye");
        return drake() ? sscextras.entities.golem.DrakeGolemBody.EYE_HEIGHT : super.getActiveEyeHeight(pose, dimensions);
    }
    public void stage(int value) { dataTracker.set(STAGE, value); }
    public int work() { return dataTracker.get(WORK); }
    public void work(int value) { dataTracker.set(WORK, value); }
    public boolean weathered() { return drake() ? dataTracker.get(DRAKE_BODY).getBoolean("Weathered") : dataTracker.get(WEATHERED); }
    public boolean awake() { return dataTracker.get(AWAKE); }
    void awake(boolean value) { dataTracker.set(AWAKE, value && !core.isEmpty()); }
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
    private int nextRepairPath;
    public static final double FARM_SIGHT_RANGE = 320;
    /** Called only by the reserved farm repair event, through the village goal's navigation owner. */
    public boolean repairApproach(Vec3d target) { return repairApproach(target, true); }
    public boolean repairApproach(Vec3d target, boolean canWorkHere) {
        awake(true);
        if (canWorkHere && squaredDistanceTo(target) < 1.44) { routes.stop(false); return true; }
        if (age >= nextRepairPath) {
            nextRepairPath = age + 10;
            routes.moveTo(target, .9, false);
        }
        return false;
    }
    public void stopRepair() { nextRepairPath = 0; routes.stop(false); }
    public boolean canReachRepair(Vec3d target) { return squaredDistanceTo(target) < 1.44 || routes.reachable(target); }
    @Override protected double reserveCapacity() {
        if (hasCustomShape()) return 100;
        if (drake()) return sscextras.entities.golem.DrakeGolemBody.ENERGY_CAPACITY;
        return farm == null ? GuardianEnergy.PERMANENT_CAPACITY : 1000;
    }
    public void farmDuty(sscextras.structures.farm.FarmSite site) {
        serveFarmPost(site, home); energy = energyCapacity();
        if (core.isOf(GuardianCores.INACTIVE_CORE)) core = newResidentCore();
        nameResident(true);
        syncAppearance();
    }
    @Override protected String residentRole() { return farm == null ? GolemCoreItem.VILLAGE_NAME : GolemCoreItem.FARM_NAME; }
    private void nameEmptyResident() {
        if (resident() && !drake() && getWorld() instanceof ServerWorld world && world.getServer().isOnThread()) {
            String serial = sscextras.entities.golem.GolemDesignations.reserve(world.getServer(), getUuid(), "", getRandom());
            setCustomName(net.minecraft.text.Text.translatable("entity.ssc-extras.guardian.coreless_designation", serial));
        }
    }
    @Override public void residentLoaded() {
        if (!resident() || drake()) return;
        if (core.isEmpty()) {
            var label = getCustomName();
            if (label == null || !(label.getContent() instanceof net.minecraft.text.LiteralTextContent)) nameEmptyResident();
            return;
        }
        // Older village residents used a gray placeholder for the AI already operating the body.
        if (core.isOf(GuardianCores.INACTIVE_CORE)) core = newResidentCore();
        if (hasResidentAi()) {
            if (sentry) onResidentCoreInstalled();
            super.residentLoaded();
        }
    }
    public void serveFarmPost(sscextras.structures.farm.FarmSite site, BlockPos pedestal) {
        farm = site; farmWorld = getWorld().getRegistryKey(); home = pedestal.toImmutable(); sentry = false; setAiDisabled(false);
        syncEnergy();
        getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE).setBaseValue(FARM_SIGHT_RANGE);
    }
    public boolean respondingTo(net.minecraft.entity.LivingEntity target) {
        return target.getUuid().equals(offender) && getWorld().getTime() <= alertUntil;
    }
    public boolean seesFarmTarget(net.minecraft.entity.LivingEntity target) {
        return farm != null && GuardianPursuit.detects(this, target);
    }
    public boolean canRespond() {
        return resident() && powered() && hasResidentAi() && !recharging && isAlive() && work() == 0 && capture == null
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
    public boolean powered() { return energy > 0 && !depleted; }
    public boolean recharging() { return recharging; }
    @Override public boolean returningToChargeAt(BlockPos pedestal) {
        return recharging && pedestal.equals(home) && hasResidentAi() && !placedStatue;
    }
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
        if (dataTracker.get(DRAKE_BODY).getBoolean("StockModel"))
            return sscextras.items.golem.DrakeGolemSpawnEgg.variant(!corePresent(), weathered()).getDefaultStack();
        if (!resident()) return ItemStack.EMPTY;
        return (sentry ? (weathered() ? GuardianSpawnEgg.WEATHERED_SENTRY : GuardianSpawnEgg.SENTRY)
                : (weathered() ? GuardianSpawnEgg.WEATHERED_GUARDIAN : GuardianSpawnEgg.GUARDIAN)).getDefaultStack();
    }
    @Override public boolean statue() { return stage() == 3 && work() == 0 && !awake(); }
    public boolean placedStatue() { return placedStatue; }
    /** Crate placement preserves a resting resident until its next village alarm. */
    public void holdPlacedStatue() {
        if (!resident() || !statue()) return;
        placedStatue = true; routes.stop(true);
    }
    public void villageResident(BlockPos pedestal, boolean statue, boolean weathered) {
        home = pedestal.toImmutable(); sentry = statue; weatherTicks = weathered ? 72000 : 0;
        energy = GuardianEnergy.PERMANENT_CAPACITY; setAccessories(GuardianEquipment.bodySet());
        setCustomName(net.minecraft.text.Text.translatable(statue ? "entity.ssc-extras.guardian_sentry" : "entity.ssc-extras.village_guardian"));
        core = statue ? ItemStack.EMPTY : newResidentCore();
        if (statue) nameEmptyResident();
        else nameResident(false);
        setAiDisabled(false); syncAppearance();
    }
    NbtList takeAccessories() {
        var saved = accessories;
        setAccessories(new NbtList());
        return saved;
    }
    void setAccessories(NbtList saved) {
        accessories = saved;
        dataTracker.set(EQUIPMENT, GuardianEquipment.bodyVisuals(saved));
    }
    private void syncAppearance() {
        dataTracker.set(WEATHERED, weatherTicks >= 72000); syncCore();
        syncEnergy();
    }
    public void alarm(net.minecraft.entity.LivingEntity player) {
        if (!resident() || !powered() || !hasResidentAi() || recharging || !isAlive() || work() != 0 || capture != null) return;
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
            boolean hasAi = hasResidentAi();
            if (!hasAi) {
                if (capture != null) capture.finish();
                if (flying()) routes.stop(true);
                if (farm != null && offender != null) clearOffender(offender);
            }
            boolean atHome = onHomePedestal();
            if (energy < returnReserve()) recharging = true;
            else if (atHome && energy >= energyCapacity() / 2) recharging = false;
            if (recharging) {
                if (capture != null) capture.finish();
                offender = null;
                pursuit = null;
            }
            // Resting stone bodies skip movement AI, but their existing sight alarm must still wake them.
            if (hasAi && farm != null && offender == null && !placedStatue && !isAiDisabled() && getWorld().getTime() % 20 == 0) {
                sscextras.events.farm.FarmProtection.observePlayers(this);
                sscextras.events.farm.FarmProtection.observeMobs(this);
            }
            awake(powered() && (hasCapturedMind() || !placedStatue && hasAi && (capture != null || offender != null && getWorld().getTime() <= alertUntil
                    && !recharging || closingPen || !atHome || !sentry && !getWorld().isDay() && !recharging)));
        }
        if (!getWorld().isClient && !resident() && hasCapturedMind()) awake(powered());
        super.tick();
        if (!getWorld().isClient && (hasCustomShape() || resident() || hasCapturedMind()) && isAlive()) tickEnergy();
        if (carved != null && !getWorld().isClient) carved.follow(this);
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
    private boolean onHomePedestal() {
        return home != null && squaredDistanceTo(GuardianPedestal.position(home)) < .1
                && GuardianPedestal.intact(getWorld(), home);
    }
    private void tickEnergy() {
        boolean pedestal = onHomePedestal();
        boolean charging = chargingRoute.resting(this) || hasCustomShape() && CarvedPedestals.standing(this);
        if (charging || pedestal && !awake()) energy += GuardianEnergy.PEDESTAL_RECHARGE;
        else if (awake()) {
            double distance = previousPosition != null && squaredDistanceTo(previousPosition) < 16 ? getPos().distanceTo(previousPosition) : 0;
            energy -= GuardianEnergy.activity(3, distance, false, flying());
        }
        sunlightTicks = !hasCustomShape() && !drake() && !pedestal && !charging && GuardianBodyPower.sunlit(this)
                ? Math.min(sunlightTicks + 1, GuardianEnergy.SUNLIGHT_ESCALATION_TICKS + 1) : 0;
        // The farm capacitor stores more charges; the same stone body has the ordinary exposure cost.
        energy = GuardianEnergy.clamp(energy - GuardianEnergy.sunlight(GuardianEnergy.PERMANENT_CAPACITY, sunlightTicks), energyCapacity());
        if (energy <= 0 && !depleted) {
            depleted = true; if (capture != null) capture.finish();
            routes.stop(true); awake(false); offender = null; pursuit = null;
        } else if (depleted && energy >= GuardianEnergy.RESTART) {
            depleted = false;
            if (hasCapturedMind() || hasCustomShape() && hasResidentAi()) awake(true);
        }
        previousPosition = getPos();
        if (flying()) fallDistance = 0;
    }
    @Override protected boolean socketAccessible() { return work() == 0; }
    @Override protected boolean acceptsResidentCore() { return !drake(); }
    @Override protected void onCapturedCoreInstalled() {
        super.onCapturedCoreInstalled();
        placedStatue = false;
        awake(powered());
    }
    @Override protected ItemStack coreForDrop() {
        if (resident() && core.isOf(GuardianCores.INACTIVE_CORE)) {
            core = newResidentCore();
            nameResident(false);
        }
        var stack = core;
        if (farm != null && hasResidentAi())
            GolemCoreItem.markPost(stack, farm, farmPost(), getUuid());
        return stack;
    }
    @Override protected void onCoreRemoved(ServerPlayerEntity actor) {
        nameEmptyResident();
        if (capture != null) capture.finish();
        clearCaptureAlert();
        pursuit = null;
        routes.stop(true);
        awake(false);
        if (farm != null) sscextras.events.farm.FarmProtection.offence(actor, farm);
    }
    @Override protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        var held = player.getStackInHand(hand);
        if (canFitWorkerCore(held)) {
            return getWorld().isClient ? ActionResult.SUCCESS : insertCore(held) ? ActionResult.CONSUME : ActionResult.FAIL;
        }
        return super.interactMob(player, hand);
    }
    public boolean canFitWorkerCore(ItemStack offered) {
        return dataTracker.get(DRAKE_BODY).getBoolean("StockModel") && !corePresent() && socketAccessible()
                && GolemCoreItem.controls(offered, sscextras.structures.farm.DrakeFarms.WORKER);
    }
    @Override public boolean insertCore(ItemStack offered) {
        if (canFitWorkerCore(offered)) return sscextras.entities.golem.DrakeGolemResidents.installWorkerCore(this, offered);
        return super.insertCore(offered);
    }
    @Override protected GuardianShellEntity playerVessel(ServerWorld world) { return this; }
    @Override protected void onResidentCoreInstalled() {
        if (!resident()) {
            home = GuardianPedestal.beneath(this);
            if (home == null) home = getBlockPos();
        }
        sentry = false;
        setAiDisabled(false);
        placedStatue = false;
    }
    @Override public void onDeath(DamageSource source) {
        if (!getWorld().isClient) {
            if (carved != null) carved.destroyed(this);
            if (capture != null) capture.finish();
            sscextras.events.farm.FarmCoreRecovery.bodyBroken(this);
            releaseHome();
            GuardianCores.dropPossessions(this, inventory, takeAccessories());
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
        if (carved != null) nbt.put("CarvedBody", carved.write());
        bodyParts.write(nbt);
        if (training != null) nbt.put(TrainerState.SAVE_KEY, training.copy());
        if (formerOwner != null) nbt.putUuid("FormerOwner", formerOwner);
        nbt.put("BodyItems", inventory); nbt.put("BodyAccessories", accessories);
        if (selectedSlot >= 0) nbt.putInt("Selected", selectedSlot);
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
        carved(CarvedBody.read(nbt.getCompound("CarvedBody")));
        var drake = nbt.getCompound("DrakeBody").copy();
        if (!nbt.containsUuid("FormerOwner") && drake.getKeys().equals(java.util.Set.of("CoreAbsent", "PedestalRest"))
                && drake.getBoolean("CoreAbsent") && drake.getBoolean("PedestalRest")) drake.putBoolean("StockModel", true);
        dataTracker.set(DRAKE_BODY, drake);
        bodyParts(nbt.getCompound(sscextras.entities.player.bodymorph.BodyMorphState.SAVE_KEY));
        training = nbt.contains(TrainerState.SAVE_KEY, net.minecraft.nbt.NbtElement.COMPOUND_TYPE)
                ? nbt.getCompound(TrainerState.SAVE_KEY).copy() : null;
        formerOwner = nbt.containsUuid("FormerOwner") ? nbt.getUuid("FormerOwner") : null;
        inventory = nbt.getList("BodyItems", 10); setAccessories(nbt.getList("BodyAccessories", 10));
        selectedSlot = nbt.contains("Selected") ? nbt.getInt("Selected") : -1;
        stage(nbt.contains("GuardianStage") ? nbt.getInt("GuardianStage") : 3); work(nbt.getInt("Work"));
        weatherTicks = nbt.getInt("Weather"); energy = nbt.getDouble("Energy");
        home = nbt.contains("VillageHome") ? BlockPos.fromLong(nbt.getLong("VillageHome")) : null;
        farm = nbt.contains("FarmOrigin") && resident() ? new sscextras.structures.farm.FarmSite(BlockPos.fromLong(nbt.getLong("FarmOrigin"))) : null;
        var dimension = nbt.contains("FarmPostWorld") ? net.minecraft.util.Identifier.tryParse(nbt.getString("FarmPostWorld")) : null;
        farmWorld = dimension == null ? getWorld().getRegistryKey() : net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.WORLD, dimension);
        closingPen = farm != null && nbt.getBoolean("ClosingTrainingPen");
        if (farm != null) getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE).setBaseValue(FARM_SIGHT_RANGE);
        energy = GuardianEnergy.clamp(energy, reserveCapacity());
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
        setAiDisabled(!resident() && !hasCapturedMind()); syncAppearance();
    }
}
