package sscextras.entities.drakes;

import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.*;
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
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.config.SscExtrasConfig;
import sscextras.items.collar.Collars;
import sscextras.items.drakes.BlindingRein;
import sscextras.events.drakes.DrakeAttention;
import sscextras.events.drakes.DrakeBattleGoal;
import sscextras.events.drakes.DrakeCaptureGoal;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.items.drakes.RiderChestInventory;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.structures.drakes.DrakeStableLayout;
import sscextras.structures.drakes.DrakeStablePiece;

public final class StableDrakeEntity extends PathAwareEntity implements GeoEntity {
    private static final TrackedData<Boolean> SADDLED = DataTracker.registerData(StableDrakeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> REINED = DataTracker.registerData(StableDrakeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> BLINKERED = DataTracker.registerData(StableDrakeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> BLINKERS_CLOSED = DataTracker.registerData(StableDrakeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> VANILLA_SADDLE = DataTracker.registerData(StableDrakeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> CHESTED = DataTracker.registerData(StableDrakeEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int contactCooldown;
    private ItemStack saddle = ItemStack.EMPTY, reins = ItemStack.EMPTY;
    private ItemStack chest = ItemStack.EMPTY;
    private boolean naturalSaddle = true, naturalReins = true;
    private net.minecraft.util.math.BlockBox homeStable;
    private int homeStall;
    private String homeWorld = "";
    private java.util.UUID merchant, customer;
    private boolean marketLead;
    private net.minecraft.util.math.BlockPos marketTie;

    public StableDrakeEntity(EntityType<? extends PathAwareEntity> type, World world) {
        super(type, world);
        setPersistent();
        setStepHeight(QuadrupedMovement.STEP_HEIGHT);
        saddle = new ItemStack(DrakeEquipment.SADDLE);
        reins = new ItemStack(DrakeEquipment.REINS);
        dataTracker.set(SADDLED, true);
        dataTracker.set(REINED, true);
        equipStableAccessories();
    }

    private void equipStableAccessories() {
        if (getWorld().isClient) return;
        if (getEquippedStack(EquipmentSlot.HEAD).isEmpty()) {
            var collar = new ItemStack(Collars.CURSED);
            Collars.CURSED.ensureBinding(collar);
            collar.getOrCreateNbt().putString(Collars.INFUSION, Registries.STATUS_EFFECT.getId(EarthenDrake.CURSE).toString());
            equipStack(EquipmentSlot.HEAD, collar);
        }
    }

    public static DefaultAttributeContainer.Builder attributes() {
        return createMobAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 35.2)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, .25).add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 10.5)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 16).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, .5);
    }

    public void setStableHome(DrakeStablePiece stable, int stall) {
        homeStable = stable.getBoundingBox(); homeStall = stall; homeWorld = getWorld().getRegistryKey().getValue().toString();
        setPositionTarget(DrakeStableLayout.bed(homeStable, homeStall), 8);
        ((DrakeStableNavigation)getNavigation()).home(stable);
    }

    public int homeStall() { return homeStall; }
    public void clearStableHome() {
        if (homeStable != null && getWorld() instanceof net.minecraft.server.world.ServerWorld world) {
            var stable = new DrakeStablePiece(homeStable.getMinX(), homeStable.getMinY(), homeStable.getMinZ(),
                    DrakeStableLayout.stallCount(homeStable), DrakeStableLayout.facingRows(homeStable));
            MountMarket.get(world.getServer()).vacate(world, stable, homeStall, getUuid());
            DrakeOutpostOwnership.restoreSign(world, stable, stable.sign(homeStall));
        }
        homeStable = null; homeWorld = ""; clearPositionTarget(); ((DrakeStableNavigation)getNavigation()).home(null);
    }
    @Override public void detachLeash(boolean sendPacket, boolean dropItem) { super.detachLeash(sendPacket, dropItem && !marketLead); }

    public java.util.UUID merchant() { return merchant; }
    public java.util.UUID customer() { return customer; }
    public void setCustomer(java.util.UUID owner) { customer = owner; if (owner != null) marketLead = false; setTarget(null); }
    public void setMerchant(java.util.UUID owner, net.minecraft.util.math.BlockPos tie) {
        merchant = owner; marketTie = tie; if (owner != null) marketLead = true; setTarget(null);
        if (tie != null) setPositionTarget(tie, 5); else if (homeStable == null) clearPositionTarget();
    }
    private boolean mayCurse(PlayerEntity player) {
        if (player.getUuid().equals(customer) || sscextras.entities.player.bodymorph.MoldedDrake.active(player)) return false;
        if (merchant == null) return true;
        return getWorld() instanceof net.minecraft.server.world.ServerWorld world
                && world.getEntity(merchant) instanceof MountMerchantEntity keeper && keeper.isAlive()
                && player.getUuid().equals(keeper.sellerId()) && !keeper.ready() && EarthenDrake.stage(player) < 2
                && keeper.pen().contains(player.getPos());
    }

    public boolean belongsTo(DrakeStablePiece stable) {
        if (homeStable == null && stable.getBoundingBox().contains(getBlockPos()) && hasCustomName()) {
            for (int i = 0; i < stable.residentCount(); i++)
                if (getCustomName().getString().equals(stable.name(i))) { setStableHome(stable, i); break; }
        }
        return homeStable != null && homeStable.equals(stable.getBoundingBox())
                && homeWorld.equals(getWorld().getRegistryKey().getValue().toString());
    }

    private boolean riderControls() {
        return DrakeBattleGoal.assigned(this)
                || getFirstPassenger() instanceof net.minecraft.entity.LivingEntity rider && DrakeRiding.canControl(this, rider);
    }

    @Override protected net.minecraft.entity.ai.pathing.EntityNavigation createNavigation(World world) {
        return new DrakeStableNavigation(this, world);
    }

    @Override protected void initDataTracker() {
        super.initDataTracker();
        dataTracker.startTracking(SADDLED, false);
        dataTracker.startTracking(REINED, false);
        dataTracker.startTracking(BLINKERED, false);
        dataTracker.startTracking(BLINKERS_CLOSED, false);
        dataTracker.startTracking(VANILLA_SADDLE, false);
        dataTracker.startTracking(CHESTED, false);
    }

    @Override protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1, true) {
            @Override public boolean canStart() { return !riderControls() && super.canStart(); }
            @Override public boolean shouldContinue() { return !riderControls() && super.shouldContinue(); }
        });
        goalSelector.add(5, new WanderAroundFarGoal(this, .65) {
            @Override public boolean canStart() { return !riderControls() && !DrakeAttention.beingPetted(StableDrakeEntity.this) && super.canStart(); }
            @Override public boolean shouldContinue() { return !riderControls() && !DrakeAttention.beingPetted(StableDrakeEntity.this) && super.shouldContinue(); }
            @Override protected Vec3d getWanderTarget() {
                if (marketTie != null) return Vec3d.ofBottomCenter(marketTie).add(random.nextDouble() * 6 - 3, 0, random.nextDouble() * 3 - 1);
                if (homeStable == null || !homeWorld.equals(getWorld().getRegistryKey().getValue().toString())) return super.getWanderTarget();
                var area = DrakeStableLayout.stall(homeStable, homeStall);
                return new Vec3d(area.minX + 1 + random.nextDouble() * 3, area.minY, area.minZ + 1 + random.nextDouble() * 5);
            }
        });
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 8));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, 20, true, false,
                entity -> entity instanceof PlayerEntity player && eligible(player) && mayCurse(player) && !isTeammate(player) && !hasPassenger(player)));
    }

    public static boolean eligible(PlayerEntity player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator()
                && (CreatureInstinct.matchesForm(player, EarthenDrake.CURSE)
                || FormUtils.getPlayerForm(player) == RegPlayerForms.ORIGINAL_BEFORE_ENABLE);
    }

    @Override public boolean tryAttack(Entity target) {
        if (target instanceof PlayerEntity player && !mayCurse(player)) return false;
        if (target instanceof PlayerEntity player && eligible(player)) {
            if (!getWorld().isClient && contactCooldown <= 0) {
                if (FormUtils.getPlayerForm(player) == RegPlayerForms.ORIGINAL_BEFORE_ENABLE) {
                    if (!sscextras.entities.player.SscTransforms.transforming(player))
                        TransformManager.startTransform(player, RegPlayerForms.ORIGINAL_SHIFTER, null);
                } else CreatureInstinct.add(player, EarthenDrake.CURSE);
                contactCooldown = 100;
            }
            return true;
        }
        // Friendly to completed drakes, including after their transformation finishes mid-attack.
        if (target instanceof PlayerEntity player && EarthenDrake.stage(player) == 3) return false;
        return super.tryAttack(target);
    }

    @Override public void tickMovement() {
        if (contactCooldown > 0) contactCooldown--;
        if (riderControls()) {
            if (!(getFirstPassenger() instanceof net.minecraft.entity.mob.PillagerEntity)) getNavigation().stop();
            setTarget(null);
        }
        if (getTarget() instanceof PlayerEntity player && (!eligible(player) || !mayCurse(player)
                || homeStable != null && !DrakeCaptureGoal.near(homeStable, player.getPos(), 8))) setTarget(null);
        super.tickMovement();
    }

    @Override public void travel(Vec3d movement) {
        if (DrakeRiding.input(this) != null) setMovementSpeed((float)getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED));
        super.travel(DrakeRiding.movement(this, movement));
    }

    public void riderJump() { jump(); }
    public boolean isSaddled() { return dataTracker.get(SADDLED); }
    public boolean hasReins() { return dataTracker.get(REINED); }
    public boolean hasBlinkers() { return dataTracker.get(BLINKERED); }
    public boolean hasClosedBlinkers() { return dataTracker.get(BLINKERS_CLOSED); }
    public boolean hasVanillaSaddle() { return dataTracker.get(VANILLA_SADDLE); }
    public boolean hasChest() { return dataTracker.get(CHESTED); }
    public ItemStack saddle() { return saddle; }
    public ItemStack reins() { return reins; }
    public ItemStack chest() { return chest; }

    @Override public boolean canBeLeashedBy(PlayerEntity player) { return merchant == null && (customer == null || player.getUuid().equals(customer)) && !isLeashed(); }

    @Override protected ActionResult interactMob(PlayerEntity player, Hand hand) {
        if (player.isSpectator() || merchant != null || customer != null && !player.getUuid().equals(customer)) return ActionResult.PASS;
        ItemStack stack = player.getStackInHand(hand);
        if (stack.isOf(DrakeEquipment.RIDERS_CHEST) && !hasChest()) {
            if (!getWorld().isClient) {
                chest = stack.copyWithCount(1);
                dataTracker.set(CHESTED, true);
                if (!player.isCreative()) stack.decrement(1);
                playSound(SoundEvents.ENTITY_DONKEY_CHEST, 1, 1);
            }
            return ActionResult.success(getWorld().isClient);
        }
        if (hasChest() && player.isSneaking()) {
            if (player instanceof net.minecraft.server.network.ServerPlayerEntity serverPlayer) RiderChestInventory.open(serverPlayer, this);
            return ActionResult.success(getWorld().isClient);
        }
        if (DrakeEquipment.isSaddle(stack) && !isSaddled() || DrakeEquipment.isReins(stack) && !hasReins()) {
            if (!getWorld().isClient) {
                if (DrakeEquipment.isSaddle(stack)) {
                    saddle = stack.copyWithCount(1); naturalSaddle = false; dataTracker.set(SADDLED, true);
                    dataTracker.set(VANILLA_SADDLE, stack.isOf(net.minecraft.item.Items.SADDLE));
                } else {
                    reins = stack.copyWithCount(1); naturalReins = false; dataTracker.set(REINED, true);
                    dataTracker.set(BLINKERED, reins.isOf(DrakeEquipment.BLINDING_REIN));
                    dataTracker.set(BLINKERS_CLOSED, BlindingRein.closed(reins));
                }
                if (!player.isCreative()) stack.decrement(1);
                playSound(SoundEvents.ENTITY_HORSE_SADDLE, 1, 1);
            }
            return ActionResult.success(getWorld().isClient);
        }
        if (isSaddled() && !player.isSneaking() && !hasPassengers() && !player.hasVehicle()) {
            if (!getWorld().isClient) player.startRiding(this);
            return ActionResult.success(getWorld().isClient);
        }
        return super.interactMob(player, hand);
    }

    @Override protected boolean canAddPassenger(Entity entity) {
        return isSaddled() && (entity instanceof PlayerEntity || hasReins() && entity instanceof net.minecraft.entity.mob.PillagerEntity) && !hasPassengers();
    }
    @Override public double getMountedHeightOffset() { return 1.15; }
    @Override public boolean canImmediatelyDespawn(double distanceSquared) { return false; }
    @Override public boolean isDisallowedInPeaceful() { return false; }

    @Override public boolean damage(DamageSource source, float amount) {
        return super.damage(source, source.isIn(DamageTypeTags.BYPASSES_ARMOR) ? amount : amount * .25f);
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.ENTITY_RAVAGER_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.ENTITY_RAVAGER_DEATH; }

    @Override public void onDeath(DamageSource source) {
        releaseMount();
        super.onDeath(source);
    }

    /** Death and successful carving both retire the mount's stall and merchant listing. */
    public void releaseMount() {
        if (!(getWorld() instanceof net.minecraft.server.world.ServerWorld world)) return;
        if (merchant != null && world.getEntity(merchant) instanceof MountMerchantEntity keeper) keeper.removeStock(this);
        var market = MountMarket.get(getServer());
        market.stockDied(getUuid());
        if (homeStable == null) {
            var stable = DrakeCaptureGoal.findStable(world, getBlockPos());
            if (stable != null) belongsTo(stable);
        }
        if (homeStable == null || homeWorld.isEmpty()) return;
        var stable = new DrakeStablePiece(homeStable.getMinX(), homeStable.getMinY(), homeStable.getMinZ(),
                DrakeStableLayout.stallCount(homeStable), DrakeStableLayout.facingRows(homeStable));
        market.vacate(world, stable, homeStall, getUuid());
        DrakeOutpostOwnership.vacateResident(getServer(), homeWorld, homeStable, homeStall);
    }

    @Override public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.put("DrakeSaddle", saddle.writeNbt(new NbtCompound()));
        nbt.put("DrakeReins", reins.writeNbt(new NbtCompound()));
        nbt.put("DrakeChest", chest.writeNbt(new NbtCompound()));
        nbt.putInt("CurseContactCooldown", contactCooldown);
        nbt.putBoolean("DrakeNaturalSaddle", naturalSaddle);
        nbt.putBoolean("DrakeNaturalReins", naturalReins);
        if (merchant != null) nbt.putUuid("MarketMerchant", merchant);
        if (customer != null) nbt.putUuid("MarketCustomer", customer);
        if (marketTie != null) nbt.putLong("MarketTie", marketTie.asLong());
        nbt.putBoolean("MarketLead", marketLead);
        if (homeStable != null) {
            nbt.putIntArray("StableHome", new int[]{homeStable.getMinX(), homeStable.getMinY(), homeStable.getMinZ(),
                    homeStable.getMaxX(), homeStable.getMaxY(), homeStable.getMaxZ()});
            nbt.putInt("HomeStall", homeStall); nbt.putString("HomeWorld", homeWorld);
        }
    }

    @Override public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        for (var slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.FEET})
            if (getEquippedStack(slot).isOf(DrakeEquipment.SHOES)) equipStack(slot, ItemStack.EMPTY);
        equipStableAccessories();
        saddle = ItemStack.fromNbt(nbt.getCompound("DrakeSaddle"));
        reins = ItemStack.fromNbt(nbt.getCompound("DrakeReins"));
        chest = ItemStack.fromNbt(nbt.getCompound("DrakeChest"));
        if (!chest.isOf(DrakeEquipment.RIDERS_CHEST)) chest = ItemStack.EMPTY;
        dataTracker.set(CHESTED, !chest.isEmpty());
        naturalSaddle = nbt.getBoolean("DrakeNaturalSaddle");
        naturalReins = nbt.getBoolean("DrakeNaturalReins");
        if (!nbt.contains("DrakeNaturalSaddle") && saddle.isEmpty()) {
            saddle = new ItemStack(DrakeEquipment.SADDLE); naturalSaddle = true;
        }
        if (!nbt.contains("DrakeNaturalReins") && reins.isEmpty()) {
            reins = new ItemStack(DrakeEquipment.REINS); naturalReins = true;
        }
        dataTracker.set(SADDLED, DrakeEquipment.isSaddle(saddle));
        dataTracker.set(VANILLA_SADDLE, saddle.isOf(net.minecraft.item.Items.SADDLE));
        dataTracker.set(REINED, DrakeEquipment.isReins(reins));
        dataTracker.set(BLINKERED, reins.isOf(DrakeEquipment.BLINDING_REIN));
        dataTracker.set(BLINKERS_CLOSED, BlindingRein.closed(reins));
        contactCooldown = nbt.getInt("CurseContactCooldown");
        merchant = nbt.containsUuid("MarketMerchant") ? nbt.getUuid("MarketMerchant") : null;
        customer = nbt.containsUuid("MarketCustomer") ? nbt.getUuid("MarketCustomer") : null;
        marketTie = nbt.contains("MarketTie") ? net.minecraft.util.math.BlockPos.fromLong(nbt.getLong("MarketTie")) : null;
        if (marketTie != null) setPositionTarget(marketTie, 5);
        marketLead = nbt.getBoolean("MarketLead") || merchant != null;
        int[] box = nbt.getIntArray("StableHome");
        if (box.length == 6) {
            homeStable = new net.minecraft.util.math.BlockBox(box[0], box[1], box[2], box[3], box[4], box[5]);
            homeStall = Math.max(0, Math.min(DrakeStableLayout.stallCount(homeStable) - 1, nbt.getInt("HomeStall")));
            homeWorld = nbt.getString("HomeWorld");
            setPositionTarget(DrakeStableLayout.bed(homeStable, homeStall), 8);
        }
    }

    @Override protected void dropEquipment(DamageSource source, int lootingMultiplier, boolean allowDrops) {
        super.dropEquipment(source, lootingMultiplier, allowDrops);
        if (!saddle.isEmpty() && (!naturalSaddle || allowDrops && dropsNaturalGear("stableDrakeSaddleDropChance", lootingMultiplier))) dropStack(saddle);
        if (!reins.isEmpty() && (!naturalReins || allowDrops && dropsNaturalGear("stableDrakeReinsDropChance", lootingMultiplier))) dropStack(reins);
        if (!chest.isEmpty()) dropStack(chest);
        chest = ItemStack.EMPTY;
        dataTracker.set(CHESTED, false);
        saddle = reins = ItemStack.EMPTY;
    }

    private boolean dropsNaturalGear(String key, int lootingMultiplier) {
        float chance = SscExtrasConfig.lootChance(key);
        return chance > 0 && random.nextFloat() < chance + lootingMultiplier * .01f;
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) { }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
