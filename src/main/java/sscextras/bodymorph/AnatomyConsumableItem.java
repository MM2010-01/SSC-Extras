package sscextras.bodymorph;

import java.util.*;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.advancement.criterion.Criteria;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.particle.ItemStackParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;

/** Shared one-item anatomy growth/dye exchange. BodyMorphState owns all body changes. */
public abstract class AnatomyConsumableItem extends Item implements DyeableItem {
    private final String name;
    private final int naturalColor;
    protected AnatomyConsumableItem(String name, int naturalColor) {
        super(new Settings()); this.name = name; this.naturalColor = naturalColor;
    }
    protected abstract List<Identifier> sites(PlayerEntity player);
    protected abstract AnatomyGrowthEffect growthEffect();
    /** Feature-specific reconciliation after a serving; anatomy still belongs to BodyMorphState. */
    protected void afterGrowth(PlayerEntity player) { }
    protected final void registerUses() {
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(this));
        UseEntityCallback.EVENT.register((actor, world, hand, entity, hit) -> {
            if (!actor.isSneaking() || !(entity instanceof PlayerEntity target) || !actor.getStackInHand(hand).isOf(this)) return ActionResult.PASS;
            if (world.isClient) return ActionResult.SUCCESS;
            // Claim failures too, preventing the same targeted click from falling back to self-use.
            return actor instanceof ServerPlayerEntity user && target instanceof ServerPlayerEntity other && applyTo(user, other, hand)
                    ? ActionResult.SUCCESS : ActionResult.FAIL;
        });
    }
    @Override public int getColor(ItemStack stack) { return hasColor(stack) ? DyeableItem.super.getColor(stack) : naturalColor; }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.EAT; }
    @Override public int getMaxUseTime(ItemStack stack) { return 32; }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        if (growthEffect().canGrow(user)) {
            user.setCurrentHand(hand);
            return TypedActionResult.consume(user.getStackInHand(hand));
        }
        if (world.isClient) return TypedActionResult.success(user.getStackInHand(hand));
        return user instanceof ServerPlayerEntity player && applyTo(player, player, hand)
                ? TypedActionResult.consume(user.getStackInHand(hand)) : TypedActionResult.fail(user.getStackInHand(hand));
    }
    @Override public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
        if (user instanceof ServerPlayerEntity player && player.isUsingItem()
                && player.getActiveItem() == stack && player.getStackInHand(player.getActiveHand()) == stack
                && growthEffect().canGrow(player)) {
            var hand = player.getActiveHand();
            applyTo(player, player, hand);
            return player.getStackInHand(hand);
        }
        return stack;
    }
    public final boolean applyTo(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand) {
        var held = actor.getStackInHand(hand);
        if (!held.isOf(this) || actor.isSpectator() || target.isSpectator() || !actor.isAlive() || !target.isAlive()
                || actor.getWorld() != target.getWorld() || actor.squaredDistanceTo(target) > 36) return false;
        var state = BodyMorphState.get(target);
        int growthStage = growthEffect().consumptionStage(target);
        boolean dyed = hasColor(held), grown = growthEffect().consume(target);
        if (grown) {
            afterGrowth(target);
            // A first bean on partially molded pads may start only the buff, even above 75%.
            growthStage = growthEffect().canGrow(target) ? Math.min(2, growthStage) : 3;
        }
        var sites = sites(target);
        if (sites.isEmpty()) return false;
        var output = held.copyWithCount(1);
        if (dyed) {
            for (var site : sites) state.appearance(site, new BodyMorphState.Appearance(getColor(held), state.appearance(site).texture()));
            removeColor(output);
        } else if (!grown) {
            var colors = new LinkedHashSet<Integer>();
            for (var site : sites) if (state.appearance(site).dye() != null) colors.add(state.appearance(site).dye());
            if (colors.isEmpty()) return false;
            // One item carries one color; extract distinct colors in stable anatomical order.
            int color = colors.iterator().next(); setColor(output, color);
            for (var site : sites) if (Objects.equals(state.appearance(site).dye(), color))
                state.appearance(site, new BodyMorphState.Appearance(null, state.appearance(site).texture()));
        }
        if (grown) {
            Criteria.CONSUME_ITEM.trigger(target, held);
            target.incrementStat(Stats.USED.getOrCreateStat(this));
            target.emitGameEvent(GameEvent.EAT);
            if (actor != target) {
                var mouth = target.getEyePos().add(target.getRotationVec(1).multiply(.25));
                target.getServerWorld().spawnParticles(new ItemStackParticleEffect(ParticleTypes.ITEM, held.copyWithCount(1)),
                        mouth.x, mouth.y - .15, mouth.z, 16, .12, .08, .12, .01);
            }
            output = ItemStack.EMPTY;
        }
        state.sync(target);
        if (!actor.isCreative() || !grown) {
            held.decrement(1);
            if (held.isEmpty()) actor.setStackInHand(hand, output);
            else if (!output.isEmpty()) actor.getInventory().offerOrDrop(output);
        }
        actor.getInventory().markDirty(); actor.currentScreenHandler.sendContentUpdates();
        target.getWorld().playSound(null, target.getBlockPos(), grown ? SoundEvents.ENTITY_GENERIC_EAT : SoundEvents.ITEM_DYE_USE,
                target.getSoundCategory(), .7f, 1);
        String hint = grown ? "grown" + (growthStage > 0 ? "." + growthStage : "") : dyed ? "dyed" : "cleared";
        target.sendMessage(Text.translatable("message.ssc-extras." + name + "." + hint), true);
        return true;
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras." + name).formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.magic_beans.other").formatted(Formatting.DARK_PURPLE));
    }
}
