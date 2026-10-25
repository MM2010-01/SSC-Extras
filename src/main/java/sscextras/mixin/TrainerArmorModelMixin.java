package sscextras.mixin;

import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.feature.*;
import net.minecraft.client.render.entity.model.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep native material passes and textures while making standard armor consume the player's articulated rig. */
@Mixin(ArmorFeatureRenderer.class)
public abstract class TrainerArmorModelMixin extends FeatureRenderer<LivingEntity,BipedEntityModel<LivingEntity>> {
    protected TrainerArmorModelMixin(FeatureRendererContext<LivingEntity,BipedEntityModel<LivingEntity>> context) { super(context); }
    @Inject(method="renderArmor",at=@At("HEAD"))
    private void trainerArmorOwner(MatrixStack matrices,VertexConsumerProvider buffers,LivingEntity entity,
            EquipmentSlot slot,int light,BipedEntityModel<?> armor,CallbackInfo ci) {
        sscextras.client.TrainerArmorFit.bind(armor,getContextModel(),slot);
    }
}
