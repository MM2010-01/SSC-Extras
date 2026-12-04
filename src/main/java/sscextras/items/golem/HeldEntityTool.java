package sscextras.items.golem;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import sscextras.entities.guardian.GuardianCombat;
import sscextras.entities.petrification.PetrificationMining;
import sscextras.entities.petrification.StatueBodies;

/** Server-owned held use on one entity. The subclass supplies eligibility and commits once. */
public abstract class HeldEntityTool extends Item {
    public interface Progress {
        int coreToolBar();
        void coreToolBar(int pixels);
    }
    private record Hold(int targetId, UUID targetUuid, ItemStack tool, ItemStack required, int ticks) { }
    private final Map<ServerPlayerEntity, Hold> holds = new WeakHashMap<>();
    private final int duration;

    protected HeldEntityTool(int duration) {
        super(new Settings().maxCount(1));
        this.duration = duration;
    }
    @Override public int getMaxUseTime(ItemStack stack) { return duration; }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.NONE; }
    @Environment(EnvType.CLIENT)
    @Override public boolean isItemBarVisible(ItemStack stack) { return sscextras.client.GuardianClient.coreToolBar(stack) >= 0; }
    @Environment(EnvType.CLIENT)
    @Override public int getItemBarStep(ItemStack stack) { return Math.max(0, sscextras.client.GuardianClient.coreToolBar(stack)); }
    @Environment(EnvType.CLIENT)
    @Override public int getItemBarColor(ItemStack stack) {
        return MathHelper.hsvToRgb(getItemBarStep(stack) / (13f * 3), 1, 1);
    }
    protected int holdTicks(ItemStack required) { return duration; }
    protected abstract boolean eligible(Entity target);
    protected abstract ItemStack required(ServerPlayerEntity user, Entity target);
    /** Carving a new socket can start without a consumable or an installed stack. */
    protected boolean canStartWith(ServerPlayerEntity user, Entity target, ItemStack required) { return !required.isEmpty(); }
    protected abstract boolean inReach(ServerPlayerEntity user, Entity target);
    protected boolean canStartAt(ServerPlayerEntity user, Entity target) {
        return aimingAt(user, target) && inReach(user, target);
    }
    protected abstract void pulse(ServerPlayerEntity user, Entity target, int elapsed);
    protected abstract void complete(ServerPlayerEntity user, Entity target, ItemStack required);
    protected boolean start(ServerPlayerEntity user, Entity target, Hand hand) { return true; }
    protected boolean stillAvailable(ServerPlayerEntity user, Entity target, ItemStack initial) {
        return required(user, target) == initial;
    }
    protected static boolean aimingAt(PlayerEntity user, Entity target) {
        var hit = PetrificationMining.toolHit(user);
        return hit != null && hit.getEntity() == target;
    }
    /** The gap between the two bodies must stay strictly below one block throughout a close-range use. */
    protected static boolean inContactRange(PlayerEntity user, Entity target) {
        return squaredHitboxDistance(user, target) < 1 && user.canSee(target);
    }
    protected static double squaredHitboxDistance(Entity user, Entity target) {
        var a = user.getBoundingBox();
        var b = target.getBoundingBox();
        double dx = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double dy = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double dz = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return dx * dx + dy * dy + dz * dz;
    }
    protected boolean canWork(PlayerEntity user, ItemStack tool) {
        return user.isAlive() && !user.isSpectator() && GuardianCombat.canUse(user, tool) && !StatueBodies.locked(user);
    }
    protected boolean canBegin(PlayerEntity actor, Entity target, ItemStack tool) {
        return canWork(actor, tool) && !actor.isUsingItem() && actor.getWorld() == target.getWorld();
    }
    public ActionResult use(PlayerEntity actor, Entity target, Hand hand) {
        var tool = actor.getStackInHand(hand);
        if (!tool.isOf(this) || actor == target || !eligible(target)) return ActionResult.PASS;
        if (!canBegin(actor, target, tool)) return ActionResult.FAIL;
        if (actor instanceof ServerPlayerEntity user) {
            var required = required(user, target);
            if (!canStartWith(user, target, required) || !canStartAt(user, target) || !start(user, target, hand))
                return ActionResult.FAIL;
            holds.put(user, new Hold(target.getId(), target.getUuid(), tool, required, holdTicks(required)));
            ((Progress)user).coreToolBar(0);
            user.setCurrentHand(hand);
        }
        return ActionResult.SUCCESS;
    }
    private Entity currentTarget(ServerPlayerEntity user, ItemStack tool, Hold hold) {
        if (hold == null || hold.tool != tool || user.getStackInHand(user.getActiveHand()) != tool || !canWork(user, tool)) return null;
        var target = user.getWorld().getEntityById(hold.targetId);
        return target != null && hold.targetUuid.equals(target.getUuid()) && target.isAlive() && !target.isRemoved()
                && eligible(target) && inReach(user, target) && stillAvailable(user, target, hold.required) ? target : null;
    }
    @Override public final void usageTick(World world, LivingEntity actor, ItemStack stack, int remaining) {
        if (!(actor instanceof ServerPlayerEntity user)) return;
        var hold = holds.get(user);
        var target = currentTarget(user, stack, hold);
        if (target == null) { user.stopUsingItem(); return; }
        int elapsed = duration - remaining;
        pulse(user, target, elapsed);
        if (hold.ticks < duration && elapsed + 1 == hold.ticks) {
            user.stopUsingItem();
            complete(user, target, hold.required);
        } else if (elapsed + 1 < hold.ticks) {
            ((Progress)user).coreToolBar(13 * (elapsed + 1) / hold.ticks);
        }
    }
    @Override public final void onStoppedUsing(ItemStack stack, World world, LivingEntity actor, int remaining) {
        if (actor instanceof ServerPlayerEntity user) {
            holds.remove(user);
            ((Progress)user).coreToolBar(-1);
        }
    }
    @Override public final ItemStack finishUsing(ItemStack stack, World world, LivingEntity actor) {
        if (actor instanceof ServerPlayerEntity user && user.isUsingItem() && user.getItemUseTimeLeft() == 0) {
            var hold = holds.remove(user);
            var target = currentTarget(user, stack, hold);
            ((Progress)user).coreToolBar(-1);
            if (target != null) {
                var hand = user.getActiveHand();
                complete(user, target, hold.required);
                // A body transfer can replace the whole inventory during vanilla's finishUsing call.
                return user.getStackInHand(hand);
            }
        }
        return stack;
    }
}
