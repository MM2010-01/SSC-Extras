package sscextras.client.bodymorph;

import net.minecraft.client.render.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.entities.player.bodymorph.*;

/** Shared material resolution for native joints, saved meshes and SSC form cubes. No gameplay writes. */
public final class BodyPartMaterials {
    public static final Identifier PLAIN = BodyParts.id("textures/body_morph/pad.png");
    public static final class Context {
        private final PlayerEntity player;
        private final VertexConsumerProvider buffers;
        private final RenderLayer nativeLayer;
        private final boolean overlay;
        private final BodyAnatomy.Scope anatomy;
        private final java.util.Map<Identifier, BodyMorphState.Appearance> appearances = new java.util.HashMap<>();
        private final Identifier form;
        private final boolean frozen;
        private Context(PlayerEntity player, VertexConsumerProvider buffers, RenderLayer layer, boolean overlay) {
            this.player = player; this.buffers = buffers; nativeLayer = layer; this.overlay = overlay;
            form = net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player).getFormID();
            frozen = sscextras.entities.petrification.Petrification.poseLocked(player);
            anatomy = BodyAnatomy.begin(player);
        }
        public PlayerEntity player() { return player; }
        public VertexConsumerProvider buffers() { return buffers; }
        public RenderLayer nativeLayer() { return nativeLayer; }
        public boolean overlay() { return overlay; }
        public Identifier form() { return form; }
        public boolean frozen() { return frozen; }
    }
    private static Context current;
    private BodyPartMaterials() { }
    public static Context context() { return current; }
    public static Context enter(PlayerEntity player, VertexConsumerProvider buffers) {
        return enter(player,buffers,null);
    }
    public static Context enter(PlayerEntity player, VertexConsumerProvider buffers, RenderLayer layer) {
        var before=current;
        if (before == null || before.player != player || before.buffers != buffers || before.nativeLayer != layer || before.overlay)
            current=new Context(player,buffers,layer,false);
        return before;
    }
    /** Native skin overlays must not repaint a surface whose material was already replaced. */
    public static Context enterOverlay(PlayerEntity player, VertexConsumerProvider buffers) {
        var before=current;current=new Context(player,buffers,null,true);return before;
    }
    public static void restore(Context before) {
        if (current != before && current != null) current.anatomy.close();
        current = before;
    }
    public static BodyMorphState.Appearance appearance(PlayerEntity player, Identifier site) {
        if (current != null && current.player == player)
            return current.appearances.computeIfAbsent(site, key -> appearance(BodyMorphState.get(player), key));
        return appearance(BodyMorphState.get(player),site);
    }
    public static BodyMorphState.Appearance appearance(BodyMorphState state, Identifier site) {
        Integer color = null; Identifier texture = null;
        for (var part = BodyParts.get(site); part != null; part = BodyParts.get(part.parent())) {
            var value = state.appearance(part.id());
            if (color == null) color = value.dye();
            if (texture == null) texture = value.texture();
        }
        return new BodyMorphState.Appearance(color, texture);
    }
    public static Identifier texture(Identifier natural, BodyMorphState.Appearance appearance) {
        return appearance.texture() != null ? appearance.texture() : appearance.dye() != null ? PLAIN : natural;
    }
    public static float channel(BodyMorphState.Appearance appearance, int shift) {
        return appearance.dye() == null ? 1 : ((appearance.dye() >> shift) & 255) / 255f;
    }
    public static boolean custom(BodyMorphState.Appearance appearance) { return !appearance.equals(BodyMorphState.Appearance.NATURAL); }
    public static RenderLayer layer(Identifier texture, float alpha) {
        return alpha < 1 ? RenderLayer.getEntityTranslucent(texture) : RenderLayer.getEntityCutoutNoCull(texture);
    }
}
