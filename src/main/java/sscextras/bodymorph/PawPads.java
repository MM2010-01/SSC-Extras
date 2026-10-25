package sscextras.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBodyType;
import net.onixary.shapeShifterCurseFabric.player_form.ability.FormAbilityManager;

/** Pad policy consumes the shared anatomy API; it owns no additional player state. */
public final class PawPads {
    public static final Identifier SHAPE = BodyParts.id("three_toed_pads");
    private PawPads() { }
    public static void register() {
        // Three seconds of online growth; no recovery once the magic has taken root.
        BodyMorphs.registerShape(new MorphShape(SHAPE, Set.copyOf(BodyParts.PADS), PawPads::supportsGrowth,
                MorphRate.NONE, player -> false, new MorphRate(400, 1)));
    }
    public static boolean supportsGrowth(PlayerEntity player) {
        return FormAbilityManager.getForm(player).getBodyType() == PlayerFormBodyType.NORMAL;
    }
    public static List<Identifier> present(PlayerEntity player) {
        var anatomy = BodyAnatomy.resolve(player);
        return BodyParts.PADS.stream().filter(part -> anatomy.get(part).present()).toList();
    }
    public static float growth(PlayerEntity player, Identifier part) {
        var view = BodyAnatomy.part(player, part); return view == null ? 0 : view.growth();
    }
    public static boolean grow(PlayerEntity player) {
        if (!supportsGrowth(player) || !present(player).isEmpty()) return false;
        return BodyMorphs.set(player, BodyMorphs.targets(BodyParts.PADS, SHAPE), BodyMorphState.MAX_PROGRESS, 1);
    }
}
