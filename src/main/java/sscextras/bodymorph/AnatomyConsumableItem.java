package sscextras.bodymorph;

import java.util.*;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;

/** Shared one-item anatomy growth/dye exchange. BodyMorphState owns all body changes. */
public abstract class AnatomyConsumableItem extends Item implements DyeableItem {
    private final String name;
    private final int naturalColor;
    protected AnatomyConsumableItem(String name, int naturalColor) {
        super(new Settings()); this.name = name; this.naturalColor = naturalColor;
    }
    protected abstract List<Identifier> sites(PlayerEntity player);
    /** Return true only after starting a growth buff; never reset existing growth or its timer. */
    protected abstract boolean grow(PlayerEntity player);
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
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        if (world.isClient) return TypedActionResult.success(user.getStackInHand(hand));
        return user instanceof ServerPlayerEntity player && applyTo(player, player, hand)
                ? TypedActionResult.consume(user.getStackInHand(hand)) : TypedActionResult.fail(user.getStackInHand(hand));
    }
    public final boolean applyTo(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand) {
        var held = actor.getStackInHand(hand);
        if (!held.isOf(this) || actor.isSpectator() || target.isSpectator() || !actor.isAlive() || !target.isAlive()
                || actor.getWorld() != target.getWorld() || actor.squaredDistanceTo(target) > 36) return false;
        var state = BodyMorphState.get(target);
        boolean dyed = hasColor(held), grown = grow(target);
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
        if (grown) output = ItemStack.EMPTY;
        state.sync(target);
        if (!actor.isCreative() || !grown) {
            held.decrement(1);
            if (held.isEmpty()) actor.setStackInHand(hand, output);
            else if (!output.isEmpty()) actor.getInventory().offerOrDrop(output);
        }
        actor.getInventory().markDirty(); actor.currentScreenHandler.sendContentUpdates();
        target.getWorld().playSound(null, target.getBlockPos(), SoundEvents.ITEM_DYE_USE, target.getSoundCategory(), .7f, 1);
        target.sendMessage(Text.translatable("message.ssc-extras." + name + "." + (grown ? "grown" : dyed ? "dyed" : "cleared")), true);
        return true;
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras." + name).formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.magic_beans.other").formatted(Formatting.DARK_PURPLE));
    }
}
