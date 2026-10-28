package sscextras.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import software.bernie.geckolib.cache.object.*;
import software.bernie.geckolib.renderer.GeoRenderer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sscextras.client.bodymorph.*;

@Mixin(value=GeoRenderer.class,remap=false)
public interface BodyPartGeoMixin {
    @WrapOperation(method="renderCubesOfBone",at=@At(value="INVOKE",target="Lsoftware/bernie/geckolib/renderer/GeoRenderer;renderCube(Lnet/minecraft/client/util/math/MatrixStack;Lsoftware/bernie/geckolib/cache/object/GeoCube;Lnet/minecraft/client/render/VertexConsumer;IIFFFF)V",remap=true),remap=false)
    default void bodySurface(GeoRenderer<?> renderer,MatrixStack matrices,GeoCube cube,VertexConsumer vertices,int light,int overlay,
            float red,float green,float blue,float alpha,Operation<Void> original,@Local(argsOnly=true) GeoBone bone) {
        var context=BodyPartMaterials.context();
        var site=context==null||light==0x7ffffffe?null:NativeBodySurfaces.part(context.player(),bone.getName(),bone.getCubes().indexOf(cube));
        var appearance=site==null||sscextras.petrification.Petrification.poseLocked(context.player())
                ?sscextras.bodymorph.BodyMorphState.Appearance.NATURAL:BodyPartMaterials.appearance(context.player(),site);
        if(!BodyPartMaterials.custom(appearance)){original.call(renderer,matrices,cube,vertices,light,overlay,red,green,blue,alpha);return;}
        var texture=BodyPartMaterials.texture(BodyPartMaterials.PLAIN,appearance);
        original.call(renderer,matrices,cube,context.buffers().getBuffer(BodyPartMaterials.layer(texture,alpha)),light,overlay,
                red*BodyPartMaterials.channel(appearance,16),green*BodyPartMaterials.channel(appearance,8),blue*BodyPartMaterials.channel(appearance,0),alpha);
        if(context.nativeLayer()!=null)context.buffers().getBuffer(context.nativeLayer());
    }
}
