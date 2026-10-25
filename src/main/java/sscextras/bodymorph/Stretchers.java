package sscextras.bodymorph;

import java.util.Set;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.ability.FormAbilityManager;
import sscextras.collar.AccessoryEquipment;

public final class Stretchers {
    public static final Identifier SNOUT_SHAPE = BodyParts.id("draconic_snout"), TAIL_SHAPE = BodyParts.id("draconic_tail");
    public static final SnoutStretcherItem SNOUT = new SnoutStretcherItem();
    public static final SpineStretcherItem SPINE = new SpineStretcherItem();
    private Stretchers() { }
    public static boolean originalBody(PlayerEntity player) {
        var form = FormAbilityManager.getForm(player);
        return form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE || form == RegPlayerForms.ORIGINAL_SHIFTER;
    }
    public static void register() {
        var recovery = new MorphRate(20, 20);
        BodyMorphs.registerShape(new MorphShape(SNOUT_SHAPE, Set.of(BodyParts.FACE), Stretchers::originalBody, recovery, player -> false));
        BodyMorphs.registerShape(new MorphShape(TAIL_SHAPE, Set.of(BodyParts.TAIL), Stretchers::originalBody, recovery, player -> false));
        Registry.register(Registries.ITEM, BodyParts.id("snout_stretcher"), SNOUT);
        Registry.register(Registries.ITEM, BodyParts.id("spine_stretcher"), SPINE);
        AccessoryEquipment.register(SNOUT, SPINE);
        BodyMorphs.registerMold(SNOUT); BodyMorphs.registerMold(SPINE);
    }
}
