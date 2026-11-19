package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import sscextras.entities.player.diet.*;

/** Continuous progress with seven tier markers; the middle marker is balanced Omnivore. */
public final class DietGauge extends AbstractGauge {
    private static final int PLANT_COLOR = 0x66bd45, MEAT_COLOR = 0xd9463e, ROTTEN_COLOR = 0x7e7939;
    private static final Text PLANT_GAIN = popup("loss"), MEAT_GAIN = popup("gain"), ROTTEN_GAIN = popup("gain_rotten");
    private NativeDiet.View diet;
    private PlayerEntity sampledPlayer;
    private int sampledTick;
    private long sampledRevision;
    private net.onixary.shapeShifterCurseFabric.player_form.IForm sampledForm;
    private static final Icon PLANT = icon(Items.CARROT), MEAT = icon(Items.BEEF), ROTTEN = icon(Items.ROTTEN_FLESH);
    public DietGauge() {
        super("diet", "hud.ssc-extras.diet.", "ssc-extras:physical_hint", Mode.FILLING, Preset.DOUBLE_ICON_CENTER_TEXT, 100);
    }
    private static Icon icon(Item item) {
        var stack = item.getDefaultStack();
        return (context, x, y, size) -> {
            var matrices = context.getMatrices(); matrices.push(); matrices.translate(x, y, 0); matrices.scale(size / 16f, size / 16f, 1);
            context.drawItem(stack, 0, 0); matrices.pop();
        };
    }
    @Override protected double fillOrigin() { return .5; }
    private static Text popup(String suffix) {
        return Text.translatable("hud.ssc-extras.diet." + suffix).styled(style -> style.withInsertion("ssc-extras:physical_hint"));
    }
    private static Text popupOverride(String override, Text fallback) {
        return override.isEmpty() ? fallback : Text.literal(override).styled(style -> style.withInsertion("ssc-extras:physical_hint"));
    }
    @Override protected void prepareFeedback(GaugeFeedback feedback, sscextras.config.HudGaugeConfig.Options options) {
        // Shared default popup colors select the diet palette; explicit custom RGB values still win.
        int gain = options.palette().gain() == 0x91edb5 ? diet.scavenger() ? ROTTEN_COLOR : MEAT_COLOR : options.palette().gain();
        int loss = options.palette().loss() == 0xffa698 ? PLANT_COLOR : options.palette().loss();
        feedback.presentation(popupOverride(options.lossText(), PLANT_GAIN),
                popupOverride(options.gainText(), diet.scavenger() ? ROTTEN_GAIN : MEAT_GAIN), gain, loss);
    }
    @Override protected int centerLabelWidth() { return diet != null && diet.locked() ? 112 : 64; }
    @Override protected Sample sample(PlayerEntity player) {
        var state = DietState.get(player);
        var form = net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player);
        if (sampledPlayer != player || sampledTick != player.age || sampledRevision != state.revision() || sampledForm != form) {
            sampledPlayer = player; sampledTick = player.age; sampledRevision = state.revision(); sampledForm = form;
            diet = NativeDiet.view(player);
        }
        if (diet.locked()) return new Sample(50, 0, 3, diet.special(), true, null, null,
                endpoint(diet.special()), null, null);
        return new Sample((diet.progress() + 100) / 2, diet.progressUnits(), DietState.UNITS_PER_POINT, diet.scavenger(), false,
                PLANT, diet.scavenger() ? ROTTEN : MEAT,
                Text.translatable("hud.ssc-extras.diet.omnivore"),
                endpoint("herbivore"), endpoint(diet.scavenger() ? "scavenger" : "carnivore"));
    }
    @Override protected void drawFill(DrawContext context, int x, int y, int offset, int width, int totalWidth, int tint) {
        int color = diet.progressUnits() < 0 ? PLANT_COLOR : diet.scavenger() ? ROTTEN_COLOR : MEAT_COLOR;
        color = ((color >> 16 & 255) * (tint >> 16 & 255) / 255 << 16)
                | ((color >> 8 & 255) * (tint >> 8 & 255) / 255 << 8) | (color & 255) * (tint & 255) / 255;
        context.fill(x + offset, y + 1, x + offset + width, y + 4, 0xff000000 | color);
    }
    private static Text endpoint(String diet) {
        return Text.translatable("hud.ssc-extras.diet." + diet).styled(style -> style.withInsertion("ssc-extras:physical_hint"));
    }
    @Override protected void drawBarMarkers(DrawContext context, int x, int y, int width, double fraction) {
        if (diet.locked()) return;
        for (int step = 0; step <= 6; step++) {
            int mark = x + (int)Math.round((width - 1) * step / 6d);
            context.fill(mark, y, mark + 1, y + 5, step == 3 ? 0xffffd47d : 0xff514451);
        }
        int mark = x + (int)Math.round((width - 1) * fraction);
        context.fill(mark - 1, y - 2, mark + 2, y + 7, 0xff211c25);
        context.fill(mark, y - 1, mark + 1, y + 6, 0xffffffff);
    }
}
