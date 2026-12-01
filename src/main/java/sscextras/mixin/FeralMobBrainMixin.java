package sscextras.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.GoalSelector;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.fluid.Fluid;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import sscextras.entities.drakes.DrakeFaction;
import sscextras.events.drakes.FeralMobBrain;

@Mixin(MobEntity.class)
public abstract class FeralMobBrainMixin extends LivingEntity implements FeralMobBrain.Bridge {
    @Unique private LivingEntity sscExtras$brainBody;
    @Unique private boolean sscExtras$familiar;
    @Unique private int sscExtras$lastAttacked;
    @Shadow protected abstract void tickNewAi();
    @Shadow protected GoalSelector goalSelector;
    @org.spongepowered.asm.mixin.injection.Inject(method = "tickNewAi", at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true)
    private void sscExtras$chargeGolem(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if ((Object)this instanceof sscextras.entities.golem.AbstractGolemEntity golem && golem.chargingRoute.drive(golem)) {
            if (golem instanceof sscextras.entities.golem.DrakeWorkerEntity && golem.chargingRoute.resting(golem))
                golem.chargeEnergy(sscextras.entities.guardian.GuardianEnergy.PEDESTAL_RECHARGE);
            ci.cancel();
        }
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "tickNewAi", at = @org.spongepowered.asm.mixin.injection.At("TAIL"))
    private void sscExtras$driveGolem(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if ((Object)this instanceof sscextras.entities.golem.AbstractGolemEntity golem) golem.tickCapturedMind();
    }

    protected FeralMobBrainMixin(EntityType<? extends LivingEntity> type, World world) { super(type, world); }

    public LivingEntity sscExtras$brainBody() { return sscExtras$brainBody; }
    public GoalSelector sscExtras$feralGoals() { return goalSelector; }

    public void sscExtras$bindBrainBody(LivingEntity body, boolean familiar) {
        sscExtras$brainBody = body;
        sscExtras$familiar = familiar;
        if (body != null) {
            calculateDimensions();
            setStepHeight(body.getStepHeight());
        }
    }

    public void sscExtras$thinkForBody() {
        var body = sscExtras$brainBody;
        age++;
        // A restored attacker predates the proxy's first tick. Give native revenge goals a live timestamp.
        if (age == 1 && getAttacker() != null) setAttacker(getAttacker());
        if (getWidth() != body.getWidth() || getHeight() != body.getHeight()) calculateDimensions();
        setPosition(body.getPos()); setBoundingBox(body.getBoundingBox()); setOnGround(body.isOnGround());
        setVelocity(body.getVelocity()); horizontalCollision = body.horizontalCollision;
        verticalCollision = body.verticalCollision;
        touchingWater = body.isTouchingWater(); submergedInWater = body.isSubmergedInWater();
        setYaw(body.getYaw()); setPitch(body.getPitch()); headYaw = body.headYaw; bodyYaw = body.bodyYaw;
        getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(body.getMaxHealth());
        setHealth(body.getHealth());
        var attack = getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        if (attack != null && body.getAttributes().hasAttribute(EntityAttributes.GENERIC_ATTACK_DAMAGE)) attack.setBaseValue(body.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE));
        if (sscExtras$lastAttacked != body.getLastAttackedTime()) {
            sscExtras$lastAttacked = body.getLastAttackedTime();
            setAttacker(body.getAttacker());
        }
        tickNewAi();
        body.setYaw(getYaw()); body.setHeadYaw(getHeadYaw()); body.bodyYaw = bodyYaw;
        body.setPitch(getPitch()); body.setJumping(jumping);
        if (body instanceof ServerPlayerEntity) { body.setSneaking(false); body.setSprinting(false); }
    }

    @Override public EntityDimensions getDimensions(EntityPose pose) {
        return sscExtras$brainBody == null ? super.getDimensions(pose) : sscExtras$brainBody.getDimensions(pose);
    }
    @Override public net.minecraft.entity.damage.DamageSource getRecentDamageSource() {
        return sscExtras$brainBody instanceof sscextras.entities.golem.AbstractGolemEntity golem
                ? golem.getRecentDamageSource() : super.getRecentDamageSource();
    }
    @Override public boolean isTouchingWater() { return sscExtras$brainBody == null ? super.isTouchingWater() : sscExtras$brainBody.isTouchingWater(); }
    @Override public boolean isSubmergedInWater() { return sscExtras$brainBody == null ? super.isSubmergedInWater() : sscExtras$brainBody.isSubmergedInWater(); }
    @Override public boolean isSubmergedIn(TagKey<Fluid> fluid) { return sscExtras$brainBody == null ? super.isSubmergedIn(fluid) : sscExtras$brainBody.isSubmergedIn(fluid); }
    @Override public boolean isInLava() { return sscExtras$brainBody == null ? super.isInLava() : sscExtras$brainBody.isInLava(); }
    @Override public double getFluidHeight(TagKey<Fluid> fluid) { return sscExtras$brainBody == null ? super.getFluidHeight(fluid) : sscExtras$brainBody.getFluidHeight(fluid); }

    @Override public boolean canTarget(LivingEntity target) {
        return (sscExtras$brainBody == null || target != sscExtras$brainBody
                && !(sscExtras$brainBody instanceof ServerPlayerEntity player && DrakeFaction.blocksAttack(player, target)) && !(sscExtras$familiar && target instanceof WitchEntity))
                && super.canTarget(target);
    }

    @Override public boolean isTeammate(Entity other) {
        return sscExtras$brainBody == null ? super.isTeammate(other) : other == sscExtras$brainBody
                || sscExtras$brainBody.isTeammate(other) || sscExtras$familiar && other instanceof WitchEntity;
    }
}
