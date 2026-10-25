package sscextras.client.bodymorph;

import net.minecraft.client.render.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import sscextras.bodymorph.*;

/** Shared material resolution for native joints, saved meshes and SSC form cubes. No gameplay writes. */
public final class BodyPartMaterials {
    public static final Identifier PLAIN = BodyParts.id("textures/body_morph/pad.png");
    public record Context(PlayerEntity player, VertexConsumerProvider buffers, RenderLayer nativeLayer, boolean overlay) { }
    private static Context current;
    private BodyPartMaterials() { }
    public static Context context() { return current; }
    public static Context enter(PlayerEntity player, VertexConsumerProvider buffers) {
        return enter(player,buffers,null);
    }
    public static Context enter(PlayerEntity player, VertexConsumerProvider buffers, RenderLayer layer) {
        var before=current;current=new Context(player,buffers,layer,false);return before;
    }
    /** Native skin overlays must not repaint a surface whose material was already replaced. */
    public static Context enterOverlay(PlayerEntity player, VertexConsumerProvider buffers) {
        var before=current;current=new Context(player,buffers,null,true);return before;
    }
    public static void restore(Context before) { current = before; }
    public static BodyMorphState.Appearance appearance(PlayerEntity player, Identifier site) {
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
