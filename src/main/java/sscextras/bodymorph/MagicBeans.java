package sscextras.bodymorph;

import java.util.*;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.recipe.*;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;

/** The stack carries one removable dye charge. All anatomy is owned by BodyMorphState. */
public final class MagicBeans extends Item implements DyeableItem {
    public static final MagicBeans ITEM = new MagicBeans();
    public static final RecipeSerializer<MagicBeansDyeRecipe> DYE_RECIPE = new SpecialRecipeSerializer<>(MagicBeansDyeRecipe::new);
    private MagicBeans() { super(new Settings()); }
    public static void register() {
        PawPads.register();
        Registry.register(Registries.ITEM, BodyParts.id("magic_beans"), ITEM);
        Registry.register(Registries.RECIPE_SERIALIZER, BodyParts.id("magic_beans_dye"), DYE_RECIPE);
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(ITEM));
        UseEntityCallback.EVENT.register((actor, world, hand, entity, hit) -> {
            if (!actor.isSneaking() || !(entity instanceof PlayerEntity target) || !actor.getStackInHand(hand).isOf(ITEM)) return ActionResult.PASS;
            if (world.isClient) return ActionResult.SUCCESS;
            // Claim failed target interactions too, preventing a fallback self-use on the same click.
            return actor instanceof ServerPlayerEntity user && target instanceof ServerPlayerEntity other && apply(user, other, hand)
                    ? ActionResult.SUCCESS : ActionResult.FAIL;
        });
    }
    @Override public int getColor(ItemStack stack) { return hasColor(stack) ? DyeableItem.super.getColor(stack) : 0xd6a1ae; }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        if (world.isClient) return TypedActionResult.success(user.getStackInHand(hand));
        return user instanceof ServerPlayerEntity player && apply(player, player, hand)
                ? TypedActionResult.consume(user.getStackInHand(hand)) : TypedActionResult.fail(user.getStackInHand(hand));
    }
    public static boolean apply(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand) {
        var held = actor.getStackInHand(hand);
        if (!held.isOf(ITEM) || actor.isSpectator() || target.isSpectator() || !actor.isAlive() || !target.isAlive()
                || actor.getWorld() != target.getWorld() || actor.squaredDistanceTo(target) > 36) return false;
        var sites = PawPads.present(target); var state = BodyMorphState.get(target);
        boolean dyed = ITEM.hasColor(held), grown = false;
        var output = held.copyWithCount(1);
        if (sites.isEmpty()) {
            if (!PawPads.grow(target)) return false;
            grown = true; sites = PawPads.present(target);
            if (dyed) for (var site : sites) {
                var before = state.appearance(site);
                state.appearance(site, new BodyMorphState.Appearance(ITEM.getColor(held), before.texture()));
            }
            output = ItemStack.EMPTY;
        } else if (dyed) {
            for (var site : sites) {
                var before = state.appearance(site);
                state.appearance(site, new BodyMorphState.Appearance(ITEM.getColor(held), before.texture()));
            }
            ITEM.removeColor(output);
        } else {
            var colors = new LinkedHashSet<Integer>();
            for (var site : sites) if (state.appearance(site).dye() != null) colors.add(state.appearance(site).dye());
            if (colors.isEmpty()) return false;
            // One bean can carry one color. Future independent colors are extracted one color at a time.
            int color = colors.iterator().next(); ITEM.setColor(output, color);
            for (var site : sites) if (Objects.equals(state.appearance(site).dye(), color))
                state.appearance(site, new BodyMorphState.Appearance(null, state.appearance(site).texture()));
        }
        state.sync(target);
        if (!actor.isCreative() || !grown) {
            held.decrement(1);
            if (held.isEmpty()) actor.setStackInHand(hand, output);
            else if (!output.isEmpty()) actor.getInventory().offerOrDrop(output);
        }
        actor.getInventory().markDirty(); actor.currentScreenHandler.sendContentUpdates();
        target.getWorld().playSound(null, target.getBlockPos(), SoundEvents.ITEM_DYE_USE, target.getSoundCategory(), .7f, 1);
        target.sendMessage(Text.translatable("message.ssc-extras.magic_beans." + (grown ? "grown" : dyed ? "dyed" : "cleared")), true);
        return true;
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.magic_beans").formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.magic_beans.other").formatted(Formatting.DARK_PURPLE));
    }
}
