package sscextras.entities.player;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleModifiers;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

/** Native Pehkui physical size for meshes already authored at their final visual scale. */
public final class AuthoredFormDimensions {
    private AuthoredFormDimensions() { }
    /** An independent factor on native scale channels, so multiple size effects compose. */
    public static ScaleType registerMultiplier(Identifier id, int transitionTicks, ScaleType... channels) {
        var multiplier = ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id,
                new TypedScaleModifier(() -> ScaleRegistries.SCALE_TYPES.get(id)));
        var builder = ScaleType.Builder.create().defaultTickDelay(transitionTicks).defaultPersistence(true)
                .addDependentModifier(multiplier);
        for (var channel : channels) {
            channel.getDefaultBaseValueModifiers().add(multiplier);
            // Pehkui invalidates direct dependents. Model, hitbox and eye scales depend on the axis.
            if (channel == ScaleTypes.WIDTH) builder.addDependentModifier(ScaleModifiers.WIDTH_MULTIPLIER);
            if (channel == ScaleTypes.HEIGHT) builder.addDependentModifier(ScaleModifiers.HEIGHT_MULTIPLIER);
        }
        return ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, id, builder.build());
    }
    public static void apply(LivingEntity entity, float width, float height, float eyeHeight) {
        if (entity.getWorld().isClient) return;
        set(entity, ScaleTypes.WIDTH, 1); set(entity, ScaleTypes.HEIGHT, 1);
        set(entity, ScaleTypes.HITBOX_WIDTH, width / .6f);
        set(entity, ScaleTypes.HITBOX_HEIGHT, height / 1.8f);
        set(entity, ScaleTypes.EYE_HEIGHT, eyeHeight / 1.62f);
    }
    public static void reset(LivingEntity entity) {
        if (entity.getWorld().isClient) return;
        set(entity, ScaleTypes.HITBOX_WIDTH, 1); set(entity, ScaleTypes.HITBOX_HEIGHT, 1);
        set(entity, ScaleTypes.EYE_HEIGHT, 1);
    }
    private static void set(LivingEntity entity, ScaleType type, float amount) {
        var data = type.getScaleData(entity); data.setScale(amount); data.setPersistence(true);
    }
}
