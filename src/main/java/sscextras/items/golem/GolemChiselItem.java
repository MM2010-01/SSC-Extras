package sscextras.items.golem;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import sscextras.entities.golem.Golem;
import sscextras.entities.petrification.PetrificationMining;
import sscextras.entities.petrification.StatueBodies;
import sscextras.entities.guardian.GuardianCombat;

/** A player-operated tool; the shared core manager still owns the soul and body. */
public final class GolemChiselItem extends Item {
    public static final int USE_TICKS = 60;
    private record Carving(int target, ItemStack core, ItemStack tool) { }
    private final Map<ServerPlayerEntity, Carving> carvings = new WeakHashMap<>();

    public GolemChiselItem() { super(new Settings().maxCount(1)); }
    @Override public int getMaxUseTime(ItemStack stack) { return USE_TICKS; }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.BRUSH; }

    public static boolean canTarget(Entity target) {
        var golem = Golem.of(target);
        return golem != null && target.isAlive() && !target.isSpectator() && golem.corePresent();
    }
    public ActionResult use(PlayerEntity actor, Entity target, Hand hand) {
        var tool = actor.getStackInHand(hand);
        if (!tool.isOf(this) || actor == target || !canTarget(target)) return ActionResult.PASS;
        if (!canWork(actor, tool) || actor.isUsingItem() || actor.getWorld() != target.getWorld()) return ActionResult.FAIL;
        if (actor instanceof ServerPlayerEntity user) {
            var hit = PetrificationMining.toolHit(user);
            var core = installedCore(target);
            if (hit == null || hit.getEntity() != target || core.isEmpty()) return ActionResult.FAIL;
            carvings.put(user, new Carving(target.getId(), core, tool));
            actor.setCurrentHand(hand);
        }
        return ActionResult.SUCCESS;
    }

    private static boolean canWork(PlayerEntity player, ItemStack tool) {
        return player.isAlive() && !player.isSpectator() && GuardianCombat.canUse(player, tool) && !StatueBodies.locked(player);
    }
    private static ItemStack installedCore(Entity target) {
        var golem = Golem.of(target);
        return golem != null && golem.canChiselCore() ? golem.installedCore() : ItemStack.EMPTY;
    }
    private Entity currentTarget(ServerPlayerEntity player, ItemStack tool) {
        var carving = carvings.get(player);
        if (carving == null || carving.tool != tool || !canWork(player, tool)) return null;
        var hit = PetrificationMining.toolHit(player);
        if (hit == null || hit.getEntity().getId() != carving.target) return null;
        return installedCore(hit.getEntity()) == carving.core ? hit.getEntity() : null;
    }
    public static void playStrike(World world, Vec3d at) {
        world.playSound(null, at.x, at.y, at.z, SoundEvents.ENTITY_VILLAGER_WORK_MASON, SoundCategory.NEUTRAL, .7f, .85f);
    }
    @Override public void usageTick(World world, LivingEntity user, ItemStack stack, int remaining) {
        if (!(user instanceof ServerPlayerEntity player)) return;
        var target = currentTarget(player, stack);
        if (target == null) player.stopUsingItem();
        else if ((USE_TICKS - remaining) % 12 == 0) playStrike(world, target.getBoundingBox().getCenter());
    }
    @Override public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remaining) {
        if (user instanceof ServerPlayerEntity player) carvings.remove(player);
    }
    @Override public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
        if (!(user instanceof ServerPlayerEntity player) || !player.isUsingItem() || player.getItemUseTimeLeft() != 0) return stack;
        var target = currentTarget(player, stack);
        carvings.remove(player);
        var golem = Golem.of(target);
        if (golem != null && golem.chiselCore(player)) {
            world.playSound(null, target.getBlockPos(), SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 1, 1.2f);
        }
        return stack;
    }

    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.golem_chisel"));
    }
}
