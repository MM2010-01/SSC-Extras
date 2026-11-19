package sscextras.entities.player.diet;

import net.minecraft.entity.player.HungerManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

/** Native meal scope, including SSC's injected custom-food path and Apoli's nutrition modifiers. */
public final class DietMeal implements AutoCloseable {
    private static final ThreadLocal<DietMeal> CURRENT = new ThreadLocal<>();
    private final DietMeal previous;
    private final PlayerEntity player;
    private final double multiplier;
    private final ItemStack stack;
    private final DietConditioning.Food foodType;
    private boolean applied, observed, completed;
    public DietMeal(PlayerEntity player, ItemStack stack) {
        this(player, stack, DietConditioning.multiplier(player, stack),
                DietConditioning.exempt(stack) || DietConditioning.food(player, stack) == null ? null : DietConditioning.classify(player, stack));
    }
    public DietMeal(PlayerEntity player, double multiplier) {
        this(player, null, multiplier, null);
    }
    public DietMeal(PlayerEntity player, DietConditioning.Food foodType) {
        this(player, null, DietConditioning.multiplier(player, foodType), foodType);
    }
    private DietMeal(PlayerEntity player, ItemStack stack, double multiplier, DietConditioning.Food foodType) {
        this.player = player; this.multiplier = multiplier;
        this.stack = stack; this.foodType = foodType;
        previous = CURRENT.get(); CURRENT.set(this);
    }
    public static DietMeal current(HungerManager hunger) {
        var meal = CURRENT.get();
        return meal != null && !meal.applied && meal.player.getHungerManager() == hunger ? meal : null;
    }
    public double multiplier() { return multiplier; }
    public int nutrition(int food) { return DietState.get(player).nutrition(food, multiplier); }
    public DietNutrition.Values adjust(int food, float saturationModifier) {
        return adjustValues(food, food * saturationModifier * 2d);
    }
    public DietNutrition.Values adjustValues(double food, double saturation) {
        applied = true; observed = true;
        return stack == null ? new DietNutrition.Values(food * multiplier, saturation * multiplier)
                : DietNutrition.adjust(player, stack, food, saturation);
    }
    public int nutrition(double amount) { return DietState.get(player).nutrition(amount); }
    /** A completed zero-nutrition food still counts; previews and failed/cancelled meals never call this. */
    public void observe() { observed = true; }
    public void complete() {
        if (completed) return;
        completed = true;
        if (observed && foodType != null) DietConditioning.eaten(player, foodType);
    }
    @Override public void close() { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
}
