package sscextras.entities.drakes;

import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBodyType;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.items.collar.CollarSlots;
import sscextras.items.collar.Collars;
import sscextras.items.collar.TamingCollar;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.events.drakes.DrakeFeralization;

public final class MountMerchantForms {
    public static final int VILLAGE_DIALOGUE = 6, MORPH_DIALOGUE = 7, MATURE_MORPH_DIALOGUE = 8;
    private MountMerchantForms() { }
    public static boolean villageFaction(PlayerEntity player) {
        return FormUtils.getPlayerForm(player).getFormGroup() == RegPlayerForms.ALLAY_FORM
                || sscextras.entities.guardian.RuneboundGuardian.stage(player) >= 0;
    }
    public static boolean familiar(PlayerEntity player) {
        return FormUtils.getPlayerForm(player).getFormGroup() == RegPlayerForms.FAMILIAR_FOX_FORM;
    }
    public static int customerPrice(int basePrice, PlayerEntity customer) {
        return villageFaction(customer) ? basePrice + (basePrice + 1) / 2 : basePrice;
    }
    public static boolean convertible(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        return DrakeMounts.drake(player) || form == RegPlayerForms.ORIGINAL_SHIFTER || form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE;
    }
    public static int dialogue(PlayerEntity player) {
        if (villageFaction(player)) return VILLAGE_DIALOGUE;
        if (sscextras.entities.player.bodymorph.MoldedDrake.active(player))
            return sscextras.entities.player.bodymorph.MoldedDrake.complete(player) ? MATURE_MORPH_DIALOGUE : MORPH_DIALOGUE;
        int stage = EarthenDrake.stage(player);
        if (stage >= 0) return stage >= 2 ? 3 : 2;
        if (convertible(player)) return 0;
        return FormUtils.getPlayerForm(player).getBodyType() == PlayerFormBodyType.FERAL || DrakeFeralization.feral(player) ? 4 : 1;
    }
    public static String recruit(PlayerEntity player) {
        if (!convertible(player)) return null;
        if (sscextras.entities.player.bodymorph.MoldedDrake.active(player)) return "morph_recruit";
        if (TamingCollar.worn(player) || CollarSlots.get(player).stream().anyMatch(slot -> slot.stack().isOf(Collars.CURSED)
                && Collars.infusion(slot.stack()) == EarthenDrake.CURSE)) return "lost";
        if (EarthenDrake.stage(player) == 3 || EarthenDrake.stage(player) >= 0 && DrakeFeralization.feral(player)) return "return";
        if (!DrakeEquipment.equipped(player, DrakeEquipment.REINS).isEmpty() && !DrakeEquipment.equipped(player, DrakeEquipment.SADDLE).isEmpty())
            return EarthenDrake.stage(player) >= 2 ? "return" : "recruit";
        return null;
    }
    public static String name(PlayerEntity player) {
        var name = Collars.mountName(player); return name.isEmpty() ? player.getName().getString() : name;
    }
}
