package sscextras.items.morph;

import sscextras.entities.player.Announce;
import java.util.*;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;
import sscextras.entities.player.PlayerConsumption;
import sscextras.entities.player.bodymorph.AnatomyGrowthEffect;
import sscextras.entities.player.bodymorph.BodyMorphState;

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
        PlayerConsumption.registerSneakUse(this, this::applyTo);
    }
    @Override public int getColor(ItemStack stack) { return hasColor(stack) ? DyeableItem.super.getColor(stack) : naturalColor; }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.EAT; }
    @Override public int getMaxUseTime(ItemStack stack) { return 32; }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        if (growthEffect().canGrow(user)) {
            user.setCurrentHand(hand);
            return TypedActionResult.consume(user.getStackInHand(hand));
        }
        if (!canExchangeColor(user, user.getStackInHand(hand))) return TypedActionResult.fail(user.getStackInHand(hand));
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
    /** Read-only dye admission on both sides; natural full anatomy cannot use an undyed item. */
    private boolean canExchangeColor(PlayerEntity player, ItemStack stack) {
        var present = sites(player);
        return !present.isEmpty() && (hasColor(stack)
                || present.stream().anyMatch(site -> BodyMorphState.get(player).appearance(site).dye() != null));
    }
    public final boolean applyTo(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand) {
        var held = actor.getStackInHand(hand);
        if (!PlayerConsumption.valid(actor, target, hand, this)) return false;
        var state = BodyMorphState.get(target);
        // Choose the operation from the body before use; completed anatomy only exchanges color.
        boolean dyed = hasColor(held), grown = growthEffect().canGrow(target);
        int growthStage = grown ? consumeGrowth(target) : -1;
        if (grown ? growthStage < 0 : !canExchangeColor(target, held)) return false;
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
            PlayerConsumption.eaten(actor, target, held);
            output = ItemStack.EMPTY;
        }
        state.sync(target);
        PlayerConsumption.exchange(actor, hand, output, grown);
        target.getWorld().playSound(null, target.getBlockPos(), grown ? SoundEvents.ENTITY_GENERIC_EAT : SoundEvents.ITEM_DYE_USE,
                target.getSoundCategory(), .7f, 1);
        String hint = grown ? "grown" + (growthStage > 0 ? "." + growthStage : "") : dyed ? "dyed" : "cleared";
        Announce.status(target, Text.translatable("message.ssc-extras." + name + "." + hint));
        return true;
    }
    private int consumeGrowth(ServerPlayerEntity target) {
        int stage = growthEffect().consumptionStage(target);
        if (!growthEffect().consume(target)) return -1;
        afterGrowth(target);
        // A first serving on partly molded anatomy can start only the timed course.
        return growthEffect().canGrow(target) ? Math.min(2, stage) : 3;
    }
    /** NPC serving after its visible bite. Growth only; never extracts or changes existing dye. */
    public final boolean feedGrowth(LivingEntity feeder, ServerPlayerEntity target, ItemStack serving) {
        if (!feeder.isAlive() || feeder.isSpectator() || !target.isAlive() || target.isSpectator()
                || feeder.getWorld() != target.getWorld() || feeder.squaredDistanceTo(target) > 4
                || !serving.isOf(this) || hasColor(serving) || !growthEffect().canGrow(target)) return false;
        int stage = consumeGrowth(target);
        if (stage < 0) return false;
        PlayerConsumption.eaten(feeder, target, serving);
        serving.decrement(1);
        BodyMorphState.get(target).sync(target);
        target.getWorld().playSound(null, target.getBlockPos(), SoundEvents.ENTITY_GENERIC_EAT,
                target.getSoundCategory(), .7f, 1);
        Announce.status(target, Text.translatable("message.ssc-extras." + name + ".grown" + (stage > 0 ? "." + stage : "")));
        return true;
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras." + name).formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras." + name + ".dye").formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.magic_beans.other").formatted(Formatting.DARK_PURPLE));
    }
}
