package sscextras.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Arm;
import sscextras.player.EmptySlot;

/** Clawthorn grows claws only on Original/Original Shifter; native claws can still be dyed. */
public final class Claws {
    public static final Identifier SHAPE = BodyParts.id("clawthorn_claws");
    public static final List<Identifier> SITES = BodyParts.PAWS.stream()
            .flatMap(paw -> java.util.stream.IntStream.range(0, 5).mapToObj(i -> BodyParts.claw(paw, i))).toList();
    private Claws() { }
    public static void register() {
        BodyMorphs.registerShape(new MorphShape(SHAPE, Set.copyOf(SITES), Stretchers::originalBody,
                MorphRate.NONE, player -> false, new MorphRate(400, 1)));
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
        if (!Stretchers.originalBody(player)) return false;
        var anatomy = BodyAnatomy.resolve(player);
        var targets = new LinkedHashMap<Identifier, Identifier>();
        for (var paw : BodyParts.PAWS) {
            boolean clawed = SITES.stream().anyMatch(site -> BodyParts.contains(paw, site) && anatomy.get(site).present());
            if (!clawed) for (int i = 0; i < 3; i++) targets.put(BodyParts.claw(paw, i), SHAPE);
        }
        return !targets.isEmpty() && BodyMorphs.set(player, targets, BodyMorphState.MAX_PROGRESS, 1);
    }
}
