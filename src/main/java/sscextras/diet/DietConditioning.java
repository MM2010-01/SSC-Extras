package sscextras.diet;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.util.CustomEdibleUtils;

/** One classification/transition policy for eating, automatic feeding, recipes and presentation. */
public final class DietConditioning {
    public enum Target { HERBIVORE, OMNIVORE, CARNIVORE, SCAVENGER }
    public enum Food { PLANT, MEAT, ROTTEN, OTHER }
    public static final TagKey<Item> VEGETARIAN = tag("vegetarian_foods"), MEAT = tag("meat_foods"),
            ROTTEN = tag("rotten_foods"), EXEMPT = tag("diet_exempt");
    private DietConditioning() { }
    public static Identifier id(String path) { return new Identifier("ssc-extras", path); }
    private static TagKey<Item> tag(String path) { return TagKey.of(RegistryKeys.ITEM, id(path)); }
    public static FoodComponent food(PlayerEntity player, ItemStack stack) {
        var nativeFood = CustomEdibleUtils.getPowerFoodComponent(player, stack);
        return nativeFood == null ? stack.getItem().getFoodComponent() : nativeFood;
    }
    public static Food classify(PlayerEntity player, ItemStack stack) {
        if (stack.isIn(ROTTEN)) return Food.ROTTEN;
        if (stack.isIn(MEAT)) return Food.MEAT;
        if (stack.isIn(VEGETARIAN)) return Food.PLANT;
        var food = food(player, stack);
        if (food != null && food.isMeat()) return Food.MEAT;
        // Non-meat ordinary food follows Origins' vegetarian convention. Native mineral foods are separate.
        return stack.isFood() ? Food.PLANT : Food.OTHER;
    }
    public static boolean exempt(ItemStack stack) { return stack.getItem() instanceof ConditionerItem || stack.isIn(EXEMPT); }
    public static double multiplier(PlayerEntity player, ItemStack stack) {
        if (exempt(stack) || food(player, stack) == null) return 1;
        return multiplier(player, classify(player, stack));
    }
    public static double multiplier(PlayerEntity player, Food food) {
        var state = DietState.get(player); int step = state.step();
        if (!state.trained() || !NativeDiet.trainable(player) || step == 0) return 1;
        Food preferred = step < 0 ? Food.PLANT : state.scavenger() ? Food.ROTTEN : Food.MEAT;
        double amount = Math.abs(step) / 3d;
        return food == preferred ? 1 + amount : 1 - amount;
    }
    public static boolean blocks(PlayerEntity player, ItemStack stack) {
        if (stack.getItem() instanceof ConditionerItem item)
            return !NativeDiet.trainable(player) || item.target() == Target.CARNIVORE && DietState.get(player).scavenger();
        return !exempt(stack) && food(player, stack) != null && multiplier(player, stack) <= 0;
    }
    /** Private, rate-limited rejection shared by manual, forced and completed food use. */
    public static boolean allow(PlayerEntity player, ItemStack stack) {
        if (!blocks(player, stack)) return true;
        return reject(player, stack.getItem() instanceof ConditionerItem ? NativeDiet.trainable(player) ? "craving_rotten" : "locked"
                : "reject." + diet(DietState.get(player)));
    }
    public static boolean allowCake(PlayerEntity player) {
        return multiplier(player, Food.PLANT) > 0 || reject(player, "reject." + diet(DietState.get(player)));
    }
    private static boolean reject(PlayerEntity player, String key) {
        var state = DietState.get(player);
        if (player instanceof ServerPlayerEntity && player.getWorld().getTime() >= state.nextHint) {
            state.nextHint = player.getWorld().getTime() + 40;
            player.sendMessage(hint(key), true);
        }
        return false;
    }
    public static String diet(DietState state) {
        return state.step() < 0 ? "herbivore" : state.step() == 0 ? "omnivore" : state.scavenger() ? "scavenger" : "carnivore";
    }
    public static Text hint(String suffix) {
        return Text.translatable("message.ssc-extras.diet." + suffix)
                .styled(style -> style.withInsertion("ssc-extras:physical_hint"));
    }
    /** One bowl = one exact third. Reaching the center resets the scavenger endpoint. */
    public static boolean condition(ServerPlayerEntity player, Target target) {
        var state = DietState.get(player);
        if (!NativeDiet.trainable(player)) return false;
        if (target == Target.CARNIVORE && state.scavenger()) return false;
        int before = NativeDiet.view(player).step(); boolean oldScavenger = state.scavenger();
        int direction = target == Target.OMNIVORE ? -Integer.signum(before) : target == Target.HERBIVORE ? -1 : 1;
        boolean narrative = target == Target.SCAVENGER || target != Target.CARNIVORE && state.scavengerHistory();
        state.set(before + direction, target == Target.SCAVENGER || oldScavenger, narrative);
        int after = state.step();
        String branch = narrative ? "scavenger" : "carnivore";
        String key = before == after && oldScavenger == state.scavenger() ? "steady." + diet(state)
                : (direction > 0 ? "toward." : "away.") + branch + "." + (after + 3);
        player.sendMessage(hint(key), false);
        return true;
    }
}
