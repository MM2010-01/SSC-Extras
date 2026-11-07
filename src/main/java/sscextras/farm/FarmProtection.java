package sscextras.farm;

import java.util.Comparator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.CreatureInstinct;
import sscextras.bodymorph.MoldedDrake;
import sscextras.drake.EarthenDrake;
import sscextras.guardian.GuardianShellEntity;

/** Farm offence attribution and capture admission. Native Guardian goals own the response. */
public final class FarmProtection {
    private FarmProtection() { }
    public static boolean captureEligible(ServerPlayerEntity player) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return false;
        if (sscextras.golem.DrakeGolem.is(player)) return FarmEquipment.collar(player) != null;
        if (EarthenDrake.stage(player) >= 0 || MoldedDrake.active(player)) return true;
        var progression = CreatureInstinct.progressionForm(player);
        if (progression != null && progression.getFormGroup() == EarthenDrake.GROUP) return true;
        var transition = sscextras.player.SscTransforms.data(player).transformEndForm;
        if (transition != null && transition.getFormGroup() == EarthenDrake.GROUP) return true;
        var form = FormUtils.getPlayerForm(player);
        // The farm physically molds an unenabled original body; it need not gain creature instinct first.
        return !EffectManager.hasTransformativeEffect(player)
                && (form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE && !sscextras.player.SscTransforms.transforming(player)
                    || CreatureInstinct.originalBody(form) && CreatureInstinct.canGain(player, EarthenDrake.CURSE));
    }
    public static void offence(ServerWorld world, Entity offender, BlockPos crime) {
        if (!(offender instanceof LivingEntity living) || !living.isAlive()
                || living instanceof PlayerEntity player && (player.isCreative() || player.isSpectator())) return;
        if (living instanceof ServerPlayerEntity player) {
            if (FarmLabor.authorizedHarvest(player, crime)) return;
            FarmLabor.interrupt(player); FarmCommands.offence(player, crime);
        }
        var guardians = world.getEntitiesByClass(GuardianShellEntity.class, new Box(crime).expand(GuardianShellEntity.FARM_SIGHT_RANGE),
                g -> g.isAlive() && g.farm() != null && g.farm().contains(crime)
                        && !g.isTeammate(living) && (!(living instanceof ServerPlayerEntity player)
                            || FarmEquipment.collar(player) == null || g.farm().equals(FarmEquipment.collar(player).farm())));
        // One defender owns each response; shared event assignments prevent duplicate grabs.
        if (guardians.stream().anyMatch(g -> g.respondingTo(living))) return;
        guardians.stream().filter(GuardianShellEntity::canRespond)
                .min(Comparator.comparingDouble(g -> g.squaredDistanceTo(living)))
                .ifPresent(g -> g.alarm(living));
    }
    public static void delivered(GuardianShellEntity guard, ServerPlayerEntity player) {
        if (!(guard.getWorld() instanceof ServerWorld world) || guard.farm() == null) return;
        FarmConversions.delivered(player, guard.farm());
        for (var other : world.getEntitiesByClass(GuardianShellEntity.class, guard.farm().area().expand(32),
                g -> guard.farm().equals(g.farm()))) other.clearOffender(player.getUuid());
    }
}
