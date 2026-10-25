package sscextras.client;

import mod.azure.azurelib.rewrite.render.armor.bone.AzArmorBoneContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import static sscextras.client.ArmorRigTransform.*;

/** Native Morphscale ankle ornaments follow the newly articulated hock and paw. */
public final class TrainerArmorFit {
    private TrainerArmorFit() { }
    private record Surface(RiggedMesh.Part source, java.util.List<Float> pose, boolean boots, RiggedMesh.Part fitted) { }
    private static final java.util.Map<net.minecraft.client.model.ModelPart,Surface> SURFACES=new java.util.WeakHashMap<>();

    public interface Part {
        void sscExtras$armorRig(net.minecraft.client.model.ModelPart root, boolean boots);
        boolean sscExtras$renderArmor(net.minecraft.client.util.math.MatrixStack matrices,net.minecraft.client.render.VertexConsumer vertices,
                int light,int overlay,float red,float green,float blue,float alpha);
    }
    /** Bind native armor surfaces to the same live player joints before the native material passes. */
    public static void bind(net.minecraft.client.render.entity.model.BipedEntityModel<?> armor,
            net.minecraft.client.render.entity.model.BipedEntityModel<?> body,EquipmentSlot slot) {
        boolean active=body instanceof PlayerEntityModel<?> && !(body instanceof AuthoredPlayerModel)
                &&(slot==EquipmentSlot.LEGS||slot==EquipmentSlot.FEET)
                &&body.leftLeg.hasChild("ssc_trainer_upper")&&TrainerLimbModel.joint(body.leftLeg,"upper").visible;
        ((Part)(Object)armor.leftLeg).sscExtras$armorRig(active?body.leftLeg:null,slot==EquipmentSlot.FEET);
        ((Part)(Object)armor.rightLeg).sscExtras$armorRig(active?body.rightLeg:null,slot==EquipmentSlot.FEET);
    }
    public static void renderLeg(net.minecraft.client.model.ModelPart armor,net.minecraft.client.model.ModelPart root,
            boolean boots,net.minecraft.client.util.math.MatrixStack matrices,net.minecraft.client.render.VertexConsumer vertices,
            int light,int overlay,float red,float green,float blue,float alpha) {
        if(armor.hidden)return;
        var pose=new java.util.ArrayList<Float>();
        for(String name:new String[]{"upper","lower","pastern","knee_joint","hock_joint","paw","toe0","toe1","toe2"}) {
            var part=TrainerLimbModel.joint(root,name);
            for(float value:new float[]{part.pivotX,part.pivotY,part.pivotZ,part.pitch,part.yaw,part.roll,part.xScale,part.yScale,part.zScale})pose.add(value);
        }
        var cached=SURFACES.get(armor);
        if(cached==null||cached.boots!=boots||!cached.pose.equals(pose)) {
            var source=cached==null?RiggedMesh.cuboids(armor):cached.source;
            var fitted=TrainerArmorShell.fit(source,root,boots);
            cached=new Surface(source,java.util.List.copyOf(pose),boots,fitted);SURFACES.put(armor,cached);
        }
        matrices.push();root.rotate(matrices);
        RiggedMesh.emit(cached.fitted,matrices,null,vertices,light,red,green,blue,alpha,overlay);
        matrices.pop();
    }
    public static void fit(PlayerEntity player, PlayerEntityModel<?> model, AzArmorBoneContext bones, EquipmentSlot slot) {
        if(slot==EquipmentSlot.HEAD && !(model instanceof AuthoredPlayerModel)
                && sscextras.client.bodymorph.SnoutDeformation.renderAmount(player)>0) {
            var frame=sscextras.client.bodymorph.StretcherMeshes.at("snout",
                    sscextras.client.bodymorph.SnoutDeformation.renderAmount(player));
            var min=frame.pivot("skull_min");var max=frame.pivot("skull_max");
            scale(bones.head,model.head.xScale*(max.x-min.x)*2,
                    model.head.yScale*-min.y*2,model.head.zScale*(max.z-min.z)*2);
            // Apply the skull's center offset in its actual posed head space.
            var pose=new net.minecraft.client.util.math.MatrixStack();model.head.rotate(pose);
            var center=new org.joml.Vector3f(0,0,(min.z+max.z)/2);
            pose.peek().getPositionMatrix().transformPosition(center);
            position(bones.head,center,0,0);
        }
        boolean quad=sscextras.player.PlayerStance.quadrupedal(player);
        if(slot==EquipmentSlot.LEGS&&!(model instanceof AuthoredPlayerModel)&&TrainerLimbModel.active(player,false)) {
            for(boolean left:new boolean[]{true,false}) {
                var root=left?model.leftLeg:model.rightLeg;var upper=TrainerLimbModel.joint(root,"upper");
                var bone=left?bones.leftLeg:bones.rightLeg;
                var pose=new net.minecraft.client.model.ModelPart(java.util.List.of(),java.util.Map.of());
                pose.copyTransform(root);pose.pitch+=upper.pitch;
                if(bone!=null)mod.azure.azurelib.util.RenderUtils.matchModelPartRot(pose,bone);
                position(bone,TrainerLimbModel.point(root,"upper"),left?2:-2,12);
                // Native SSC cuishes end seven pixels below their hip pivot.
                // Fit that reach to this actual upper bone, whose rest mesh is four pixels long.
                scale(bone,root.xScale*upper.xScale,root.yScale*upper.yScale*4/7,root.zScale*upper.zScale);
            }
        }
        if(model instanceof GuardianPlayerModel guardian && (quad||TrainerLimbModel.active(player,false))) {
            if(slot==EquipmentSlot.HEAD && quad && guardian.stage()<3) {
                // Horn tips are part of the authored head bounds, but the circlet
                // sits on the skull, not at the top of those tips.
                scale(bones.head,guardian.head.xScale,1,1);
            } else if(slot==EquipmentSlot.CHEST && quad) {
                // Native ornaments wrap the authored forearms; the vanilla shoulder
                // scale includes the Guardian's plates and is too wide here.
                for(boolean left:new boolean[]{true,false}) {
                    String owner=left?"bipedLeftArm":"bipedRightArm";
                    var bone=left?bones.leftArm:bones.rightArm;
                    var p=guardian.mesh().pivot(left?"left_forearm":"right_forearm");
                    p=TrainerGuardianRig.map(guardian,player,owner,p).add(left?-.08f:.08f,-.07f,.04f);
                    position(bone,guardian.posedPoint(owner,p),left?5:-5,2);scale(bone,1.15f,.65f,1.25f);
                }
            } else if(slot==EquipmentSlot.LEGS) {
                for(boolean left:new boolean[]{true,false}) {
                    String owner=left?"bipedLeftLeg":"bipedRightLeg";
                    var root=guardian.joint(owner);var bone=left?bones.leftLeg:bones.rightLeg;
                    var p=guardian.mesh().pivot(owner).add(left?-.025f:.025f,0,-.1f);
                    p=TrainerGuardianRig.map(guardian,player,owner,p);
                    var knee=TrainerGuardianRig.map(guardian,player,owner,TrainerGuardianRig.frameJoints(guardian,owner)[0]);
                    var hip=TrainerGuardianRig.map(guardian,player,owner,guardian.mesh().pivot(owner));
                    var pose=new net.minecraft.client.model.ModelPart(java.util.List.of(),java.util.Map.of());
                    pose.copyTransform(root);pose.pitch+=(float)Math.atan2(knee.z-hip.z,knee.y-hip.y);
                    if(bone!=null)mod.azure.azurelib.util.RenderUtils.matchModelPartRot(pose,bone);
                    position(bone,guardian.posedPoint(owner,p),left?2:-2,12);scale(bone,1.1f,.68f,1.15f);
                }
            }
        }
        if(slot!=EquipmentSlot.FEET || !TrainerLimbModel.active(player,false)
                && !(model instanceof GuardianPlayerModel && sscextras.player.PlayerStance.quadrupedal(player)))return;
        for(boolean left:new boolean[]{true,false}){
            var root=left?model.leftLeg:model.rightLeg;var bone=left?bones.leftBoot:bones.rightBoot;
            var p=TrainerLimbModel.point(root,"paw");
            if(model instanceof GuardianPlayerModel guardian){
                String owner=left?"bipedLeftLeg":"bipedRightLeg";
                p=TrainerGuardianRig.map(guardian,player,owner,guardian.mesh().pivot(left?"left_foot":"right_foot"));
                // The ornament's native ten-pixel ankle offset is local to the
                // leg. Rotate that offset with the same limb during each stride.
                p.y-=.62f;p=guardian.posedPoint(owner,p);
            } else {
                var paw=TrainerLimbModel.joint(root,"paw");
                p=TrainerLimbModel.localPoint(root,paw.pivotX,paw.pivotY-.62f*16,paw.pivotZ).div(16);
            }
            position(bone,p,left?2:-2,12);
            if(model instanceof GuardianPlayerModel guardian)scale(bone,1+guardian.stage()*.1f,1,1);
            else scale(bone,root.xScale*1.1f,1,root.zScale*1.1f);
        }
    }
}
