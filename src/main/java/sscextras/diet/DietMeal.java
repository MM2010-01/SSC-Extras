package sscextras.diet;

import net.minecraft.entity.player.HungerManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

/** Native meal scope, including SSC's injected custom-food path and Apoli's nutrition modifiers. */
public final class DietMeal implements AutoCloseable {
    private static final ThreadLocal<DietMeal> CURRENT = new ThreadLocal<>();
    private final DietMeal previous;
    private final PlayerEntity player;
    private final double multiplier;
    public DietMeal(PlayerEntity player, ItemStack stack) {
        this(player, DietConditioning.multiplier(player, stack));
    }
    public DietMeal(PlayerEntity player, double multiplier) {
        this.player = player; this.multiplier = multiplier;
        previous = CURRENT.get(); CURRENT.set(this);
    }
    public static DietMeal current(HungerManager hunger) {
        var meal = CURRENT.get();
        return meal != null && meal.player.getHungerManager() == hunger && meal.multiplier != 1 ? meal : null;
    }
    public double multiplier() { return multiplier; }
    public int nutrition(int food) { return DietState.get(player).nutrition(food, multiplier); }
    @Override public void close() { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
}
