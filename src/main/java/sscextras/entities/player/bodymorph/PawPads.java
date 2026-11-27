package sscextras.entities.player.bodymorph;

import java.util.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBodyType;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.entities.drakes.EarthenDrake;
import sscextras.entities.drakes.StableDrakeEntity;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.entities.player.training.TrainerMorphs;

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
        return FormUtils.getPlayerForm(player).getBodyType() == PlayerFormBodyType.NORMAL
                || sscextras.config.SscExtrasGameRules.pawpadGrowthWhitelisted(player);
    }
    public static List<Identifier> present(PlayerEntity player) {
        var anatomy = BodyAnatomy.resolve(player);
        return BodyParts.PADS.stream().filter(part -> anatomy.get(part).present()).toList();
    }
    public static float growth(PlayerEntity player, Identifier part) {
        var view = BodyAnatomy.part(player, part); return view == null ? 0 : view.growth();
    }
    /** Bean and mold contributions already merge in resolved anatomy; native forms keep their powers. */
    public static float footGrowth(PlayerEntity player) {
        if (player.isSpectator()) return 0;
        var anatomy = BodyAnatomy.resolve(player);
        float total = 0;
        for (var foot : BodyParts.FEET) {
            var pad = anatomy.get(BodyParts.pads(foot));
            if (pad.present() && (SHAPE.equals(pad.shape()) || TrainerMorphs.SHAPE.equals(pad.shape()))) total += pad.growth();
        }
        return total / 2;
    }
    public static float fallReduction(PlayerEntity player) { return .5f * footGrowth(player); }
    public static float knockbackReduction(PlayerEntity player) { return .25f * footGrowth(player); }
    public static boolean protectsFarmland(Entity entity) {
        return entity instanceof StableDrakeEntity || entity instanceof DrakeWorkerEntity
                || entity instanceof PlayerEntity player && (EarthenDrake.traitStage(player) >= 0 || MoldedDrake.active(player));
    }
    /** One roll per grounded native footstep. The plant keeps its own light, age and growth rules. */
    public static void till(net.minecraft.server.network.ServerPlayerEntity player, net.minecraft.util.math.BlockPos soil) {
        var world = player.getServerWorld();
        if (!player.isOnGround() || player.isSpectator() || player.hasVehicle() || player.getAbilities().flying
                || !(world.getBlockState(soil).getBlock() instanceof net.minecraft.block.FarmlandBlock)
                || EarthenDrake.traitStage(player) != 3 && !MoldedDrake.complete(player)) return;
        var pos = soil.up();
        var plant = world.getBlockState(pos);
        if (plant.getBlock() instanceof net.minecraft.block.PlantBlock && plant.hasRandomTicks() && world.random.nextInt(5) == 0)
            plant.randomTick(world, pos, world.random);
    }
    public static boolean grow(PlayerEntity player) {
        return GROWING.start(player);
    }
    /** The pad has one visible size; only the limb-owned contribution is recoverable. */
    public static int moldGrowth(PlayerEntity player, Identifier part, int molded) {
        var entry = BodyMorphState.get(player).entry(part);
        int retained = supportsGrowth(player) && entry != null && entry.shape().equals(SHAPE) ? entry.growth() : 0;
        if (supportsGrowth(player) && entry != null && entry.shape().equals(SHAPE) && entry.independentGrowth()) return retained;
        return Math.min(BodyMorphState.MAX_PROGRESS, molded + retained);
    }
    /** Preserve each visible pad independently before an operator changes its owning limb. */
    public static void preserveSize(PlayerEntity player, Collection<Identifier> paws) {
        if (player.getWorld().isClient || !supportsGrowth(player)) return;
        var anatomy = BodyAnatomy.resolve(player);
        for (var paw : paws) {
            var pad = BodyParts.pads(paw); var view = anatomy.get(pad);
            if (view.present() && !SHAPE.equals(view.shape()) && !TrainerMorphs.SHAPE.equals(view.shape())) continue;
            BodyMorphs.independentGrowth(player, Map.of(pad, SHAPE), Math.round(view.growth() * BodyMorphState.MAX_PROGRESS));
        }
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
