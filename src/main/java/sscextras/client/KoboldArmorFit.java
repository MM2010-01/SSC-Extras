package sscextras.client;

import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoArmorRenderer;
import software.bernie.geckolib.util.RenderUtils;

/** Scale the native ornaments to the interpolated skull, torso and limbs. Boots follow the foot joint. */
public final class KoboldArmorFit {
    private KoboldArmorFit() {}
    public static void fit(KoboldPlayerModel model,GeoArmorRenderer<?> armor,EquipmentSlot slot) {
        switch (slot) {
            case HEAD -> fitPart(model,armor.getHeadBone(),"bipedHead",0,0,.5f,.5f,.5f);
            case CHEST -> {
                fitPart(model,armor.getBodyBone(),"bipedBody",0,0,.5f,.75f,.25f);
                fitPart(model,armor.getLeftArmBone(),"bipedLeftArm",5,2,.25f,.75f,.25f);
                fitPart(model,armor.getRightArmBone(),"bipedRightArm",-5,2,.25f,.75f,.25f);
            }
            case LEGS -> {
                fitPart(model,armor.getLeftLegBone(),"bipedLeftLeg",2,12,.25f,.75f,.25f);
                fitPart(model,armor.getRightLegBone(),"bipedRightLeg",-2,12,.25f,.75f,.25f);
            }
            case FEET -> {
                boot(model,armor.getLeftBootBone(),"left_foot",2);
                boot(model,armor.getRightBootBone(),"right_foot",-2);
            }
            default -> {}
        }
    }
    private static void fitPart(KoboldPlayerModel model,GeoBone bone,String name,float x,float y,float w,float h,float d) {
        if (bone==null) return;
        var bounds=model.rest(name).bounds();
        var size=new Vector3f(bounds[1]).sub(bounds[0]);
        float human = (1-model.rest(name).growth())*model.humanHeight();
        if (name.endsWith("Arm")) size.y += human*3/16;
        if (name.endsWith("Leg")) size.y += human*2/16;
        var point=new Vector3f(bounds[0]).add(bounds[1]).mul(.5f);
        point.y=name.equals("bipedHead") ? bounds[1].y : bounds[0].y;
        if (name.endsWith("Arm")) {
            point.y+=size.y/6; point.x-=Math.signum(x)*size.x/4;
        }
        bind(model,bone,name,point,x,y);
        ArmorRigTransform.scale(bone,size.x/w,size.y/h,size.z/d);
    }
    private static void boot(KoboldPlayerModel model,GeoBone bone,String name,float x) {
        if (bone==null) return;
        var bounds=model.rest(name).bounds();
        var point=new Vector3f(bounds[0]).add(bounds[1]).mul(.5f);
        float g=model.rest(name).growth();
        float sy=net.minecraft.util.math.MathHelper.lerp(g,model.humanHeight(),.7f);
        // The SSC boot ornaments sit near the bottom of a twelve-pixel leg.
        point.y=bounds[1].y-.75f*sy;
        bind(model,bone,name,point,x,12);
        ArmorRigTransform.scale(bone,(bounds[1].x-bounds[0].x)/.25f,sy,(bounds[1].z-bounds[0].z)/.25f);
    }
    private static void bind(KoboldPlayerModel model,GeoBone bone,String name,Vector3f point,float x,float y) {
        var matrices=new MatrixStack(); model.transform(matrices,name);
        matrices.peek().getPositionMatrix().transformPosition(point);
        RenderUtils.matchModelPartRot(model.joint(name),bone);
        ArmorRigTransform.position(bone,point,x,y);
    }
}
