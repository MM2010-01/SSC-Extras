package sscextras.client;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.onixary.shapeShifterCurseFabric.player_form.ability.FormAbilityManager;
import sscextras.trainer.QuadrupedalTrainer;

/** QUAD gait policy; the body list owns its placement. */
public final class QuadBarRenderer extends AbstractGauge {
    private static final Icon BIPED = GaugeGlyphs.icon("quad", false);
    private static final Icon QUAD = GaugeGlyphs.icon("quad", true);
    public QuadBarRenderer() {
        super("quad", "hud.ssc-extras.quad.", "ssc-extras:physical_hint", Mode.FILLING, Preset.DOUBLE_ICON_CENTER_TEXT, 100);
    }
    @Override protected Sample sample(PlayerEntity player) {
        if (QuadrupedalTrainer.fit(player) != QuadrupedalTrainer.Fit.SUITABLE) return null;
        float progress = QuadrupedalTrainer.quadProgress(player);
        return new Sample(progress * 100, Math.min(1000, (int)(progress * 1000)), 10,
                FormAbilityManager.getForm(player).FormID, QuadrupedalTrainer.complete(player), BIPED, QUAD, null,
                Text.translatable("hud.ssc-extras.quad.biped"), Text.translatable("hud.ssc-extras.quad.quad"));
    }
}
