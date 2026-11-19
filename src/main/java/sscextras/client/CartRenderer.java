package sscextras.client;

import java.io.IOException;
import java.util.*;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import org.joml.Vector3f;
import sscextras.entities.cart.*;

/** The saved cart meshes are loaded once; movement and opening rotate their authored joints. */
public final class CartRenderer extends EntityRenderer<CartEntity> {
    private static final EnumMap<CartKind,Model> MODELS=new EnumMap<>(CartKind.class);
    private record Model(RiggedMesh mesh,Map<String,List<RiggedMesh.Bone>> children,Vector3f center,float itemScale) { }
    public CartRenderer(EntityRendererFactory.Context context) { super(context);shadowRadius=1.2f; }
    public static void reload() { MODELS.clear(); }
    private static Model model(CartKind kind) {
        return MODELS.computeIfAbsent(kind,key->{
            try {
                var mesh=RiggedMesh.load(Carts.id("models/carts/"+key.model+".json"),Carts.id("textures/carts/"));
                Map<String,List<RiggedMesh.Bone>> children=new HashMap<>();
                for(var bone:mesh.bones.values())children.computeIfAbsent(bone.parent(),ignored->new ArrayList<>()).add(bone);
                var bounds=RiggedMesh.bounds(mesh.bones.values().stream().flatMap(bone->bone.parts().stream()).toList());
                var size=new Vector3f(bounds[1]).sub(bounds[0]);
                return new Model(mesh,children,new Vector3f(bounds[0]).add(bounds[1]).mul(.5f),
                        .9f/Math.max(size.x,Math.max(size.y,size.z)));
            } catch(IOException e) { throw new IllegalStateException("Cannot load saved cart model "+key.id,e); }
        });
    }
    /** Native item rendering of the same retained geometry, in its authored rest pose. */
    public static void renderItem(CartKind kind,MatrixStack matrices,VertexConsumerProvider buffers,int light,int overlay) {
        var model=model(kind);
        matrices.push();matrices.translate(.5,.5,.5);
        matrices.scale(model.itemScale,-model.itemScale,-model.itemScale);
        matrices.translate(-model.center.x,-model.center.y,-model.center.z);
        for(var bone:model.mesh.bones.values())renderParts(model,bone,matrices,buffers,light,overlay);
        matrices.pop();
    }
    @Override public Identifier getTexture(CartEntity cart) { return Carts.id("textures/carts/cart_materials.png"); }
    @Override public boolean shouldRender(CartEntity entity,net.minecraft.client.render.Frustum frustum,double x,double y,double z) {
        return super.shouldRender(entity,frustum,x,y,z) || frustum.isVisible(entity.getBoundingBox().expand(4));
    }
    @Override public void render(CartEntity cart,float yaw,float delta,MatrixStack matrices,VertexConsumerProvider buffers,int light) {
        var model=model(cart.kind());
        matrices.push();matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180-yaw));
        matrices.scale(-1,-1,1);matrices.translate(0,-1.5,0);
        for(var bone:model.children.getOrDefault(null,List.of()))renderBone(model,bone,cart,delta,matrices,buffers,light);
        matrices.pop();
        var mount=cart.hauler();
        if(mount!=null) {
            double direction=Math.toRadians(yaw),steer=Math.toRadians(cart.steering());
            var forward=new Vec3d(-Math.sin(direction),0,Math.cos(direction));
            var sideways=new Vec3d(forward.z,0,-forward.x);
            float mountYaw=MathHelper.lerpAngleDegrees(delta,mount.prevBodyYaw,mount.bodyYaw);
            var mountSide=new Vec3d(Math.cos(Math.toRadians(mountYaw)),0,Math.sin(Math.toRadians(mountYaw)));
            for(int sign:cart.handLed()?new int[]{1}:new int[]{-1,1}) {
                double lx=sign*.71875*Math.cos(steer)-2.875*Math.sin(steer);
                double lz=1.125+sign*.71875*Math.sin(steer)+2.875*Math.cos(steer);
                var relative=sideways.multiply(lx).add(forward.multiply(lz)).add(0,1,0);
                var start=cart.getLerpedPos(delta).add(relative);
                var end=cart.handLed()?mount.getLeashPos(delta):mount.getLerpedPos(delta).add(mountSide.multiply(sign*mount.getWidth()*.42)).add(0,mount.getHeight()*.55,0);
                matrices.push();matrices.translate(relative.x,relative.y,relative.z);
                DrakeLeashRenderer.line(cart.getWorld(),matrices,buffers,start,end);matrices.pop();
            }
        }
        super.render(cart,yaw,delta,matrices,buffers,light);
    }
    private static void renderBone(Model model,RiggedMesh.Bone bone,CartEntity cart,float delta,MatrixStack matrices,VertexConsumerProvider buffers,int light) {
        matrices.push();var p=bone.pivot();float pitch=0,yaw=0;
        String name=bone.name();float open=MathHelper.lerp(delta,cart.previousLid,cart.lid);
        float parked=MathHelper.lerp(delta,cart.previousPark,cart.park);
        if(name.equals("rear_left") || name.equals("rear_right") || name.equals("front_left") || name.equals("front_right") || name.startsWith("seed_wheel_"))
            pitch=MathHelper.lerp(delta,cart.previousWheelAngle,cart.wheelAngle)*.483f/Math.max(.2f,1.5f-p.y);
        else if(name.equals("cutter_rotor") || name.equals("meter") || name.equals("seed_meter"))pitch=MathHelper.lerp(delta,cart.previousCutterAngle,cart.cutterAngle);
        else if(name.equals("cargo_lid"))pitch=(float)Math.toRadians(-100*open);
        else if(name.endsWith("hopper_lid"))pitch=(float)Math.toRadians(-105*open);
        else if(name.equals("service_cover"))pitch=(float)Math.toRadians(-90*open);
        else if(name.equals("park_leg"))pitch=(float)Math.toRadians(-90*(1-parked));
        else if(name.endsWith("row_lift"))pitch=(float)Math.toRadians(40*parked);
        else if(name.equals("rear_gate"))yaw=(float)Math.toRadians(90*MathHelper.lerp(delta,cart.previousGate,cart.gate));
        else if(name.equals(cart.kind()==CartKind.PASSENGER?"front_bogie":"drawbar"))yaw=(float)Math.toRadians(cart.steering());
        matrices.translate(p.x,p.y,p.z);
        if(yaw!=0)matrices.multiply(RotationAxis.POSITIVE_Y.rotation(yaw));
        if(pitch!=0)matrices.multiply(RotationAxis.POSITIVE_X.rotation(pitch));
        matrices.translate(-p.x,-p.y,-p.z);
        renderParts(model,bone,matrices,buffers,light,OverlayTexture.DEFAULT_UV);
        for(var child:model.children.getOrDefault(name,List.of()))renderBone(model,child,cart,delta,matrices,buffers,light);
        matrices.pop();
    }
    private static void renderParts(Model model,RiggedMesh.Bone bone,MatrixStack matrices,VertexConsumerProvider buffers,int light,int overlay) {
        for(var part:bone.parts())RiggedMesh.emit(part,matrices,null,buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(model.mesh.textures[part.texture()])),light,1,1,1,1,overlay);
    }
}
