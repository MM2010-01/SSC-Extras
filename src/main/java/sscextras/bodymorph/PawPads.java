package sscextras.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBodyType;
import net.onixary.shapeShifterCurseFabric.player_form.ability.FormAbilityManager;
import sscextras.trainer.TrainerMorphs;

/** Pad policy consumes the shared anatomy API; it owns no additional player state. */
public final class PawPads {
    public static final Identifier SHAPE = BodyParts.id("three_toed_pads");
    public static final AnatomyGrowthEffect GROWING = new AnatomyGrowthEffect(0xd6a1ae, PawPads::growthTargets);
    private PawPads() { }
    public static void register() {
        BodyMorphs.registerShape(new MorphShape(SHAPE, Set.copyOf(BodyParts.PADS), PawPads::supportsGrowth,
                MorphRate.NONE, player -> false));
        net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.STATUS_EFFECT, BodyParts.id("growing_pads"), GROWING);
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
        return GROWING.start(player);
    }
    /** The pad has one visible size; only the limb-owned contribution is recoverable. */
    public static int moldGrowth(PlayerEntity player, Identifier part, int molded) {
        var entry = BodyMorphState.get(player).entry(part);
        int retained = supportsGrowth(player) && entry != null && entry.shape().equals(SHAPE) ? entry.growth() : 0;
        return Math.min(BodyMorphState.MAX_PROGRESS, molded + retained);
    }
    /** Called after trainer reconciliation, before recovery can lower a completed combined pad. */
    public static void retainCompleted(PlayerEntity player) {
        if (player.getWorld().isClient || !supportsGrowth(player)) return;
        var state = BodyMorphState.get(player);
        if (BodyParts.PADS.stream().noneMatch(part -> {
            var entry = state.entry(part);
            return entry != null && entry.shape().equals(SHAPE) && entry.growth() < BodyMorphState.MAX_PROGRESS;
        })) return;
        var anatomy = BodyAnatomy.resolve(player);
        for (var part : BodyParts.PADS) {
            var entry = state.entry(part); var view = anatomy.get(part);
            if (entry != null && entry.shape().equals(SHAPE) && entry.growth() < BodyMorphState.MAX_PROGRESS
                    && TrainerMorphs.SHAPE.equals(view.shape()) && view.growth() == 1)
                BodyMorphs.set(player, Map.of(part, SHAPE), BodyMorphState.MAX_PROGRESS);
        }
    }
    private static Map<Identifier, Identifier> growthTargets(PlayerEntity player) {
        if (!supportsGrowth(player)) return Map.of();
        var anatomy = BodyAnatomy.resolve(player);
        if (BodyParts.PADS.stream().map(anatomy::get).anyMatch(view -> view.present()
                && !SHAPE.equals(view.shape()) && !TrainerMorphs.SHAPE.equals(view.shape()))) return Map.of();
        var targets = new LinkedHashMap<Identifier, Identifier>();
        for (var part : BodyParts.PADS) if (anatomy.get(part).growth() < 1) targets.put(part, SHAPE);
        return targets;
    }
}
