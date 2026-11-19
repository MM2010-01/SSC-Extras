package sscextras.entities.player.diet;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.util.CustomEdibleUtils;
import sscextras.items.diet.ConditionerItem;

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
        if (stack.isIn(DietFoods.FORAGE)) return Food.PLANT;
        if (stack.isOf(Items.BONE) && DietFoods.extra(player, stack) != null) return Food.ROTTEN;
        if (stack.isIn(ROTTEN)) return Food.ROTTEN;
        if (stack.isIn(MEAT) || DietFoods.taggedRaw(stack)) return Food.MEAT;
        if (stack.isIn(VEGETARIAN)) return Food.PLANT;
        var food = food(player, stack);
        if (food != null && food.isMeat()) return Food.MEAT;
        // Non-meat ordinary food follows Origins' vegetarian convention. Native mineral foods are separate.
        return stack.isFood() ? Food.PLANT : Food.OTHER;
    }
    public static boolean exempt(ItemStack stack) { return stack.getItem() instanceof ConditionerItem || stack.isIn(EXEMPT); }
    public static double multiplier(PlayerEntity player, ItemStack stack) {
        if (exempt(stack) || food(player, stack) == null) return 1;
        var category = classify(player, stack);
        var diet = NativeDiet.view(player);
        if (!diet.locked() && diet.step() > 0 && !diet.scavenger() && category == Food.MEAT)
            return DietFoods.raw(player.getWorld(), stack) ? 1 + diet.step() * .5 : diet.step() == 3 ? 0 : 1 - diet.step() * .25;
        return multiplier(player, category);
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
        if (!exempt(stack) && food(player, stack) != null && rawOnlyBlocks(player, stack)) return true;
        return !exempt(stack) && food(player, stack) != null && multiplier(player, stack) <= 0;
    }
    private static boolean rawCarnivore(NativeDiet.View diet) {
        return !diet.locked() && diet.step() == 3 && !diet.scavenger();
    }
    private static boolean rawOnlyBlocks(PlayerEntity player, ItemStack stack) {
        return NativeDiet.rawOnlyBlocks(player, stack) || rawCarnivore(NativeDiet.view(player))
                && (classify(player, stack) != Food.MEAT || !DietFoods.raw(player.getWorld(), stack));
    }
    /** Private, rate-limited rejection shared by manual, forced and completed food use. */
    public static boolean allow(PlayerEntity player, ItemStack stack) {
        if (!blocks(player, stack)) return true;
        return reject(player, stack.getItem() instanceof ConditionerItem ? NativeDiet.trainable(player) ? "craving_rotten" : "locked"
                : rawOnlyBlocks(player, stack) ? "raw_only" : "reject." + diet(DietState.get(player)));
    }
    public static boolean allowCake(PlayerEntity player) {
        if (rawCarnivore(NativeDiet.view(player))) return reject(player, "raw_only");
        return multiplier(player, Food.PLANT) > 0 || reject(player, "reject." + diet(DietState.get(player)));
    }
    public static boolean reject(PlayerEntity player, String key) {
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
    /** One bowl adds 33.5 points to the existing meter; Omnivore stops at the center. */
    public static boolean condition(ServerPlayerEntity player, Target target) {
        var state = DietState.get(player);
        if (!NativeDiet.trainable(player)) return false;
        if (target == Target.CARNIVORE && state.scavenger()) return false;
        var view = NativeDiet.view(player);
        if (!state.trained()) state.set(view.step(), view.scavenger());
        int before = state.step(), oldProgress = state.progressUnits(); boolean oldScavenger = state.scavenger();
        int direction = target == Target.OMNIVORE ? -Integer.signum(oldProgress) : target == Target.HERBIVORE ? -1 : 1;
        int amount = target == Target.OMNIVORE ? Math.min(Math.abs(oldProgress), DietState.CONDITIONER_UNITS) : DietState.CONDITIONER_UNITS;
        boolean narrative = target == Target.SCAVENGER || target != Target.CARNIVORE && state.scavengerHistory();
        int next = oldProgress + direction * amount;
        boolean branch = target == Target.SCAVENGER || oldScavenger && (oldProgress == 0 || Integer.signum(next) == Integer.signum(oldProgress));
        state.setProgress(next, branch, narrative);
        int after = state.step();
        String key = oldProgress == state.progressUnits() && oldScavenger == state.scavenger() ? "steady." + diet(state)
                : before == after && oldScavenger == state.scavenger() ? "progress." + target.name().toLowerCase(java.util.Locale.ROOT)
                : (direction > 0 ? "toward." : "away.") + (narrative ? "scavenger" : "carnivore") + "." + (after + 3);
        player.sendMessage(hint(key), false);
        return true;
    }
    /** Commit once after a real native meal finishes, using the tier that nourished that meal. */
    public static void eaten(PlayerEntity player, Food food) {
        if (!(player instanceof ServerPlayerEntity server)) return;
        var view = NativeDiet.view(player); int level = Math.abs(view.step());
        if (view.locked() || level == 3) return;
        int direction = food == Food.PLANT ? -1 : food == (view.scavenger() ? Food.ROTTEN : Food.MEAT) ? 1 : 0;
        int before = view.progressUnits(), sign = Integer.signum(before);
        boolean related = direction != 0 && (sign == 0 || direction == sign);
        if (sign == 0 && !related) return; // Rotten food cannot select the Scavenger branch.
        // Weak habits unwind faster near the center, even while an earned tier is retained.
        int amount = related ? level == 0 ? 75 : level == 1 ? 150 : 300
                : Math.abs(before) < DietState.STEP_UNITS ? 300 : level == 1 ? 45 : 30;
        int next = related ? before + direction * amount : before - sign * Math.min(Math.abs(before), amount);
        var state = DietState.get(player);
        if (!state.trained()) state.set(view.step(), view.scavenger());
        state.setProgress(next, view.scavenger(), state.scavengerHistory());
        if (!related && level >= 2) player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
                net.minecraft.entity.effect.StatusEffects.NAUSEA, 100, 0));
        if (state.step() != view.step()) {
            String diet = view.step() < 0 || state.step() < 0 ? "herbivore" : view.scavenger() ? "scavenger" : "carnivore";
            server.sendMessage(hint("eating." + (Math.abs(state.step()) > level ? "gain." : "loss.") + diet + "." + Math.abs(state.step())), false);
        }
    }
}
