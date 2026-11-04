package sscextras.client;

import squeek.appleskin.api.food.FoodValues;

/** Reorder AppleSkin's native icons without mirroring sprites or replacing its renderer. */
public final class DietTooltipLayout {
    private DietTooltipLayout() { }
    public static int iconX(int x, int pointIndex, int width, FoodValues base, FoodValues modified) {
        double largest = width == 9 ? Math.max(base.hunger, modified.hunger)
                : Math.max(base.getSaturationIncrement(), modified.getSaturationIncrement());
        int bars = (int)Math.ceil(Math.abs(largest) / 2);
        if (bars > 10 || bars == 0) bars = 1; // Native compact xN representation.
        return x + (pointIndex - (bars - 1)) * width;
    }
}
