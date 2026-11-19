package sscextras.entities.guardian;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.ai.NoPenaltyTargeting;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import java.util.EnumSet;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.events.guardian.AbstractGuardianRitual;
import sscextras.events.guardian.GuardianCaptureEvent;

/** One native navigation owner for village patrol, pursuit and pedestal return. */
final class GuardianVillageGoal extends Goal {
    private final GuardianShellEntity guardian;
    private int attackCooldown, routeCooldown, captureCooldown;
    GuardianVillageGoal(GuardianShellEntity guardian) {
        this.guardian = guardian; setControls(EnumSet.of(Control.MOVE, Control.LOOK, Control.JUMP));
    }
    @Override public boolean canStart() { return guardian.resident() && guardian.powered() && !guardian.core.isEmpty() && !guardian.placedStatue() && guardian.work() == 0 && GuardianCores.id(guardian.core) == null
            && !(sscextras.events.drakes.DrakeOutpostOwnership.get(guardian.getServer()).assignments().owner(guardian.getUuid()) instanceof AbstractGuardianRitual<?>); }
    @Override public boolean shouldRunEveryTick() { return true; }
    @Override public void stop() {
        guardian.farmMaintenance.stop();
        guardian.routes.stop(true); guardian.awake(false);
        if (guardian.capture != null) guardian.capture.finish();
        if (guardian.farm() != null && guardian.offender != null) guardian.clearOffender(guardian.offender);
    }
    @Override public void tick() {
        var world = (ServerWorld)guardian.getWorld();
        if (attackCooldown > 0) attackCooldown--;
        if (routeCooldown > 0) routeCooldown--;
        if (captureCooldown > 0) captureCooldown--;
        if (guardian.farm() != null && guardian.offender == null && world.getTime() % 20 == 0) {
            world.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, guardian.farm().area(),
                    mob -> mob.isAlive() && mob.getTarget() instanceof net.minecraft.entity.passive.VillagerEntity villager
                            && guardian.farm().contains(villager.getBlockPos()) && !mob.isTeammate(guardian))
                    .stream().findFirst().ifPresent(mob -> sscextras.events.farm.FarmProtection.offence(world, mob, mob.getTarget().getBlockPos()));
        }
        var offender = guardian.offender == null ? null : world.getEntity(guardian.offender);
        var target = offender instanceof net.minecraft.entity.LivingEntity living ? living : null;
        if (target != null && (guardian.recharging() || !target.isAlive() || target.isSpectator()
                || target instanceof net.minecraft.entity.player.PlayerEntity p && p.isCreative() || target.getWorld() != world
                || guardian.farm() == null && (world.getTime() > guardian.alertUntil
                    || target.squaredDistanceTo(Vec3d.ofCenter(guardian.home())) > 128 * 128))) target = null;
        if (guardian.capture != null) { guardian.farmMaintenance.stop(); guardian.awake(true); guardian.capture.tick(); return; }
        if (target != null && guardian.farm() != null
                && (guardian.pursuit == null || !guardian.pursuit.update(target))) target = null;
        if (target != null) {
            guardian.farmMaintenance.stop();
            guardian.awake(true);
            var player = target instanceof ServerPlayerEntity serverPlayer ? serverPlayer : null;
            boolean captureSuitable = player != null && (guardian.farm() == null || sscextras.events.farm.FarmProtection.captureEligible(player));
            if (captureSuitable && world.getTime() >= guardian.recaptureAfter && captureCooldown == 0
                    && (guardian.farm() == null || guardian.squaredDistanceTo(target) <= 4 && GuardianPursuit.detects(guardian, target))) {
                guardian.capture = GuardianCaptureEvent.start(guardian, player);
                captureCooldown = 20;
                if (guardian.capture != null) { guardian.capture.tick(); return; }
            }
            var destination = guardian.pursuit == null ? target.getPos() : guardian.pursuit.destination();
            guardian.getLookControl().lookAt(destination.x, destination.y + target.getStandingEyeHeight(), destination.z, 30, 30);
            if (routeCooldown == 0) { guardian.routes.pursue(destination); routeCooldown = 10; }
            if ((guardian.farm() == null || !captureSuitable) && world.getTime() >= guardian.recaptureAfter
                    && guardian.squaredDistanceTo(target) < 6.25 && guardian.canSee(target) && attackCooldown == 0) {
                guardian.tryAttack(target); guardian.swingHand(net.minecraft.util.Hand.MAIN_HAND); attackCooldown = 20;
            }
            return;
        }
        guardian.offender = null;
        guardian.pursuit = null;
        if (guardian.farmMaintenance.tick(guardian, guardian.farm())) { guardian.awake(true); return; }
        boolean returnHome = guardian.sentry() || world.isDay() || guardian.recharging() || (guardian.farm() != null
                ? !guardian.farm().area().expand(8).contains(guardian.getPos())
                : guardian.squaredDistanceTo(Vec3d.ofCenter(guardian.home())) > 40 * 40);
        if (returnHome) {
            var destination = GuardianPedestal.position(guardian.home());
            if (GuardianPedestal.intact(world, guardian.home()) && guardian.squaredDistanceTo(destination) < 6.25
                    && world.isSpaceEmpty(guardian, guardian.getBoundingBox().offset(destination.subtract(guardian.getPos())))) {
                if (guardian.squaredDistanceTo(destination) < .16) {
                    guardian.setPosition(destination); guardian.routes.stop(true); guardian.awake(false);
                } else { guardian.awake(true); guardian.routes.moveTo(destination, .8, false); }
            } else {
                guardian.awake(true);
                if (routeCooldown == 0) {
                    guardian.routes.moveTo(destination, .8, false); routeCooldown = 40;
                }
            }
        } else {
            guardian.awake(true);
            if (guardian.getNavigation().isIdle() && routeCooldown == 0) {
                var destination = guardian.farm() == null ? NoPenaltyTargeting.find(guardian, 12, 5) : guardian.farm().patrol(guardian.getRandom());
                if (destination != null && (guardian.farm() != null || destination.squaredDistanceTo(Vec3d.ofCenter(guardian.home())) <= 40 * 40))
                    guardian.routes.moveTo(destination, .65, false);
                routeCooldown = 60 + guardian.getRandom().nextInt(100);
            }
        }
    }
}
