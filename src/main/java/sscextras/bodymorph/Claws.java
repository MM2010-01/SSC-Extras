package sscextras.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Arm;
import sscextras.player.EmptySlot;

/** Clawthorn grows claws only on Original/Original Shifter; native claws can still be dyed. */
public final class Claws {
    public static final Identifier SHAPE = BodyParts.id("clawthorn_claws");
    public static final AnatomyGrowthEffect GROWING = new AnatomyGrowthEffect(0xf4e8cc, Claws::growthTargets);
    public static final List<Identifier> SITES = BodyParts.PAWS.stream()
            .flatMap(paw -> java.util.stream.IntStream.range(0, 5).mapToObj(i -> BodyParts.claw(paw, i))).toList();
    private Claws() { }
    public static void register() {
        BodyMorphs.registerShape(new MorphShape(SHAPE, Set.copyOf(SITES), Stretchers::originalBody,
                MorphRate.NONE, player -> false));
        net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.STATUS_EFFECT, BodyParts.id("growing_claws"), GROWING);
    }
    public static List<Identifier> present(PlayerEntity player) {
        var anatomy = BodyAnatomy.resolve(player);
        return SITES.stream().filter(part -> anatomy.get(part).present()).toList();
    }
    /** Cheap prefilter; resolved anatomy still decides whether each saved addition is visible. */
    public static boolean hasAdditions(PlayerEntity player) {
        if (!Stretchers.originalBody(player)) return false;
        var state = BodyMorphState.get(player);
        return SITES.stream().anyMatch(site -> {
            var entry = state.entry(site);
            return entry != null && SHAPE.equals(entry.shape()) && entry.growth() > 0;
        });
    }
    /** Visible added foot claws need open footwear; hand claws and dormant additions do not. */
    public static boolean hasFootAdditions(PlayerEntity player) {
        if (!hasAdditions(player)) return false;
        return BodyAnatomy.group(player, BodyParts.FEET).stream().anyMatch(view ->
                view.present() && !view.inherited() && SHAPE.equals(view.shape()));
    }
    /** One bonus for the fully grown attacking hand, evaluated inside the native attack. */
    public static double attackBonus(PlayerEntity player) {
        if (!Stretchers.originalBody(player) || !EmptySlot.bareMainHand(player)
                || !EmptySlot.isBare(player.getMainHandStack())) return 0;
        var hand = player.getMainArm() == Arm.LEFT ? BodyParts.LEFT_HAND : BodyParts.RIGHT_HAND;
        var anatomy = BodyAnatomy.resolve(player);
        for (int digit = 0; digit < 3; digit++) {
            var claw = anatomy.get(BodyParts.claw(hand, digit));
            if (claw.inherited() || !SHAPE.equals(claw.shape()) || claw.growth() < 1) return 0;
        }
        return 3;
    }
    public static boolean grow(PlayerEntity player) {
        return GROWING.start(player);
    }
    private static Map<Identifier, Identifier> growthTargets(PlayerEntity player) {
        if (!Stretchers.originalBody(player)) return Map.of();
        var anatomy = BodyAnatomy.resolve(player);
        var targets = new LinkedHashMap<Identifier, Identifier>();
        for (var paw : BodyParts.PAWS) {
            boolean clawed = SITES.stream().anyMatch(site -> BodyParts.contains(paw, site) && anatomy.get(site).present()
                    && (anatomy.get(site).inherited() || !SHAPE.equals(anatomy.get(site).shape())));
            if (!clawed) for (int i = 0; i < 3; i++) {
                var site = BodyParts.claw(paw, i);
                if (anatomy.get(site).growth() < 1) targets.put(site, SHAPE);
            }
        }
        return targets;
    }
}
