package sscextras.client;

import java.io.IOException;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sscextras.entities.player.bodymorph.*;
import sscextras.client.bodymorph.*;
import sscextras.events.farm.FarmPresentation;
import sscextras.items.goggles.HypnoGoggles;
import sscextras.blocks.pedestal.CursedPedestalBlockEntity;
import sscextras.blocks.pedestal.PedestalFitting;
import sscextras.items.morph.Clawthorn;
import sscextras.items.potions.SizePotion;

/** The fitting tool and transparent feed follow the same posed player joints as the worn equipment. */
public final class CursedPedestalRenderer {
    private static RiggedMesh mesh;
    private final TrainerMoldModel hardware = new TrainerMoldModel();
    private final TrainerEquipmentModel molds = new TrainerEquipmentModel();
    private final StretcherEquipmentModel stretchers = new StretcherEquipmentModel();
    private final VertexConsumerProvider.Immediate servingBuffers = VertexConsumerProvider.immediate(new BufferBuilder(1024));
    public static void clear() { mesh = null; }
    private static RiggedMesh mesh() {
        if (mesh == null) try { mesh = RiggedMesh.load(new Identifier("ssc-extras", "models/pedestal/feeder.json"),
                new Identifier("ssc-extras", "textures/pedestal/")); }
        catch (IOException error) { throw new IllegalStateException("Missing cursed pedestal feeder", error); }
        return mesh;
    }
    public void render(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack matrices,
                       VertexConsumerProvider buffers, int light, float delta) {
        if (!FarmPresentation.cursed(player)) return;
        int action = FarmPresentation.action(player);
        float ticks = FarmPresentation.actionTicks(player,delta);
        if (action < CursedPedestalBlockEntity.TUBE) fit(model, player, matrices, buffers, light, action, ticks);
        else feed(model, player, matrices, buffers, light, action, ticks);
    }
    private void fit(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack m,
                     VertexConsumerProvider b, int light, int action, float ticks) {
        if (PedestalFitting.present(player,action)
                || action==CursedPedestalBlockEntity.GOGGLES && HypnoGoggles.worn(player,false).isOf(HypnoGoggles.CURSED)) return;
        float amount = FarmFittingPose.fittingSlide(ticks);
        float close = MathHelper.clamp((amount-.65f)/.35f,0,1);close=close*close*(3-2*close);
        float side = action % 2 == 0 ? 1 : -1;
        Vector3f end;
        m.push();
        if (action < 4) {
            boolean arm=action<2,left=action%2==0;
            var root=arm?left?model.leftArm:model.rightArm:left?model.leftLeg:model.rightLeg;
            boolean changed=TrainerLimbModel.active(player,arm);
            float slide=14*(1-amount),opening=1+.3f*(1-close);
            var grip=changed?TrainerLimbModel.localPoint(TrainerLimbModel.joint(root,"upper"),side*2.9f,2,0)
                    :new Vector3f((arm?(left?1:-1):0)+side*2.9f,arm?1.5f:3.5f,0);
            end=TrainerLimbModel.localPoint(root,grip.x*opening,grip.y+slide,grip.z*opening);
            molds.limb(m,b,light,root,arm,left,changed,true,true,Claws.hasAdditions(player),slide,opening);
        } else {
            var root=action==6?model.body:model.head;
            var center=TrainerLimbModel.localPoint(root,0,action==6?11:action==7?-4:0,0);
            // The neck brace passes down over the head; the muzzle frame enters
            // from the nose, the tail frame from behind, and the visor from above.
            var offset=action==6?new Vector3f(0,20,0):action==5?new Vector3f(0,0,-18):new Vector3f(0,-18,0);
            offset=TrainerLimbModel.localPoint(root,offset.x,offset.y,offset.z)
                    .sub(root.pivotX,root.pivotY,root.pivotZ).mul(1-amount);
            float aperture=(action==4?1.3f:.4f)*(1-close);
            float sx=1+aperture,sy=action==5||action==6?1+aperture:1,sz=action==5||action==6?1:1+aperture;
            end=new Vector3f(center).add(offset).add(side*(action==4?4:action==6?5:4.6f)*sx,action==7?-1:0,0);
            m.translate(offset.x/16,offset.y/16,offset.z/16);
            m.translate(center.x/16,center.y/16,center.z/16);m.scale(sx,sy,sz);m.translate(-center.x/16,-center.y/16,-center.z/16);
            if (action == 4) {
                StretcherMeshes.at("neck",NeckDeformation.renderAmount(player)).emit("gear",1,m,
                        NeckDeformation.gearMatrices(model,player,m),b.getBuffer(RenderLayer.getEntityCutoutNoCull(StretcherMeshes.MATERIAL)),
                        light,1,1,1,1,OverlayTexture.DEFAULT_UV);
            } else if (action == 5) stretchers.snout(model,player,m,b,light);
            else if (action == 6) stretchers.spine(model,player,m,b,light);
            else { float extension=HypnoGogglesModel.fitPlayerHead(m,model,player);
                HypnoGogglesModel.render(m,b,light,HypnoGoggles.CURSED.getDefaultStack(),extension); }
        }
        m.pop();
        var base = FarmFittingPose.pedestalPoint(player,side*15,0,action==2||action==3||action==6?14:-12);
        var elbow = new Vector3f(base.x+side*2,Math.min(base.y-4,end.y-5),base.z);
        hardware.rod(m,b,light,base,elbow,2.5f,.65f); hardware.rod(m,b,light,elbow,end,1.8f,.8f);
        joint(m,b,light,end,1.1f);
    }
    /** Absolute current mouth point in the native model frame, including neck growth and the mouth-ring anchor. */
    public static Vector3f mouth(PlayerEntityModel<?> model, net.minecraft.entity.player.PlayerEntity player) {
        var local=StretcherMeshes.at("snout",SnoutDeformation.renderAmount(player)).pivot("mouth").mul(16);
        return TrainerLimbModel.localPoint(model.head,local.x,local.y,local.z-.2f);
    }
    public static Vector3f tubeBase(net.minecraft.entity.player.PlayerEntity player) {
        return FarmFittingPose.pedestalPoint(player,14,1,-18);
    }
    public static Vector3f[] tubePath(PlayerEntityModel<?> model,net.minecraft.entity.player.PlayerEntity player,float attach) {
        var mouth=mouth(model,player);var base=tubeBase(player);
        return new Vector3f[]{base,new Vector3f(base.x,mouth.y-4,mouth.z-7),
                new Vector3f(mouth.x,mouth.y-4,mouth.z-7),new Vector3f(mouth).add(0,0,-7*(1-attach))};
    }
    /** Transport the square section through each bend and intersect it with the shared miter plane.
     * Each segment keeps parallel edges and planar walls; adjacent segments use identical corners. */
    public static Vector3f[][] tubeRings(Vector3f[] path) {
        var direction=new Vector3f(path[1]).sub(path[0]).normalize();
        var rotation=new Quaternionf().rotationTo(new Vector3f(0,1,0),direction);
        var x=new Vector3f(1,0,0).rotate(rotation);var z=new Vector3f(0,0,1).rotate(rotation);
        var rings=new Vector3f[path.length][2];rings[0]=new Vector3f[]{new Vector3f(x),new Vector3f(z)};
        for(int i=1;i<path.length-1;i++) {
            var next=new Vector3f(path[i+1]).sub(path[i]).normalize();
            float divisor=1+direction.dot(next);
            rings[i][0]=new Vector3f(x).fma(-x.dot(next)/divisor,direction);
            rings[i][1]=new Vector3f(z).fma(-z.dot(next)/divisor,direction);
            rotation.rotationTo(direction,next);x.rotate(rotation);z.rotate(rotation);direction.set(next);
        }
        rings[path.length-1]=new Vector3f[]{x,z};return rings;
    }
    private void feed(PlayerEntityModel<?> model, AbstractClientPlayerEntity player, MatrixStack m,
                      VertexConsumerProvider b, int light, int action, float ticks) {
        float attach=action==CursedPedestalBlockEntity.TUBE?MathHelper.clamp(ticks/CursedPedestalBlockEntity.TUBE_TICKS,0,1):1;
        var path=tubePath(model,player,attach);var rings=tubeRings(path);
        float total=0; for(int i=1;i<path.length;i++) total+=path[i-1].distance(path[i]);
        boolean sizing=action==CursedPedestalBlockEntity.ENLARGE || action==CursedPedestalBlockEntity.SHRINK;
        int color=action==CursedPedestalBlockEntity.ENLARGE?SizePotion.ENLARGING.color()
                :action==CursedPedestalBlockEntity.SHRINK?SizePotion.SHRINKING.color():MorphTraining.MORPHABLE.getColor();
        float red=(color>>16&255)/255f, green=(color>>8&255)/255f, blue=(color&255)/255f;
        float fill=action==CursedPedestalBlockEntity.POTION||sizing?MathHelper.clamp(ticks/CursedPedestalBlockEntity.DOSE_TICKS,0,1)
                :action==CursedPedestalBlockEntity.TRAINING?1:0;
        // Draw the solid serving before transparent glass writes depth around it.
        if(action==CursedPedestalBlockEntity.CLAWTHORN) {
            float travel=MathHelper.clamp(ticks/CursedPedestalBlockEntity.FEED_TICKS,0,1);
            item(m,servingBuffers,light,Clawthorn.ITEM.getDefaultStack(),along(path,total*travel),.12f,ticks*.06f);
            // The shared provider defers item-atlas layers until after custom glass layers.
            // Flush only this serving's retained native buffer so glass can blend over the entire fruit.
            servingBuffers.draw();
        }
        float passed=0;
        for(int i=1;i<path.length;i++) {
            float length=path[i-1].distance(path[i]);
            float amount=MathHelper.clamp((fill*total-passed)/length,0,1);
            if(amount>0) hoseSegment("liquid",m,b,light,path,rings,i,amount,.72f,red,green,blue,.9f);
            hoseSegment("tube",m,b,light,path,rings,i,1,1.1f,.85f,.9f,1,.3f);
            passed+=length;
        }
        // Only the slab socket is metal; the exposed hose and bends stay clear.
        joint(m,b,light,path[0],1.2f);
        if(fill>0) {
            // A small pale pulse makes the continuing purple flow visible after the line is full.
            float travel=(player.age%40+MinecraftClient.getInstance().getTickDelta())/40f;
            if(travel<fill) {
                var point=along(path,total*travel);
                segment("liquid",m,b,light,point,new Vector3f(point).add(0,.35f,0),.48f,(1+red)/2,(1+green)/2,(1+blue)/2,1);
            }
        }
    }
    private static Vector3f along(Vector3f[] path,float distance) {
        for(int i=1;i<path.length;i++) { float length=path[i-1].distance(path[i]);
            if(distance<=length)return new Vector3f(path[i-1]).lerp(path[i],distance/length); distance-=length; }
        return new Vector3f(path[path.length-1]);
    }
    private static void item(MatrixStack m,VertexConsumerProvider b,int light,ItemStack stack,Vector3f at,float scale,float turn) {
        m.push();m.translate(at.x/16,at.y/16,at.z/16);m.multiply(new Quaternionf().rotationY(turn));m.scale(scale,-scale,-scale);
        MinecraftClient.getInstance().getItemRenderer().renderItem(stack,ModelTransformationMode.FIXED,light,OverlayTexture.DEFAULT_UV,m,b,null,0);m.pop();
    }
    private static void joint(MatrixStack m,VertexConsumerProvider b,int light,Vector3f at,float radius) {
        // Retained metal socket, used at the slab or the fitting arm's grip only.
        segment("coupler",m,b,light,new Vector3f(at).add(0,-.25f,0),new Vector3f(at).add(0,.25f,0),radius,.55f,.49f,.62f,1);
    }
    /** Each retained wall shares its end ring with the next wall: no caps, gaps or extra elbow geometry. */
    private static void hoseSegment(String name,MatrixStack m,VertexConsumerProvider b,int light,Vector3f[] path,
                                    Vector3f[][] rings,int index,float fill,float radius,float r,float g,float blue,float alpha) {
        var start=new Vector3f(path[index-1]).div(16);
        var end=new Vector3f(path[index-1]).lerp(path[index],fill).div(16);
        var first=rings[index-1];
        var lastX=new Vector3f(first[0]).lerp(rings[index][0],fill);
        var lastZ=new Vector3f(first[1]).lerp(rings[index][1],fill);
        var tip=new Vector3f();var origin=new Vector3f();var saved=mesh();
        for(var part:saved.bones.get(name).parts())RiggedMesh.emitMapped(part,point->{
            float along=point.y*16;
            float x=point.x*radius,z=point.z*radius;
            tip.set(lastX).mul(x).fma(z,lastZ);
            point.set(first[0]).mul(x).fma(z,first[1]).lerp(tip,along);
            return point.add(origin.set(start).lerp(end,along));
        },m,b.getBuffer(RenderLayer.getEntityTranslucent(saved.textures[part.texture()])),light,r,g,blue,alpha,OverlayTexture.DEFAULT_UV);
    }
    private static void segment(String name,MatrixStack m,VertexConsumerProvider b,int light,Vector3f from,Vector3f to,
                                float radius,float r,float g,float blue,float alpha) {
        var direction=new Vector3f(to).sub(from);float length=direction.length();if(length<.001f)return;
        m.push();m.translate(from.x/16,from.y/16,from.z/16);
        m.multiply(new Quaternionf().rotationTo(new Vector3f(0,1,0),direction.div(length)));m.scale(radius,length,radius);
        var saved=mesh();for(var part:saved.bones.get(name).parts())RiggedMesh.emit(part,m,null,
                b.getBuffer(alpha<1?RenderLayer.getEntityTranslucent(saved.textures[part.texture()]):RenderLayer.getEntityCutoutNoCull(saved.textures[part.texture()])),
                light,r,g,blue,alpha,OverlayTexture.DEFAULT_UV);m.pop();
    }
}
