package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Arm;
import sscextras.items.inventory.EmptySlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import sscextras.items.infusion.Infusions;
import sscextras.items.morph.Stretchers;

/** Clawthorn grows on the built-in Original bodies plus configured forms; native claws can still be dyed. */
public final class Claws {
    public static final Identifier SHAPE = BodyParts.id("clawthorn_claws");
    public static final AnatomyGrowthEffect GROWING = new AnatomyGrowthEffect(0xf4e8cc, Claws::growthTargets);
    private static final Map<Identifier, List<Identifier>> GROWTH_SITES = new HashMap<>();
    private static final List<Identifier> FOOT_SITES = BodyParts.FEET.stream().flatMap(foot -> BodyParts.builtinClaws(foot).stream()).toList();
    public static final List<Identifier> SITES = BodyParts.PAWS.stream().flatMap(paw -> BodyParts.builtinClaws(paw).stream()).toList();
    static {
        for (var paw : BodyParts.PAWS) GROWTH_SITES.put(paw, BodyParts.builtinClaws(paw).subList(0, 3));
    }
    private Claws() { }
    public static List<Identifier> growthSites(Identifier paw) { return GROWTH_SITES.getOrDefault(paw, List.of()); }
    public static boolean added(BodyAnatomy.View view) {
        return view != null && view.present() && !view.inherited() && SHAPE.equals(view.shape());
    }
    public static void register() {
        BodyMorphs.registerShape(new MorphShape(SHAPE, Set.copyOf(SITES), Claws::supportsGrowth,
                MorphRate.NONE, player -> false));
        net.minecraft.registry.Registry.register(net.minecraft.registry.Registries.STATUS_EFFECT, BodyParts.id("growing_claws"), GROWING);
    }
    public static boolean supportsGrowth(PlayerEntity player) {
        return Stretchers.originalBody(player) || sscextras.config.SscExtrasGameRules.clawGrowthWhitelisted(player);
    }
    public static List<Identifier> present(PlayerEntity player) {
        var anatomy = BodyAnatomy.resolve(player);
        return SITES.stream().filter(part -> anatomy.get(part).present()).toList();
    }
    /** Cheap prefilter; resolved anatomy still decides whether each saved addition is visible. */
    public static boolean hasAdditions(PlayerEntity player) {
        return hasAdditions(player, SITES);
    }
    private static boolean hasAdditions(PlayerEntity player, List<Identifier> sites) {
        if (!supportsGrowth(player)) return false;
        var state = BodyMorphState.get(player);
        return sites.stream().anyMatch(site -> {
            var entry = state.entry(site);
            return entry != null && SHAPE.equals(entry.shape()) && entry.growth() > 0;
        });
    }
    /** Visible added foot claws need open footwear; hand claws and dormant additions do not. */
    public static boolean hasFootAdditions(PlayerEntity player) {
        if (!hasAdditions(player, FOOT_SITES)) return false;
        var anatomy = BodyAnatomy.resolve(player);
        return FOOT_SITES.stream().map(anatomy::get).anyMatch(Claws::added);
    }
    /** Average visible growth of the three added claws on this paw; native claws keep their powers. */
    private static float growth(Map<Identifier, BodyAnatomy.View> anatomy, Identifier paw) {
        float total = 0;
        var sites = growthSites(paw);
        for (var site : sites) {
            var claw = anatomy.get(site);
            if (added(claw)) total += claw.growth();
        }
        return total / sites.size();
    }
    /** The physical main arm determines both attack and mining progress. */
    public static float handGrowth(PlayerEntity player) {
        if (!supportsGrowth(player) || player.isSpectator() || !EmptySlot.bareMainHand(player)) return 0;
        var hand = player.getMainArm() == Arm.LEFT ? BodyParts.LEFT_HAND : BodyParts.RIGHT_HAND;
        return growth(BodyAnatomy.resolve(player), hand);
    }
    /** One continuously scaled bonus, evaluated inside the native attack. */
    public static double attackBonus(PlayerEntity player) {
        return EmptySlot.isBare(player.getMainHandStack()) ? 3 * (double)handGrowth(player) : 0;
    }
    /** Native harvest/loot behavior, with independent 1..2 bare-hand mining speed. */
    public static ItemStack tool(PlayerEntity player) {
        float growth = handGrowth(player);
        if (growth <= 0) return ItemStack.EMPTY;
        return Infusions.naturalTool(growth >= 1 ? Items.STONE_PICKAXE
                : growth >= .5f ? Items.WOODEN_PICKAXE : Items.STICK, 1 + growth);
    }
    public static float knockbackReduction(PlayerEntity player) {
        if (!hasAdditions(player) || player.isSpectator()) return 0;
        var anatomy = BodyAnatomy.resolve(player);
        return .125f * (growth(anatomy, BodyParts.LEFT_FOOT) + growth(anatomy, BodyParts.RIGHT_FOOT));
    }
    public static boolean grow(PlayerEntity player) {
        return GROWING.start(player);
    }
    private static Map<Identifier, Identifier> growthTargets(PlayerEntity player) {
        if (!supportsGrowth(player)) return Map.of();
        var anatomy = BodyAnatomy.resolve(player);
        var targets = new LinkedHashMap<Identifier, Identifier>();
        for (var paw : BodyParts.PAWS) {
            boolean clawed = BodyParts.builtinClaws(paw).stream().map(anatomy::get).anyMatch(view -> view.present() && !added(view));
            if (!clawed) for (var site : growthSites(paw)) {
                if (anatomy.get(site).growth() < 1) targets.put(site, SHAPE);
            }
        }
        return targets;
    }
}
