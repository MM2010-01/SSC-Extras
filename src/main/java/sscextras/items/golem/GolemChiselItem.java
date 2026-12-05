package sscextras.items.golem;

import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.PotionUtil;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import sscextras.entities.golem.Golem;
import sscextras.entities.guardian.CarvedBody;
import sscextras.entities.petrification.Petrification;
import sscextras.entities.petrification.PetrificationMining;
import sscextras.entities.player.PlayerConsumption;
import sscextras.entities.player.bodymorph.MorphTraining;
import sscextras.events.farm.FarmLabor;

/** A player-operated tool; the shared core manager still owns the soul and body. */
public final class GolemChiselItem extends HeldEntityTool {
    public static final int CARVE_TICKS = 60;
    public static final int EXTRACT_TICKS = 20;
    public GolemChiselItem() { super(CARVE_TICKS); }
    @Override public ActionResult use(PlayerEntity actor, Entity target, Hand hand) {
        var bottle = actor.getOffHandStack();
        if (hand != Hand.MAIN_HAND || !actor.getMainHandStack().isOf(this) || !bottle.isOf(Items.POTION)
                || !(target instanceof LivingEntity body))
            return super.use(actor, target, hand);
        var potion = PotionUtil.getPotion(bottle);
        if (potion != Petrification.POTION && potion != MorphTraining.POTION) return super.use(actor, target, hand);
        var golem = Golem.of(target);
        if (golem == null || !golem.drake()) return super.use(actor, target, hand);
        if (actor == target || !target.isAlive() || target.isSpectator() || !canBegin(actor, target, actor.getMainHandStack()))
            return ActionResult.FAIL;
        if (actor instanceof ServerPlayerEntity user) {
            if (!inReach(user, target)) return ActionResult.FAIL;
            boolean seal = potion == Petrification.POTION;
            if (golem.eyeless() != seal) {
                golem.eyeless(seal);
                PlayerConsumption.exchange(user, Hand.OFF_HAND, Items.GLASS_BOTTLE.getDefaultStack(), false);
                FarmLabor.cancelEyeService(body);
                playStrike(user.getWorld(), target.getEyePos());
            }
        } else if (actor.getWorld().isClient) finishEyeClick();
        return ActionResult.SUCCESS;
    }
    @Environment(EnvType.CLIENT)
    private static void finishEyeClick() {
        // Holding Use after the bottle empties would start extracting the core.
        net.minecraft.client.MinecraftClient.getInstance().options.useKey.setPressed(false);
    }
    @Override protected int holdTicks(ItemStack required) { return required.isEmpty() ? CARVE_TICKS : EXTRACT_TICKS; }
    @Override protected boolean eligible(Entity target) { return canTarget(target); }
    public static boolean canTarget(Entity target) {
        var golem = Golem.of(target);
        return golem != null && target.isAlive() && !target.isSpectator() && golem.corePresent() || CarvedBody.canCarve(target);
    }
    @Override protected ItemStack required(ServerPlayerEntity user, Entity target) {
        var golem = Golem.of(target);
        return golem != null && golem.canChiselCore() ? golem.installedCore() : ItemStack.EMPTY;
    }
    @Override protected boolean canStartWith(ServerPlayerEntity user, Entity target, ItemStack required) {
        return !required.isEmpty() || CarvedBody.canCarve(user, target);
    }
    @Override protected boolean stillAvailable(ServerPlayerEntity user, Entity target, ItemStack initial) {
        return initial.isEmpty() ? CarvedBody.canCarve(user, target) : super.stillAvailable(user, target, initial);
    }
    @Override protected boolean canStartAt(ServerPlayerEntity user, Entity target) { return inReach(user, target); }
    @Override public boolean inReach(ServerPlayerEntity user, Entity target) {
        double reach = PetrificationMining.toolReach(user);
        return squaredHitboxDistance(user, target) <= reach * reach;
    }
    public static void playStrike(World world, Vec3d at) {
        world.playSound(null, at.x, at.y, at.z, SoundEvents.ENTITY_VILLAGER_WORK_MASON, SoundCategory.NEUTRAL, .7f, .85f);
    }
    @Override protected void pulse(ServerPlayerEntity user, Entity target, int elapsed) {
        if (elapsed % 12 == 0) {
            user.swingHand(user.getActiveHand(), true);
            playStrike(user.getWorld(), target.getBoundingBox().getCenter());
        }
    }
    @Override protected void complete(ServerPlayerEntity user, Entity target, ItemStack core) {
        if (core.isEmpty() ? CarvedBody.carve(user, target) : Golem.of(target).chiselCore(user))
            user.getWorld().playSound(null, target.getBlockPos(), SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 1, 1.2f);
    }

    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.golem_chisel"));
        lines.add(Text.translatable("tooltip.ssc-extras.golem_chisel.carve"));
    }
}
