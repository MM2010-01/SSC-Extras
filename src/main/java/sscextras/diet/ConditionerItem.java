package sscextras.diet;

import java.util.List;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.world.World;
import sscextras.player.PlayerConsumption;

/** Native stew consumption and bowl return; conditioning commits only after a complete eating action. */
public final class ConditionerItem extends StewItem {
    public static final ConditionerItem HERBIVORE = new ConditionerItem(DietConditioning.Target.HERBIVORE);
    public static final ConditionerItem OMNIVORE = new ConditionerItem(DietConditioning.Target.OMNIVORE);
    public static final ConditionerItem CARNIVORE = new ConditionerItem(DietConditioning.Target.CARNIVORE);
    public static final ConditionerItem SCAVENGER = new ConditionerItem(DietConditioning.Target.SCAVENGER);
    public static final List<ConditionerItem> ALL = List.of(HERBIVORE, OMNIVORE, CARNIVORE, SCAVENGER);
    private final DietConditioning.Target target;
    private ConditionerItem(DietConditioning.Target target) {
        super(new Settings().maxCount(1).food(new FoodComponent.Builder().hunger(0).saturationModifier(0).alwaysEdible().build()));
        this.target = target;
    }
    public DietConditioning.Target target() { return target; }
    public static void register() {
        for (var item : ALL) {
            Registry.register(Registries.ITEM, DietConditioning.id(item.target.name().toLowerCase(java.util.Locale.ROOT) + "_conditioner"), item);
            PlayerConsumption.registerSneakUse(item, item::applyTo);
        }
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FOOD_AND_DRINK).register(entries -> ALL.forEach(entries::add));
    }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        var stack = player.getStackInHand(hand);
        return DietConditioning.allow(player, stack) ? super.use(world, player, hand) : TypedActionResult.fail(stack);
    }
    @Override public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
        if (!(user instanceof PlayerEntity player) || !player.isAlive() || player.isSpectator()
                || !player.isUsingItem() || player.getActiveItem() != stack || player.getStackInHand(player.getActiveHand()) != stack
                || !DietConditioning.allow(player, stack)) return stack;
        if (player instanceof ServerPlayerEntity server && !DietConditioning.condition(server, target)) return stack;
        return super.finishUsing(stack, world, user);
    }
    public boolean applyTo(ServerPlayerEntity actor, ServerPlayerEntity recipient, Hand hand) {
        if (!actor.isSneaking() || !PlayerConsumption.valid(actor, recipient, hand, this)) return false;
        var held = actor.getStackInHand(hand);
        if (!DietConditioning.allow(recipient, held) || !DietConditioning.condition(recipient, target)) return false;
        PlayerConsumption.eaten(actor, recipient, held);
        PlayerConsumption.exchange(actor, hand, Items.BOWL.getDefaultStack(), true);
        recipient.getWorld().playSound(null, recipient.getBlockPos(), net.minecraft.sound.SoundEvents.ENTITY_GENERIC_EAT,
                recipient.getSoundCategory(), .7f, 1);
        return true;
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.diet." + target.name().toLowerCase(java.util.Locale.ROOT)).formatted(Formatting.GRAY));
        lines.add(Text.translatable("tooltip.ssc-extras.diet.efficiency").formatted(Formatting.DARK_PURPLE));
        lines.add(Text.translatable("tooltip.ssc-extras.diet.other").formatted(Formatting.GRAY));
    }
}
