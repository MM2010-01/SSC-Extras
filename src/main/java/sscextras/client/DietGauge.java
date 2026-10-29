package sscextras.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import sscextras.diet.*;

/** Seven stops on the shared body HUD; the middle stop is always omnivore. */
public final class DietGauge extends AbstractGauge {
    private NativeDiet.View diet;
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
    @Override protected int centerLabelWidth() { return diet != null && diet.locked() ? 112 : 64; }
    @Override protected Sample sample(PlayerEntity player) {
        diet = NativeDiet.view(player); int step = diet.step();
        if (diet.locked()) return new Sample(50, 0, 3, diet.special(), true, null, null,
                endpoint(diet.special()), null, null);
        return new Sample((step + 3) * 100d / 6, step * 100, 3, diet.scavenger(), false,
                PLANT, diet.scavenger() ? ROTTEN : MEAT,
                Text.translatable("hud.ssc-extras.diet.omnivore"),
                endpoint("herbivore"), endpoint(diet.scavenger() ? "scavenger" : "carnivore"));
    }
    @Override protected void drawFill(DrawContext context, int x, int y, int offset, int width, int totalWidth, int tint) {
        int color = diet.step() < 0 ? 0x66bd45 : diet.scavenger() ? 0x7e7939 : 0xd9463e;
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
