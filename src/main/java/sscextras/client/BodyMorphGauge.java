package sscextras.client;

import java.util.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import sscextras.entities.player.bodymorph.*;

/** One adapter for all individual-morph rows; native whole-form anatomy is never counted. */
public final class BodyMorphGauge extends AbstractGauge {
    /** One resolved anatomy snapshot per player tick for the whole list. No saved or server state. */
    public static final class Source {
        private PlayerEntity previous;
        private int tick;
        private Map<Identifier, BodyAnatomy.View> anatomy = Map.of();
        Map<Identifier, BodyAnatomy.View> read(PlayerEntity player) {
            if (previous != player || tick != player.age) {
                previous = player; tick = player.age; anatomy = BodyAnatomy.resolve(player);
            }
            return anatomy;
        }
        public void reset() { previous = null; anatomy = Map.of(); }
    }
    private final BodyMorphGauges.Binding binding;
    private final BodyMorphGauges.Binding kobold;
    private final Source source;
    private final Icon left, right;
    private final Text leftLabel, rightLabel;
    public BodyMorphGauge(String id, Source source) {
        super(id, "hud.ssc-extras.body." + id + ".", "ssc-extras:physical_hint", Mode.FILLING, Preset.DOUBLE_ICON_CENTER_TEXT, 100);
        this.binding = Objects.requireNonNull(BodyMorphGauges.BINDINGS.get(id)); this.source = source;
        kobold = new BodyMorphGauges.Binding(List.copyOf(sscextras.entities.kobold.KoboldParts.targets(id).keySet()),
                sscextras.entities.kobold.KoboldParts.SHAPE,false);
        left = GaugeGlyphs.icon(id, false); right = GaugeGlyphs.icon(id, true);
        leftLabel = label(id, "from"); rightLabel = label(id, "to");
    }
    private static Text label(String id, String endpoint) {
        return Text.translatable("hud.ssc-extras.body." + id + "." + endpoint)
                .styled(style -> style.withInsertion("ssc-extras:physical_hint"));
    }
    @Override protected long activityTime(PlayerEntity player) { return Util.getMeasuringTimeMs(); }
    @Override protected boolean changesOnly() { return true; }
    @Override protected Sample sample(PlayerEntity player) {
        boolean koboldForm = sscextras.entities.kobold.KoboldMorph.active(net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player));
        var active = koboldForm ? kobold : binding;
        var shape = BodyMorphs.shape(active.shape());
        // Derived hands/feet use their owning arm/leg shape's body predicate.
        if (shape == null || !shape.supported().test(player)) return null;
        int units = (int)Math.round(BodyMorphGauges.progress(active, source.read(player)) * BodyMorphState.MAX_PROGRESS);
        return new Sample(units / 240d, units, 240, active.shape(),
                false, left, right, null, leftLabel, koboldForm && id().equals("arms") ? Text.translatable("gui.ssc-extras.morph.kobold_part.arms") : rightLabel);
    }
}
