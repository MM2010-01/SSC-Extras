package sscextras.entities.player.diet;

import io.github.apace100.apoli.component.PowerHolderComponent;
import io.github.apace100.apoli.power.Power;
import io.github.apace100.apoli.power.ModifyFoodPower;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.entities.golem.AbstractGolemForm;

/** Active Origins powers own the baseline; learned ordinary diets belong to DietState. */
public final class NativeDiet {
    public record View(int step, boolean scavenger, String special, int progressUnits) {
        public View(int step, boolean scavenger, String special) { this(step, scavenger, special, step * DietState.STEP_UNITS); }
        public boolean locked() { return special != null; }
        public double progress() { return progressUnits / (double)DietState.UNITS_PER_POINT; }
    }
    private NativeDiet() { }
    public static View view(PlayerEntity player) {
        var nativeView = baseline(player);
        var state = DietState.get(player);
        return nativeView.locked() || !state.trained() ? nativeView : new View(state.step(), state.scavenger(), null, state.progressUnits());
    }
    public static boolean trainable(PlayerEntity player) { return !baseline(player).locked(); }
    public static View baseline(PlayerEntity player) {
        var golem = AbstractGolemForm.get(player);
        if (golem != null && golem.energyCapacity(player) > 0) return new View(0, false, "energy");
        return powerBaseline(player);
    }
    private static View powerBaseline(PlayerEntity player) {
        int step = 0;
        for (var power : PowerHolderComponent.getPowers(player, Power.class)) {
            var id = power.getType().getIdentifier();
            if (id.getNamespace().equals("shape-shifter-curse")) {
                String special = switch (id.getPath()) {
                    case "form_allay_sp_amethyst_shard_only" -> "amethyst";
                    case "form_spider_3_spider_fluid_cocoon_only" -> "silk_cocoons";
                    case "form_bat_charm_of_hollow_fang_trinket_no_food",
                         "form_bat_charm_of_hollow_fang_trinket_plus_no_food" -> "blood";
                    case "form_familiar_fox_3_no_food" -> "energy";
                    default -> null;
                };
                if (special != null) return new View(0, false, special);
            }
            int candidate = ordinaryStep(id);
            if (Math.abs(candidate) > Math.abs(step)) step = candidate;
        }
        return new View(step, false, null);
    }
    /** Explicit mapping of shipped SSC diet powers, including multiple-power child IDs. */
    private static int ordinaryStep(Identifier id) {
        if (!id.getNamespace().equals("shape-shifter-curse")) return 0;
        return switch (id.getPath()) {
            case "form_carnivore", "form_ocelot_2_raw_meat_only",
                 "form_spider_2_meat_and_fluid_cocoon_only_restrict_food_type" -> 3;
            case "form_vegetarian" -> -3;
            case "form_meat_food_down" -> -2;
            case "form_vegetarian_food_down", "form_anubis_wolf_2_vegetarian_saturation_down",
                 "form_anubis_wolf_3_vegetarian_saturation_down" -> 2;
            case "form_anubis_wolf_1_vegetarian_saturation_down", "form_spider_0_vegetarian_saturation_down",
                 "form_ocelot_digestion_fiber_ball_trinket_can_eat_non_raw_meat_food",
                 "form_ocelot_digestion_fiber_ball_trinket_plus_can_eat_non_raw_meat_food" -> 1;
            default -> 0;
        };
    }
    /** Suppress only known ordinary diet penalties; preserve bonuses, actions and special diets. */
    public static boolean replaces(PlayerEntity player, Identifier id) {
        return DietState.get(player).trained() && !rawOnly(id) && ordinaryStep(id) != 0 && trainable(player);
    }
    public static boolean rawOnly(Identifier id) {
        return id.toString().equals("shape-shifter-curse:form_ocelot_2_raw_meat_only");
    }
    public static boolean rawOnlyBlocks(PlayerEntity player, ItemStack stack) {
        return PowerHolderComponent.getPowers(player, ModifyFoodPower.class).stream()
                .anyMatch(power -> rawOnly(power.getType().getIdentifier()) && (power.doesApply(stack) || DietFoods.extra(player, stack) != null));
    }
    /** START still has the old active powers; END has the new ones. Same-form restoration is excluded. */
    public static void beginChange(PlayerEntity player, net.onixary.shapeShifterCurseFabric.player_form.IForm oldForm,
                                   net.onixary.shapeShifterCurseFabric.player_form.IForm newForm) {
        if (!player.getWorld().isClient && !net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.isFormEqual(oldForm, newForm)
                && !DietState.get(player).trained()) DietState.get(player).set(powerBaseline(player).step(), false);
    }
    public static void endChange(PlayerEntity player, net.onixary.shapeShifterCurseFabric.player_form.IForm oldForm,
                                 net.onixary.shapeShifterCurseFabric.player_form.IForm newForm) {
        if (player.getWorld().isClient || net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.isFormEqual(oldForm, newForm)) return;
        var target = baseline(player);
        if (target.locked() || target.step() == 0) return;
        var state = DietState.get(player);
        if (Math.abs(state.step()) == 3) return; // Only conditioners retrain a completed ordinary diet.
        int delta = net.minecraft.util.math.MathHelper.clamp(target.progressUnits() - state.progressUnits(), -DietState.STEP_UNITS, DietState.STEP_UNITS);
        state.setProgress(state.progressUnits() + delta, false, state.scavengerHistory());
    }
}
