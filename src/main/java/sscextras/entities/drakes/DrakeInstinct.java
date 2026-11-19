package sscextras.entities.drakes;

import io.github.apace100.apoli.power.factory.condition.ConditionFactory;
import io.github.apace100.apoli.registry.ApoliRegistries;
import io.github.apace100.calio.data.SerializableData;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.entities.player.instinct.CreatureInstinct;
import sscextras.structures.drakes.DrakeStableLayout;
import sscextras.structures.drakes.DrakeStablePiece;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.drakes.DrakeSoulbinding;

public final class DrakeInstinct {
    private static final float INSTINCT_COST = 5.0f;

    private DrakeInstinct() { }

    public static float costMultiplier(PlayerEntity player) {
        int stage = EarthenDrake.stage(player);
        if (stage >= 0) return stage < 3 ? INSTINCT_COST : 1;
        if (FormUtils.getPlayerForm(player) != RegPlayerForms.ORIGINAL_SHIFTER) return 1;
        var target = CreatureInstinct.getTarget(player);
        if (target != null) return target.getFormGroup() == EarthenDrake.GROUP ? INSTINCT_COST : 1;
        var curse = EffectManager.getTransformativeEffect(player);
        return curse != null && curse.getTransformativeEffectType() == EarthenDrake.CURSE ? INSTINCT_COST : 1;
    }

    public static float stallGain(PlayerEntity player, float amount) {
        if (amount <= 0 || !(player.getWorld() instanceof ServerWorld world)) return amount;
        int stage = EarthenDrake.stage(player);
        if (stage == 3) return amount;
        if (stage >= 0 && DrakeSoulbinding.drakeSoul(player)) amount *= 2;
        if (stage < 0) {
            var form = FormUtils.getPlayerForm(player);
            var target = CreatureInstinct.getTarget(player);
            var curse = EffectManager.getTransformativeEffect(player);
            if (sscextras.entities.player.SscForms.stage(form) >= 0 || !(target != null && target.getFormGroup() == EarthenDrake.GROUP
                    || target == null && curse != null && curse.getTransformativeEffectType() == EarthenDrake.CURSE)) return amount;
        }
        var claim = DrakeOutpostOwnership.claim(player);
        if (claim != null && claim.world.equals(world.getRegistryKey()) && insideStall(claim.stable, player.getPos())) return amount * 1.5f;
        var outpost = world.getRegistryManager().get(RegistryKeys.STRUCTURE).get(new Identifier("minecraft", "pillager_outpost"));
        var mansion = world.getRegistryManager().get(RegistryKeys.STRUCTURE).get(new Identifier("minecraft", "mansion"));
        for (var start : world.getStructureAccessor().getStructureStarts(new ChunkPos(player.getBlockPos()), structure -> structure == outpost || structure == mansion))
            for (var piece : start.getChildren())
                if (piece instanceof DrakeStablePiece && insideStall(piece.getBoundingBox(), player.getPos())) return amount * 1.5f;
        return amount;
    }

    private static boolean insideStall(BlockBox box, Vec3d pos) {
        double x = pos.x - box.getMinX();
        return x >= 1 && x < box.getBlockCountX() - 1 && x % 7 >= 1
                && (DrakeStableLayout.facingRows(box)
                    ? pos.z >= box.getMinZ() + 1 && pos.z < box.getMinZ() + 9
                        || pos.z >= box.getMinZ() + 18 && pos.z < box.getMaxZ()
                    : pos.z >= box.getMinZ() + 4 && pos.z < box.getMaxZ())
                && pos.y >= box.getMinY() + 1 && pos.y < box.getMinY() + 5;
    }

    /** Physical mud contact, including mud's fractional collision surface. */
    public static boolean onMud(net.minecraft.entity.LivingEntity entity) {
        return entity.isOnGround() && !entity.hasVehicle() && entity.getWorld().getBlockState(
                net.minecraft.util.math.BlockPos.ofFloored(entity.getX(),entity.getBoundingBox().minY-.05,entity.getZ()))
                .isOf(net.minecraft.block.Blocks.MUD);
    }
    public static boolean mudTraining(net.minecraft.entity.LivingEntity entity) {
        if (!(entity instanceof PlayerEntity player) || !onMud(player)) return false;
        return EarthenDrake.stage(player)>=0 || sscextras.entities.player.bodymorph.MoldedDrake.active(player)
                || sscextras.items.morph.Stretchers.originalBody(player) && (sscextras.items.trainer.QuadrupedalTrainer.equipment(player)!=0
                    || !sscextras.items.morph.Stretchers.SNOUT.equipped(player).isEmpty()
                    || !sscextras.items.morph.Stretchers.SPINE.equipped(player).isEmpty()
                    || !sscextras.items.morph.Stretchers.NECK.equipped(player).isEmpty());
    }

    public static void register() {
        var mud=new ConditionFactory<Entity>(EarthenDrake.id("mud_instinct"),new SerializableData(),
                (data,entity)->entity instanceof PlayerEntity player && canGain(player) && onMud(player));
        Registry.register(ApoliRegistries.ENTITY_CONDITION,mud.getSerializerId(),mud);
        var claws = new ConditionFactory<Entity>(EarthenDrake.id("claw_instinct"), new SerializableData(),
                (data, entity) -> entity instanceof PlayerEntity player && canGain(player)
                        && sscextras.items.inventory.EmptySlot.bareMainHand(player));
        Registry.register(ApoliRegistries.ENTITY_CONDITION, claws.getSerializerId(), claws);
        var quadruped = new ConditionFactory<Entity>(EarthenDrake.id("quadruped_instinct"), new SerializableData(),
                (data, entity) -> entity instanceof PlayerEntity player && canGain(player)
                        && player.isOnGround() && !player.hasVehicle() && EarthenDrake.onAllFours(player));
        Registry.register(ApoliRegistries.ENTITY_CONDITION, quadruped.getSerializerId(), quadruped);
        var ridden = new ConditionFactory<Entity>(EarthenDrake.id("ridden_drake"), new SerializableData(),
                (data, entity) -> entity instanceof PlayerEntity player && EarthenDrake.stage(player) == 2 && player.hasPassengers());
        Registry.register(ApoliRegistries.ENTITY_CONDITION, ridden.getSerializerId(), ridden);
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (hand == Hand.MAIN_HAND && canGain(player) && player.canModifyBlocks()
                    && sscextras.items.inventory.EmptySlot.bareMainHand(player)) {
                var block = world.getBlockState(pos);
                if (!block.isAir() && block.getHardness(world, pos) >= 0) {
                    InstinctUtils.addInstinctEffect(player, new InstinctUtils.InstinctEffect(new net.minecraft.util.Identifier("ssc-extras:drake_dig"), 0.8f, 1), true);
                }
            }
            return ActionResult.PASS;
        });
    }

    public static void pet(PlayerEntity player) {
        if (!player.getWorld().isClient && EarthenDrake.stage(player) < 3 && canGain(player))
            InstinctUtils.addInstinctEffect(player, new InstinctUtils.InstinctEffect(new net.minecraft.util.Identifier("ssc-extras:drake_pet"), .5f, 1), true);
    }

    public static void handFed(PlayerEntity player) {
        if (!player.getWorld().isClient && EarthenDrake.stage(player) <= 1 && canGain(player))
            InstinctUtils.addInstinctEffect(player, new InstinctUtils.InstinctEffect(new net.minecraft.util.Identifier("ssc-extras:drake_hand_fed"), 2, 1), true);
    }

    private static boolean canGain(PlayerEntity player) {
        return !InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false) && EarthenDrake.stage(player) >= 0
                && CreatureInstinct.canGain(player, EarthenDrake.CURSE);
    }
}
