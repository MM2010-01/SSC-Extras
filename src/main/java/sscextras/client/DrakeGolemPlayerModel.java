package sscextras.client;

import java.io.IOException;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import org.joml.*;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemBody;

/** One 28-joint player skeleton drives saved stone geometry, equipment and first-person paws. */
public final class DrakeGolemPlayerModel extends AuthoredPlayerModel {
    private final RiggedMesh mesh;
    private final RiggedMesh eyelessHead;
    private final MeshEmission glowMeshes;
    private final DrakeGolemGear gear = new DrakeGolemGear();
    private final DrakeGolemRestraints restraints;
    private final Map<String,TrainerMeshMolds.Surface> moldSurfaces=new HashMap<>();
    public TrainerMeshMolds.Surface moldSurface(String bone) { return moldSurfaces.get(bone); }
    private final Map<String, ModelPart> joints = new LinkedHashMap<>();
    private final Map<String, Matrix4f> transforms = new LinkedHashMap<>();
    private record JointFrame(Vector3f pivot, Quaternionf basis, Vector3f scale) { }
    private final Map<String, JointFrame> frames;
    private AbstractClientPlayerEntity player;
    private VertexConsumerProvider buffers;
    private float delta;
    private FormTailPhysics.Drag tailDrag = FormTailPhysics.Drag.NONE;

    public DrakeGolemPlayerModel() { this(load()); }
    private DrakeGolemPlayerModel(RiggedMesh mesh) {
        this(mesh, frames(mesh));
    }
    private DrakeGolemPlayerModel(RiggedMesh mesh, Map<String, JointFrame> frames) {
        super(root(mesh, frames)); this.mesh = mesh; this.frames = frames; eyelessHead = load("drake_golem_eyeless");
        var glowTextures=new ArrayList<net.minecraft.util.Identifier>();
        for(boolean weathered:new boolean[]{false,true})for(boolean active:new boolean[]{false,true})
            glowTextures.add(texture(weathered, active, true));
        glowMeshes=new MeshEmission(java.util.stream.Stream.concat(mesh.bones.values().stream(),eyelessHead.bones.values().stream())
                .flatMap(bone->bone.parts().stream()).toList(),glowTextures);
        for (var bone : mesh.bones.values()) joints.put(bone.name(), switch (bone.name()) {
            case "bipedBody" -> body; case "bipedHead" -> head;
            case "bipedLeftArm" -> leftArm; case "bipedRightArm" -> rightArm;
            case "bipedLeftLeg" -> leftLeg; case "bipedRightLeg" -> rightLeg;
            default -> new ModelPart(List.of(), Map.of());
        });
        for(String name:List.of("left_front_paw","right_front_paw","left_hock","right_hock"))
            moldSurfaces.put(name,TrainerMeshMolds.prepare(mesh.bones.get(name).parts()));
        restraints = new DrakeGolemRestraints(this);
        applyPose(Map.of(), 0);
    }
    private static Map<String, JointFrame> frames(RiggedMesh mesh) {
        var frames = new LinkedHashMap<String, JointFrame>();
        for (var bone : mesh.bones.values())
            frames.put(bone.name(), new JointFrame(new Vector3f(bone.pivot()), new Quaternionf(), new Vector3f(1)));
        // The native torso runs from the chest toward the pelvis. Exclude the
        // dorsal spines and socket ornaments when fitting its physical volume.
        var torso = RiggedMesh.bounds(mesh.bones.get("bipedBody").parts().subList(0, 2));
        var center = new Vector3f(torso[0]).add(torso[1]).mul(.5f);
        var size = new Vector3f(torso[1]).sub(torso[0]);
        frames.put("bipedBody", new JointFrame(new Vector3f(center.x, center.y, torso[0].z),
                new Quaternionf().rotationX((float)java.lang.Math.PI / 2), new Vector3f(size.x/.5f, size.z/.75f, size.y/.25f)));
        for (String side : List.of("Left", "Right")) for (boolean front : new boolean[]{true, false}) {
            String name = "biped"+side+(front?"Arm":"Leg");
            String end = side.toLowerCase(java.util.Locale.ROOT)+(front?"_forearm":"_hind_shin");
            var bone = mesh.bones.get(name);
            var basis = new Quaternionf().rotationTo(new Vector3f(0,1,0), new Vector3f(mesh.bones.get(end).pivot()).sub(bone.pivot()).normalize());
            var inverse = new Quaternionf(basis).conjugate();
            var min = new Vector3f(Float.POSITIVE_INFINITY); var max = new Vector3f(Float.NEGATIVE_INFINITY);
            for (var part : bone.parts()) for (int i=0; i<part.vertices().length; i+=8) {
                var v=part.vertices(); var point=new Vector3f(v[i],v[i+1],v[i+2]).sub(bone.pivot()).rotate(inverse);
                min.min(point); max.max(point);
            }
            frames.put(name, new JointFrame(new Vector3f(bone.pivot()), basis, max.sub(min).div(.25f,.75f,.25f)));
        }
        frames.get("bipedHead").scale().set(1.08f,.62f,1.25f);
        return frames;
    }
    private static RiggedMesh load() {
        return load("drake_golem");
    }
    private static RiggedMesh load(String name) {
        try { return RiggedMesh.load(DrakeGolem.id("golem/"+name+".json"), DrakeGolem.id("textures/golem/")); }
        catch (IOException exception) { throw new IllegalStateException("Missing Drake Golem player rig", exception); }
    }
    private static ModelPart root(RiggedMesh mesh, Map<String, JointFrame> frames) {
        var children = new LinkedHashMap<String, ModelPart>();
        for (String name : List.of("head","hat","body","right_arm","left_arm","right_leg","left_leg",
                "ear","cloak","left_sleeve","right_sleeve","left_pants","right_pants","jacket"))
            children.put(name, new ModelPart(List.of(), Map.of()));
        var nativeNames = List.of("body", "head", "left_arm", "right_arm", "left_leg", "right_leg");
        for (int i = 0; i < PLAYER_JOINTS.size(); i++) {
            var name = PLAYER_JOINTS.get(i); var frame = frames.get(name);
            children.put(nativeNames.get(i), attachmentPart(mesh.bones.get(name).parts(), frame.pivot(), frame.basis(), frame.scale()));
        }
        return new ModelPart(List.of(), children);
    }
    @Override public void prepare(AbstractClientPlayerEntity player, VertexConsumerProvider buffers) { this.player = player; this.buffers = buffers; }
    @Override public void animate(float delta) {
        this.delta = delta;
        if (player.isInPose(net.minecraft.entity.EntityPose.SLEEPING) || sscextras.entities.petrification.Petrification.poseLocked(player)) {
            FormTailPhysics.reset(player);
            tailDrag = FormTailPhysics.Drag.NONE;
        } else tailDrag = FormTailPhysics.sample(player, delta);
    }
    @Override public void clear() { player = null; buffers = null; delta = 0; tailDrag = FormTailPhysics.Drag.NONE; }
    public FormTailPhysics.Drag tailDrag() { return tailDrag; }
    @Override public float renderScale() { return 1 / .9375f; }
    public RiggedMesh mesh() { return mesh; }
    public void renderEquipment(AbstractClientPlayerEntity wearer, MatrixStack matrices, VertexConsumerProvider buffers, int light) {
        gear.render(this, wearer, matrices, buffers, light);
        int pieces = sscextras.items.guardian.GuardianEquipment.visuals(wearer);
        boolean fitting = sscextras.events.farm.FarmPresentation.action(wearer) == sscextras.events.farm.FarmPresentation.COMMAND_COLLAR;
        boolean hideNeck = DrakeCameraControl.firstPersonBody(wearer);
        restraints.render(this, fitting || hideNeck ? pieces & ~4 : pieces, matrices, buffers, light);
        if (fitting && !hideNeck)
            restraints.fitCollar(this, sscextras.events.farm.FarmPresentation.actionTicks(wearer, delta), matrices, buffers, light);
    }
    public ModelPart joint(String name) { return joints.get(name); }
    @Override public Map<String, ModelPart> poseJoints() { return java.util.Collections.unmodifiableMap(joints); }
    @Override public void onPoseRestored() {
        // Through 1.35.0, saved Golem poses used these fixed torso scales and
        // world-aligned rest axes. Convert their native parts without changing
        // the saved pose, its ownership/token, or the visible statue posture.
        if (body.xScale!=1.85f || body.yScale!=.85f || body.zScale!=3.6f) return;
        for (String name : PLAYER_JOINTS) {
            var part=joints.get(name); var oldPivot=rest(name); var frame=frames.get(name);
            var rotation=new Quaternionf().rotationZYX(part.roll,part.yaw,part.pitch);
            var position=new Vector3f(frame.pivot()).sub(oldPivot).rotate(rotation)
                    .add(part.pivotX/16f,part.pivotY/16f,part.pivotZ/16f);
            var angle=new Matrix3f().rotation(rotation.mul(frame.basis())).getEulerAnglesZYX(new Vector3f());
            part.setPivot(position.x*16,position.y*16,position.z*16);
            part.setAngles(angle.x,angle.y,angle.z);
            part.xScale=frame.scale().x; part.yScale=frame.scale().y; part.zScale=frame.scale().z;
        }
        hat.copyTransform(head); jacket.copyTransform(body);
        leftSleeve.copyTransform(leftArm); rightSleeve.copyTransform(rightArm);
        leftPants.copyTransform(leftLeg); rightPants.copyTransform(rightLeg);
    }
    public int jointCount() { return joints.size(); }
    public Vector3f rest(String name) { return new Vector3f(mesh.bones.get(name).pivot()); }
    public Vector3f posedPoint(String name, Vector3f point) {
        var matrices=new MatrixStack(); transform(matrices,name);
        return matrices.peek().getPositionMatrix().transformPosition(point);
    }
    /** Saved-mesh deformation, read from the actual native part (including frozen poses). */
    public Quaternionf meshRotation(String name) {
        var part=joints.get(name);
        return new Quaternionf().rotationZYX(part.roll,part.yaw,part.pitch)
                .mul(new Quaternionf(frames.get(name).basis()).conjugate());
    }

    /** Local animation deltas are resolved through the saved hierarchy once per pose.
     * Native player parts are the same world-space joint objects used for rendering. */
    public void applyPose(Map<String, Vector3f> rotations, float bodyDrop) {
        transforms.clear();
        for (var bone : mesh.bones.values()) {
            var matrix = bone.parent() == null ? new Matrix4f() : new Matrix4f(transforms.get(bone.parent()));
            if (bone.name().equals("bipedBody")) matrix.translate(0, bodyDrop, 0);
            var pivot = bone.pivot(); var angle = rotations.getOrDefault(bone.name(), new Vector3f());
            matrix.translate(pivot).rotateZYX(angle.z, angle.y, angle.x).translate(-pivot.x,-pivot.y,-pivot.z);
            transforms.put(bone.name(), matrix);
            var frame = frames.get(bone.name());
            var part = joints.get(bone.name()); var position = matrix.transformPosition(new Vector3f(frame.pivot()));
            // JOML 1.10.5's quaternion ZYX extraction loses pitch with combined
            // yaw/pitch; the matrix extraction round-trips this exact joint basis.
            var rotation = new Matrix4f(matrix).rotate(frame.basis()).getEulerAnglesZYX(new Vector3f());
            part.setPivot(position.x*16, position.y*16, position.z*16);
            part.pitch = rotation.x; part.yaw = rotation.y; part.roll = rotation.z;
            part.xScale = frame.scale().x; part.yScale = frame.scale().y; part.zScale = frame.scale().z;
        }
        hat.copyTransform(head); jacket.copyTransform(body);
        leftSleeve.copyTransform(leftArm); rightSleeve.copyTransform(rightArm);
        leftPants.copyTransform(leftLeg); rightPants.copyTransform(rightLeg);
    }
    @Override public void setAngles(AbstractClientPlayerEntity player, float limbAngle, float limbDistance,
            float age, float headYaw, float headPitch) {
        DrakeGolemAnimation.pose(this, player, limbAngle, limbDistance, age, headYaw, headPitch, delta, handSwingProgress);
    }
    public void transform(MatrixStack matrices, String name) {
        // Rotation is read from the actual joint; armor and attachments see this same pose.
        var part = joints.get(name); var pivot = frames.get(name).pivot();
        matrices.translate(part.pivotX/16f, part.pivotY/16f, part.pivotZ/16f);
        matrices.multiply(meshRotation(name));
        matrices.translate(-pivot.x,-pivot.y,-pivot.z);
    }
    public void atJoint(MatrixStack matrices, String name) {
        transform(matrices,name); var pivot=rest(name); matrices.translate(pivot.x,pivot.y,pivot.z);
    }
    private String owner(String name) {
        var bone=mesh.bones.get(name);
        while (bone != null) {
            if (PLAYER_JOINTS.contains(bone.name())) return bone.name();
            bone=mesh.bones.get(bone.parent());
        }
        return null;
    }
    @Override public void render(MatrixStack matrices, VertexConsumer ignored, int light, int overlay,
            float red, float green, float blue, float alpha) {
        renderMesh(matrices,light,overlay,red,green,blue,alpha,null);
    }
    private void renderMesh(MatrixStack matrices, int light, int overlay, float red, float green, float blue, float alpha, String arm) {
        if (player==null || buffers==null) return;
        var state=DrakeGolemBody.get(player);
        boolean weathered=state!=null && state.weathered(), active=state==null || state.runesOn();
        boolean core=state==null || state.corePresent();
        boolean hideHead=arm==null && DrakeCameraControl.firstPersonBody(player);
        renderGeometry(matrices,buffers,light,overlay,red,green,blue,alpha,arm,weathered,active,core,hideHead,
                sscextras.entities.player.bodymorph.BodyMorphState.get(player),state!=null && state.eyeless());
    }
    public void renderResident(sscextras.entities.golem.DrakeWorkerEntity entity, float delta, MatrixStack matrices,
            VertexConsumerProvider buffers, int light) {
        setVisible(true); tailDrag=FormTailPhysics.Drag.NONE;
        DrakeGolemAnimation.resident(this,entity,delta);
        renderGeometry(matrices,buffers,light,OverlayTexture.DEFAULT_UV,1,1,1,1,null,entity.weathered(),!entity.resting() && entity.powered(),entity.corePresent(),false,null,entity.eyeless());
        restraints.render(this, entity.commandCollar() ? 4 : 0, matrices, buffers, light);
    }
    public void renderShell(sscextras.entities.guardian.GuardianShellEntity entity, float delta, MatrixStack matrices,
            VertexConsumerProvider buffers, int light) {
        child=false; setVisible(true); tailDrag=FormTailPhysics.Drag.NONE;
        DrakeGolemAnimation.shell(this,entity,delta);
        renderGeometry(matrices,buffers,light,OverlayTexture.DEFAULT_UV,1,1,1,1,null,entity.weathered(),false,entity.corePresent(),false,entity.bodyParts(),entity.drakeEyeless());
        gear.render(this, entity.drakeGear(), matrices, buffers, light);
        restraints.render(this, entity.equipment(), matrices, buffers, light);
    }
    static net.minecraft.util.Identifier texture(boolean weathered, boolean active, boolean emission) {
        return DrakeGolem.id("textures/golem/drake_golem" + (weathered ? "_weathered" : "")
                + (active ? "" : "_runes_off") + (emission ? "_emission.png" : ".png"));
    }
    private void renderGeometry(MatrixStack matrices, VertexConsumerProvider buffers, int light, int overlay,
            float red, float green, float blue, float alpha, String arm, boolean weathered, boolean active,
            boolean core, boolean hideHead, sscextras.entities.player.bodymorph.BodyMorphState appearanceOwner, boolean eyeless) {
        var color=texture(weathered,active,false); var glow=texture(weathered,active,true);
        for (var bone:mesh.bones.values()) {
            var owner=owner(bone.name());
            if (owner==null || !joints.get(owner).visible || arm!=null && !owner.equals(arm)
                    || hideHead && (owner.equals("bipedHead") || bone.name().equals("neck"))) continue;
            matrices.push(); transform(matrices,bone.name());
            var parts=eyeless && bone.name().equals("bipedHead") ? eyelessHead.bones.get("bipedHead").parts() : bone.parts();
            for (var part:parts) {
                if (part.core() && !core) continue;
                var appearance=part.bodyPart()==null || appearanceOwner==null?sscextras.entities.player.bodymorph.BodyMorphState.Appearance.NATURAL
                        :sscextras.client.bodymorph.BodyPartMaterials.appearance(appearanceOwner,part.bodyPart());
                var surface=sscextras.client.bodymorph.BodyPartMaterials.texture(color,appearance);
                var layer=sscextras.client.bodymorph.BodyPartMaterials.layer(surface,alpha);
                RiggedMesh.emit(part,matrices,null,buffers.getBuffer(layer),light,
                        red*sscextras.client.bodymorph.BodyPartMaterials.channel(appearance,16),
                        green*sscextras.client.bodymorph.BodyPartMaterials.channel(appearance,8),
                        blue*sscextras.client.bodymorph.BodyPartMaterials.channel(appearance,0),alpha,overlay);
                if (alpha==1) RiggedMesh.emit(glowMeshes.part(part,glow),matrices,null,buffers.getBuffer(RenderLayer.getEyes(glow)),
                        LightmapTextureManager.MAX_LIGHT_COORDINATE,1,1,1,1,overlay);
            }
            matrices.pop();
        }
    }
    @Override public void setArmAngle(Arm arm, MatrixStack matrices) {
        // Native item renderers which request an arm receive the articulated paw.
        atJoint(matrices,arm==Arm.LEFT?"left_front_paw":"right_front_paw");
    }
    @Override public void renderHand(MatrixStack matrices, int light, boolean left) {
        sneaking=riding=false; handSwingProgress=0; setVisible(true);
        DrakeGolemAnimation.pose(this,player,0,0,player.age,0,0,0,0);
        String arm=left?"bipedLeftArm":"bipedRightArm"; var pivot=rest(arm);
        matrices.push(); matrices.translate((left?5:-5)/16f,2/16f,0); matrices.scale(.75f,.75f,.75f);
        matrices.translate(-pivot.x,-pivot.y,-pivot.z);
        renderMesh(matrices,light,OverlayTexture.DEFAULT_UV,1,1,1,1,arm);
        gear.paw(this,player,matrices,buffers,light,left,true);
        restraints.hand(this,left,sscextras.items.guardian.GuardianEquipment.visuals(player),matrices,buffers,light); matrices.pop();
    }
}
