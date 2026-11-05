package sscextras.player;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.advancement.criterion.Criteria;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.particle.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.stat.Stats;
import net.minecraft.util.*;
import net.minecraft.world.event.GameEvent;

/** Shared targeted feeding boundary and one-serving presentation/inventory operations. */
public final class PlayerConsumption {
    @FunctionalInterface public interface Serving {
        boolean apply(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand);
    }
    private PlayerConsumption() { }
    public static void registerSneakUse(Item item, Serving serving) {
        UseEntityCallback.EVENT.register((actor, world, hand, entity, hit) -> {
            if (!actor.isSneaking() || !(entity instanceof PlayerEntity target) || !actor.getStackInHand(hand).isOf(item)) return ActionResult.PASS;
            if (world.isClient) return ActionResult.SUCCESS;
            // Claim rejected target clicks as well, so they cannot fall back to self-use.
            return actor instanceof ServerPlayerEntity user && target instanceof ServerPlayerEntity other && serving.apply(user, other, hand)
                    ? ActionResult.SUCCESS : ActionResult.FAIL;
        });
    }
    public static boolean valid(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand, Item item) {
        return actor.getStackInHand(hand).isOf(item) && !actor.isSpectator() && !target.isSpectator()
                && actor.isAlive() && target.isAlive() && actor.getWorld() == target.getWorld() && actor.squaredDistanceTo(target) <= 36;
    }
    public static void eaten(net.minecraft.entity.LivingEntity actor, ServerPlayerEntity target, ItemStack held) {
        Criteria.CONSUME_ITEM.trigger(target, held);
        target.incrementStat(Stats.USED.getOrCreateStat(held.getItem()));
        target.emitGameEvent(GameEvent.EAT);
        if (actor != target) {
            var mouth = target.getEyePos().add(target.getRotationVec(1).multiply(.25));
            target.getServerWorld().spawnParticles(new ItemStackParticleEffect(ParticleTypes.ITEM, held.copyWithCount(1)),
                    mouth.x, mouth.y - .15, mouth.z, 16, .12, .08, .12, .01);
        }
    }
    /** The actor owns the stack/remainder; creative retention is chosen by the item policy. */
    public static void exchange(ServerPlayerEntity actor, Hand hand, ItemStack output, boolean retainCreative) {
        var held = actor.getStackInHand(hand);
        if (!actor.isCreative() || !retainCreative) {
            held.decrement(1);
            if (held.isEmpty()) actor.setStackInHand(hand, output);
            else if (!output.isEmpty()) actor.getInventory().offerOrDrop(output);
        }
        actor.getInventory().markDirty(); actor.currentScreenHandler.sendContentUpdates();
    }
}
