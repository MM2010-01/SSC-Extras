package sscextras.items.golem;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.advancement.criterion.Criteria;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.stat.Stats;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import java.util.List;
import sscextras.entities.golem.AbstractGolemForm;
import sscextras.entities.golem.DrakeGolem;

/** Native eating animation without hunger nutrition; the current golem form owns charging. */
public final class RuneBatteryItem extends Item {
    public static final RuneBatteryItem SMALL = new RuneBatteryItem(20);
    public static final RuneBatteryItem LARGE = new RuneBatteryItem(40);
    private final int energy;

    private RuneBatteryItem(int energy) { super(new Settings()); this.energy = energy; }
    public int energy() { return energy; }
    public static void register() {
        Registry.register(Registries.ITEM, DrakeGolem.id("small_rune_battery"), SMALL);
        Registry.register(Registries.ITEM, DrakeGolem.id("large_rune_battery"), LARGE);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FOOD_AND_DRINK).register(entries -> {
            entries.add(SMALL); entries.add(LARGE);
        });
    }
    public boolean canConsume(PlayerEntity player) {
        var form = AbstractGolemForm.get(player);
        return player.isAlive() && !player.isSpectator() && !player.isSleeping()
                && !sscextras.entities.petrification.StatueBodies.locked(player) && !sscextras.entities.guardian.GuardianCombat.locked(player)
                && form != null && form.energyCapacity(player) > 0 && form.energy(player) < form.energyCapacity(player);
    }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.EAT; }
    @Override public int getMaxUseTime(ItemStack stack) { return 32; }
    @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
        var stack = player.getStackInHand(hand);
        if (!canConsume(player)) return TypedActionResult.fail(stack);
        player.setCurrentHand(hand);
        return TypedActionResult.consume(stack);
    }
    @Override public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
        if (!(user instanceof ServerPlayerEntity player) || !canConsume(player) || !player.isUsingItem()
                || player.getActiveItem() != stack || player.getStackInHand(player.getActiveHand()) != stack) return stack;
        var form = AbstractGolemForm.get(player);
        if (!form.chargeEnergy(player, energy)) return stack;
        Criteria.CONSUME_ITEM.trigger(player, stack);
        player.incrementStat(Stats.USED.getOrCreateStat(this));
        player.emitGameEvent(GameEvent.EAT);
        if (!player.isCreative()) stack.decrement(1);
        return stack;
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable("tooltip.ssc-extras.rune_battery.energy", energy).formatted(Formatting.AQUA));
        lines.add(Text.translatable("tooltip.ssc-extras.rune_battery.golems").formatted(Formatting.GRAY));
    }
}
