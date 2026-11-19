package sscextras.mixin;

import net.minecraft.client.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ModelPart.class,priority=1100)
public abstract class TrainerModelPartMixin implements sscextras.client.bodymorph.BodyMorphModels.Surface, sscextras.client.TrainerArmorFit.Part {
    @Unique private ModelPart sscExtras$armorRoot;
    @Unique private boolean sscExtras$armorBoot;
    public void sscExtras$armorRig(ModelPart root,boolean boots) { sscExtras$armorRoot=root;sscExtras$armorBoot=boots; }
    @Inject(method="render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumer;IIFFFF)V",at=@At("HEAD"),cancellable=true)
    private void trainerArmorSurface(net.minecraft.client.util.math.MatrixStack matrices,net.minecraft.client.render.VertexConsumer vertices,
            int light,int overlay,float red,float green,float blue,float alpha,CallbackInfo ci) {
        if(sscExtras$renderMaterial(matrices,light,overlay,red,green,blue,alpha)){ci.cancel();return;}
        if(sscExtras$renderArmor(matrices,vertices,light,overlay,red,green,blue,alpha))ci.cancel();
    }
    public boolean sscExtras$renderArmor(net.minecraft.client.util.math.MatrixStack matrices,net.minecraft.client.render.VertexConsumer vertices,
            int light,int overlay,float red,float green,float blue,float alpha) {
        if(sscExtras$armorRoot==null)return false;
        var part=(ModelPart)(Object)this;
        if(part.visible&&!part.hidden)sscextras.client.TrainerArmorFit.renderLeg(part,sscExtras$armorRoot,sscExtras$armorBoot,
                matrices,vertices,light,overlay,red,green,blue,alpha);
        return true;
    }
    @Unique private boolean sscExtras$reshaped;
    @Unique private float sscExtras$padTint=1;
    @Unique private sscextras.entities.player.bodymorph.BodyMorphState.Appearance sscExtras$appearance=sscextras.entities.player.bodymorph.BodyMorphState.Appearance.NATURAL;
    @Unique private sscextras.client.RiggedMesh.Part sscExtras$surfaceMesh;
    public void sscExtras$appearance(sscextras.entities.player.bodymorph.BodyMorphState.Appearance appearance) { sscExtras$appearance=appearance; }
    public boolean sscExtras$renderMaterial(net.minecraft.client.util.math.MatrixStack matrices,int light,int overlay,float red,float green,float blue,float alpha) {
        var context=sscextras.client.bodymorph.BodyPartMaterials.context();
        if(context==null||!sscextras.client.bodymorph.BodyPartMaterials.custom(sscExtras$appearance))return false;
        if(context.overlay())return true;
        var part=(ModelPart)(Object)this;
        if(!part.visible||part.hidden)return true;
        if(sscExtras$surfaceMesh==null)sscExtras$surfaceMesh=sscextras.client.RiggedMesh.cuboids(part);
        var texture=sscextras.client.bodymorph.BodyPartMaterials.texture(sscextras.client.bodymorph.BodyPartMaterials.PLAIN,sscExtras$appearance);
        matrices.push();part.rotate(matrices);
        sscextras.client.RiggedMesh.emit(sscExtras$surfaceMesh,matrices,null,context.buffers().getBuffer(sscextras.client.bodymorph.BodyPartMaterials.layer(texture,alpha)),light,
                red*sscExtras$padTint*sscextras.client.bodymorph.BodyPartMaterials.channel(sscExtras$appearance,16),
                green*sscExtras$padTint*sscextras.client.bodymorph.BodyPartMaterials.channel(sscExtras$appearance,8),
                blue*sscExtras$padTint*sscextras.client.bodymorph.BodyPartMaterials.channel(sscExtras$appearance,0),alpha,overlay);
        matrices.pop();
        if(context.nativeLayer()!=null)context.buffers().getBuffer(context.nativeLayer());
        return true;
    }
    @Shadow public boolean hidden;
    @Unique private boolean sscExtras$previousHidden;
    public boolean sscExtras$reshaped() { return sscExtras$reshaped; }
    public void sscExtras$reshaped(boolean active) {
        // Native skip-draw hides only this root's cuboids, retaining its children.
        // Oculus/Embeddium's cached traversal also respects this flag.
        if (active && !sscExtras$reshaped) sscExtras$previousHidden = hidden;
        if (active) hidden = true;
        else if (sscExtras$reshaped) hidden = sscExtras$previousHidden;
        sscExtras$reshaped = active;
    }
    public void sscExtras$padTint(float tint) { sscExtras$padTint = tint; }
    public float sscExtras$padTint() { return sscExtras$padTint; }
    @ModifyArgs(method="renderCuboids",at=@At(value="INVOKE",target="Lnet/minecraft/client/model/ModelPart$Cuboid;renderCuboid(Lnet/minecraft/client/util/math/MatrixStack$Entry;Lnet/minecraft/client/render/VertexConsumer;IIFFFF)V"))
    private void trainerPadTint(org.spongepowered.asm.mixin.injection.invoke.arg.Args args) {
        if(sscExtras$padTint!=1)for(int i=4;i<=6;i++)args.set(i,(float)args.get(i)*sscExtras$padTint);
    }
    @Inject(method = "renderCuboids", at = @At("HEAD"), cancellable = true)
    private void trainerArticulatedGeometry(CallbackInfo ci) { if (sscExtras$reshaped) ci.cancel(); }
}
