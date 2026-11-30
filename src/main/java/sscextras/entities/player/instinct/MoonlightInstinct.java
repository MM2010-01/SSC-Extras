package sscextras.entities.player.instinct;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.cursed_moon.CursedMoon;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import sscextras.entities.player.SscForms;
import sscextras.entities.player.SscTransforms;
import sscextras.events.drakes.DrakeSoulbinding;
import sscextras.items.guardian.GuardianEquipment;

public final class MoonlightInstinct {
    private MoonlightInstinct() { }

    public static float rate(PlayerEntity player) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || DrakeSoulbinding.bound(player)
                || InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false) || SscTransforms.transforming(player)) return 0;
        var world = player.getWorld();
        if (!world.getDimension().hasSkyLight() || world.getDimension().hasCeiling()
                || !CursedMoon.isCursedMoonDay(world) || !CursedMoon.isNight(world)) return 0;
        var form = FormUtils.getPlayerForm(player);
        if (form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE
                || (SscForms.stage(form) >= 2 && CreatureInstinct.permanentTarget(player) == null)
                || !world.isSkyVisible(player.getBlockPos()) || GuardianEquipment.protectsFromCursedMoon(player)) return 0;
        return 0.05f;
    }
}
