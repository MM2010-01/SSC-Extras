package sscextras.entities.trainer;

import java.util.EnumSet;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import static sscextras.items.trainer.QuadrupedalTrainer.*;
import sscextras.items.trainer.TrainerLoot;
import sscextras.items.trainer.TrainingSetKind;

/** The loadout's physical stacks belong to the mob until a verified fit or death drop. */
public final class EnchantedTrainingSetEntity extends HostileEntity {
    private static final TrackedData<Integer> PIECES = DataTracker.registerData(EnchantedTrainingSetEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Byte> PHASE = DataTracker.registerData(EnchantedTrainingSetEntity.class, TrackedDataHandlerRegistry.BYTE);
    private final DefaultedList<ItemStack> pieces;
    private int recovery;

    public EnchantedTrainingSetEntity(EntityType<? extends EnchantedTrainingSetEntity> type, World world) {
        super(type, world);
        pieces = kind().createStacks(); syncPieces();
        setStepHeight(1);
        experiencePoints = 3;
    }
    public static DefaultAttributeContainer.Builder attributes() {
        return createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 20)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, .27).add(EntityAttributes.GENERIC_FOLLOW_RANGE, 16)
                .add(EntityAttributes.GENERIC_ARMOR, 4);
    }
    @Override protected void initDataTracker() {
        super.initDataTracker(); dataTracker.startTracking(PIECES, 0); dataTracker.startTracking(PHASE, (byte)0);
    }
    @Override protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
        goalSelector.add(1, new PounceGoal());
        goalSelector.add(5, new WanderAroundFarGoal(this, .8));
        goalSelector.add(6, new LookAroundGoal(this));
        targetSelector.add(1, new ActiveTargetGoal<>(this, PlayerEntity.class, 10, true, false,
                target -> target instanceof ServerPlayerEntity player && suitable(player)));
    }
    public int pieces() { return dataTracker.get(PIECES); }
    public TrainingSetKind kind() { return getType() == EnchantedTrainingSet.DRAKE_TYPE ? TrainingSetKind.DRAKE : TrainingSetKind.QUAD; }
    /** 0 = ordinary movement, 1 = crouched windup, 2 = airborne pounce. */
    public int phase() { return dataTracker.get(PHASE); }
    private void phase(int phase) { dataTracker.set(PHASE, (byte)phase); }
    private boolean suitable(ServerPlayerEntity player) {
        return player.getWorld() == getWorld() && TrainerLoot.canEquipFromMob(player, kind(), pieces);
    }
    private void syncPieces() {
        int mask = 0;
        for (int i = 0; i < pieces.size(); i++) if (!pieces.get(i).isEmpty()) mask |= 1 << i;
        dataTracker.set(PIECES, mask);
    }
    @Override public void tick() {
        super.tick();
        if (!getWorld().isClient && recovery > 0) recovery--;
    }
    @Override public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        var equipment = new NbtCompound(); Inventories.writeNbt(equipment, pieces); nbt.put("TrainingSet", equipment);
    }
    @Override public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("TrainingSet", 10)) {
            pieces.clear(); Inventories.readNbt(nbt.getCompound("TrainingSet"), pieces);
        }
        syncPieces(); phase(0); recovery = 20;
    }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.ENTITY_IRON_GOLEM_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.ENTITY_ARMOR_STAND_BREAK; }
    @Override protected void dropEquipment(DamageSource source, int looting, boolean recentlyHit) {
        super.dropEquipment(source, looting, recentlyHit);
        for (int i = 0; i < pieces.size(); i++) {
            var stack = pieces.set(i, ItemStack.EMPTY);
            // Each pair/support has its own fixed roll. Looting does not change the promised 25%.
            if (!stack.isEmpty() && random.nextFloat() < .25f) dropStack(stack);
        }
        syncPieces();
    }
    private void fit(ServerPlayerEntity player) {
        boolean changed = TrainerLoot.equipFromMob(player, kind(), pieces);
        syncPieces();
        if (changed) {
            player.sendMessage(net.minecraft.text.Text.translatable(kind() == TrainingSetKind.DRAKE
                    ? "message.ssc-extras.trainer.drake_pounced" : "message.ssc-extras.trainer.pounced"), false);
            playSound(SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, 1, .65f);
        }
        if (pieces() == 0) discard();
    }

    private final class PounceGoal extends Goal {
        private int windup, flight, repath;
        PounceGoal() { setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP)); }
        @Override public boolean canStart() { return getTarget() instanceof ServerPlayerEntity p && suitable(p); }
        @Override public boolean shouldContinue() { return canStart() && squaredDistanceTo(getTarget()) <= 24 * 24; }
        @Override public boolean shouldRunEveryTick() { return true; }
        @Override public void start() { windup = flight = repath = 0; }
        @Override public void stop() {
            getNavigation().stop(); phase(0); windup = flight = 0; recovery = Math.max(recovery, 20);
        }
        @Override public void tick() {
            if (!(getTarget() instanceof ServerPlayerEntity player) || !suitable(player)) {
                stop(); return;
            }
            getLookControl().lookAt(player, 30, 30);
            if (phase() == 2) {
                flight++;
                if (getBoundingBox().expand(.12).intersects(player.getBoundingBox()) && canSee(player)) {
                    fit(player); phase(0); recovery = 30; return;
                }
                if (flight > 30 || flight > 3 && isOnGround()) { phase(0); recovery = 30; }
                return;
            }
            if (windup > 0) {
                getNavigation().stop();
                if (!canSee(player) || squaredDistanceTo(player) > 16) { windup = 0; phase(0); recovery = 10; return; }
                if (--windup == 0) {
                    var direction = player.getPos().subtract(getPos()).multiply(1, 0, 1).normalize();
                    setVelocity(direction.x * .68, MathHelper.clamp(.42 + (player.getY() - getY()) * .1, .35, .6), direction.z * .68);
                    setOnGround(false); velocityDirty = true; flight = 0; phase(2);
                    playSound(SoundEvents.ENTITY_FOX_SPIT, .7f, 1.4f);
                }
                return;
            }
            if (isOnGround() && squaredDistanceTo(player) <= 9 && Math.abs(player.getY() - getY()) < 1.5 && canSee(player)) {
                getNavigation().stop();
                if (recovery == 0) { windup = 10; phase(1); playSound(SoundEvents.BLOCK_CHAIN_PLACE, .65f, 1.2f); }
            } else if (--repath <= 0) { repath = 10; getNavigation().startMovingTo(player, 1.15); }
        }
    }
}
