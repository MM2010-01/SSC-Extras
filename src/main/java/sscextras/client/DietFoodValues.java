package sscextras.client;

import squeek.appleskin.api.food.FoodValues;

/** Loaded only with AppleSkin; its coefficient alone cannot represent a zero-hunger saturation gain. */
public final class DietFoodValues extends FoodValues {
    private final float totalSaturation;
    public DietFoodValues(int hunger, float totalSaturation) {
        super(hunger, hunger == 0 ? 0 : totalSaturation / (2 * hunger));
        this.totalSaturation = totalSaturation;
    }
    @Override public float getSaturationIncrement() { return totalSaturation; }
}
