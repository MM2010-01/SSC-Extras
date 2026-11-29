package sscextras.client;

import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.PlayerModelPart;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.core.keyframe.AnimationPoint;
import sscextras.entities.kobold.KoboldEntity;
import sscextras.entities.kobold.KoboldMorph;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.petrification.Petrification;

/** Shared Kobold skeleton. Native player joints and all attached parts use the same posed frames. */
public final class KoboldPlayerModel extends AuthoredPlayerModel {
    private static final Identifier BLINK = new Identifier("ssc-extras","animations/kobold_blink.animation.json");
    private final Map<String,ModelPart> joints = new LinkedHashMap<>();
    private final Map<String,Matrix4f> frames = new LinkedHashMap<>();
    private final Vector3f scratch = new Vector3f();
    private KoboldGeometry geometry;
    private AbstractClientPlayerEntity player;
    private VertexConsumerProvider buffers;
    private FormTailPhysics.Drag drag = FormTailPhysics.Drag.NONE;
    private Identifier scales, playerSkin;
    private boolean blinkPlayer;

    public KoboldPlayerModel() {
        super(PlayerEntityModel.getTexturedModelData(Dilation.NONE,false).getRoot().createPart(64,64));
        var nativeParts = List.of(body,head,leftArm,rightArm,leftLeg,rightLeg);
        for (int i=0;i<PLAYER_JOINTS.size();i++) joints.put(PLAYER_JOINTS.get(i),nativeParts.get(i));
    }
    private void shape(KoboldGeometry.Shape shape) {
        geometry = KoboldGeometry.get(shape);
        if (frames.isEmpty()) for (String name : geometry.joints.keySet()) {
            joints.computeIfAbsent(name, key -> new ModelPart(List.of(),Map.of()));
            frames.put(name,new Matrix4f());
        }
    }
    @Override public void prepare(AbstractClientPlayerEntity player, VertexConsumerProvider buffers) {
        this.player=player; this.buffers=buffers;
        var state = BodyMorphState.get(player);
        int build = state.koboldBuild();
        int pigment = state.koboldScales(), eyes = state.koboldEyes();
        boolean slim = "slim".equals(player.getModel());
        var form = net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player);
        var preview = net.onixary.shapeShifterCurseFabric.util.FormTextureUtils.getPlayerForm_Render(player);
        if (preview != form) {
            int variant = KoboldMorph.BODIES.indexOf(preview);
            if (variant >= 0) build = variant*KoboldMorph.MAX/2;
            pigment = eyes = variant < 0 ? KoboldMorph.MAX/2 : KoboldMorph.MAX;
            shape(KoboldGeometry.Shape.uniform(pigment,build,slim));
        } else shape(new KoboldGeometry.Shape(state.entries(),0,state.koboldInherited(),build,slim));
        blinkPlayer = eyes > 0 || rest("bipedHead").growth() > 0;
        var atlas=KoboldTextures.player(player,KoboldMorph.nearest(build));
        var skin=player.getSkinTexture();
        if (Petrification.replaceTexture(player)) {
            scales=atlas;
            playerSkin=skin;
        } else {
            int eyeLift = Math.round(4*rest("bipedHead").growth());
            scales=KoboldSurfaces.texture(skin,atlas,pigment,eyes,eyeLift,false);
            playerSkin=geometry.hasSkin ? KoboldSurfaces.texture(skin,atlas,pigment,eyes,eyeLift,true) : null;
        }
    }
    @Override public void animate(float delta) {
        if (!Petrification.poseLocked(player) && !player.isSleeping()) drag=FormTailPhysics.sample(player,delta);
        else FormTailPhysics.reset(player);
    }
    @Override public void clear() { player=null; buffers=null; drag=FormTailPhysics.Drag.NONE; }
    @Override public Map<String,ModelPart> poseJoints() { return Collections.unmodifiableMap(joints); }
    @Override public float renderScale() { return geometry==null ? 1 : MathHelper.lerp(geometry.torso,1,1/.9375f); }

    @Override public void setAngles(AbstractClientPlayerEntity wearer,float stride,float speed,float age,float yaw,float pitch) {
        // Joint objects carry the previous wearer's solved world pose until this pass.
        joints.values().forEach(ModelPart::resetTransform);
        super.setAngles(wearer,stride,speed,age,yaw,pitch);
        pose(stride,speed,age,sneaking ? body.pivotY/16f : 0,blinkPlayer ? blink(wearer,age) : 0);
    }
    private static float blink(LivingEntity entity,float age) {
        if (entity.isSleeping()) return 1;
        var animations = GeckoLibCache.getBakedAnimations().get(BLINK);
        var clip = animations == null ? null : animations.getAnimation("blink");
        if (clip == null || clip.length() <= 0) return 0;
        double tick = (age + (entity.getUuid().hashCode() & 255)) % clip.length();
        for (var bone : clip.boneAnimations()) {
            if (!bone.boneName().equals("left_eyelid")) continue;
            for (var key : bone.positionKeyFrames().zKeyframes()) {
                double length = key.length();
                if (length > 0 && tick <= length) {
                    double start = key.startValue().get(), end = key.endValue().get();
                    if (start == end) return (float)start;
                    return (float)key.easingType().apply(new AnimationPoint(key,tick,length,start,end));
                }
                tick -= length;
            }
        }
        return 0;
    }
    private void pose(float stride,float speed,float age,float drop,float blink) {
        float torsoPitch=body.pitch;
        boolean crouching=player!=null && sneaking && !riding;
        for (var entry:geometry.joints.entrySet()) {
            String name=entry.getKey();
            var joint=entry.getValue(); float growth=joint.growth(); var pivot=joint.pivot(); var part=joints.get(name);
            var frame=frames.get(name);
            if (joint.parent()==null) frame.translation(0,geometry.floorOffset,0);
            else frame.set(frames.get(joint.parent()));
            float x=part.pitch, y=part.yaw, z=part.roll;
            if (name.equals("bipedBody")) frame.translate(0,drop,0);
            if (!PLAYER_JOINTS.contains(name)) {
                x=y=z=0;
                float cycle=MathHelper.cos(stride*.6662f) * speed * (name.startsWith("left") ? 1 : -1);
                if (name.endsWith("_shin")) x=Math.max(0,cycle)*.40f*growth;
                if (name.endsWith("_hock")) x=-Math.max(0,cycle)*.26f*growth;
                if (name.endsWith("_forearm")) x=-Math.max(0,cycle)*.20f*growth;
                if (blink != 0 && name.endsWith("_eyelid")) {
                    // Each authored pivot is parked one blink stroke behind its skull's front face.
                    float travel = pivot.z - rest("bipedHead").bounds()[0].z;
                    frame.translate(0,0,-blink*travel);
                }
                if (name.startsWith("tail_")) {
                    int segment=name.charAt(name.length()-1)-'0';
                    y=growth*(MathHelper.sin(age*.10f-segment*.42f)*.035f + drag.horizontal()*.12f);
                    x=growth*drag.vertical()*.09f;
                }
            }
            if (crouching) {
                // The hips and neck stay attached as the torso tips. Fold the
                // knees forward and the shins back while keeping the face level.
                if (name.equals("bipedHead") || name.endsWith("Arm")) x-=torsoPitch;
                if (name.endsWith("Leg")) x-=torsoPitch+.65f*growth;
                if (name.endsWith("_shin")) x+=1.13f*growth;
                if (name.endsWith("_hock")) x-=.48f*growth;
            }
            frame.translate(pivot).rotateZYX(z,y,x).translate(-pivot.x,-pivot.y,-pivot.z);
            frame.transformPosition(scratch.set(pivot)).mul(16);
            part.setPivot(scratch.x,scratch.y,scratch.z);
            frame.getEulerAnglesZYX(scratch);
            part.setAngles(scratch.x,scratch.y,scratch.z);
        }
        if (crouching) {
            // Vanilla places a crouching renderer 1/8 block lower in the world.
            // Align the supporting sole to the floor in that renderer's frame.
            float contact=Math.max(soleHeight("left_foot"),soleHeight("right_foot"));
            float correction=(1.5f-.125f/(.9375f*renderScale())-contact)*16;
            for (var part:joints.values()) part.pivotY+=correction;
        }
        hat.copyTransform(head); jacket.copyTransform(body); leftSleeve.copyTransform(leftArm); rightSleeve.copyTransform(rightArm);
        leftPants.copyTransform(leftLeg); rightPants.copyTransform(rightLeg);
    }
    private float soleHeight(String foot) {
        var bounds=rest(foot).bounds();
        scratch.set(bounds[0]).add(bounds[1]).mul(.5f);
        scratch.y=bounds[1].y;
        return frames.get(foot).transformPosition(scratch).y;
    }
    void transform(MatrixStack matrices,String name) {
        var pivot=geometry.joints.get(name).pivot();
        joints.get(name).rotate(matrices);
        matrices.translate(-pivot.x,-pivot.y,-pivot.z);
    }
    ModelPart joint(String name) { return joints.get(name); }
    KoboldGeometry.Joint rest(String name) { return geometry.joints.get(name); }
    float humanHeight() { return geometry.humanHeight; }
    @Override public ModelPart getRandomPart(net.minecraft.util.math.random.Random random) {
        if (geometry==null) return super.getRandomPart(random);
        String name=PLAYER_JOINTS.get(random.nextInt(PLAYER_JOINTS.size()));
        var part=geometry.attachment(name);
        part.copyTransform(joints.get(name));
        return part;
    }
    @Override public void setArmAngle(Arm arm,MatrixStack matrices) {
        boolean left=arm==Arm.LEFT;
        String hand=left?"left_hand":"right_hand";
        transform(matrices,hand);
        var grip=rest(hand).pivot();
        float growth = rest(hand).growth();
        float palmLength = (1-growth)*geometry.humanHeight*3/16;
        matrices.translate(grip.x+(left?-1:1)*MathHelper.lerp(growth,geometry.humanWidth,1)/16f,grip.y+palmLength-.625f,grip.z+.125f);
    }
    @Override public void render(MatrixStack matrices,VertexConsumer ignored,int light,int overlay,
                                 float red,float green,float blue,float alpha) {
        draw(matrices,light,overlay,red,green,blue,alpha,null);
    }
    private void draw(MatrixStack matrices,int light,int overlay,float red,float green,float blue,float alpha,String arm) {
        boolean stone=player!=null && Petrification.replaceTexture(player);
        Identifier atlas=stone?PetrificationClient.texture(scales):scales;
        var layer=sscextras.client.bodymorph.BodyPartMaterials.layer(atlas,alpha);
        drawPass(matrices,buffers.getBuffer(layer),light,overlay,red,green,blue,alpha,arm,false);
        if (player!=null && geometry.hasSkin) {
            var skin=stone ? PetrificationClient.texture(playerSkin) : playerSkin;
            drawPass(matrices,buffers.getBuffer(RenderLayer.getEntityTranslucent(skin)),light,overlay,
                    red,green,blue,alpha,arm,true);
        }
    }
    private void drawPass(MatrixStack matrices,VertexConsumer out,int light,int overlay,float red,float green,
                          float blue,float alpha,String arm,boolean skin) {
        var client=MinecraftClient.getInstance();
        boolean hideHead=player!=null && player==client.getCameraEntity() && client.options.getPerspective().isFirstPerson()
                && client.currentScreen==null;
        for (var entry:geometry.joints.entrySet()) {
            String name=entry.getKey(); var joint=entry.getValue();
            if (arm!=null && !arm.equals(joint.owner()) || hideHead && ("bipedHead".equals(joint.owner()) || name.equals("neck"))) continue;
            var parts=skin ? joint.skin() : joint.surface();
            if (parts.isEmpty() || joint.owner()!=null && !joints.get(joint.owner()).visible) continue;
            matrices.push();
            transform(matrices,name);
            for (var part:parts) {
                if (skin && part.texture()==1 && !visibleOuterSkin(joint.owner())) continue;
                RiggedMesh.emit(part,matrices,null,out,light,red,green,blue,skin ? alpha*(1-joint.growth()) : alpha,overlay);
            }
            matrices.pop();
        }
    }
    private boolean visibleOuterSkin(String joint) {
        return player.isPartVisible(switch (joint) {
            case "bipedHead" -> PlayerModelPart.HAT;
            case "bipedBody" -> PlayerModelPart.JACKET;
            case "bipedLeftArm" -> PlayerModelPart.LEFT_SLEEVE;
            case "bipedRightArm" -> PlayerModelPart.RIGHT_SLEEVE;
            case "bipedLeftLeg" -> PlayerModelPart.LEFT_PANTS_LEG;
            case "bipedRightLeg" -> PlayerModelPart.RIGHT_PANTS_LEG;
            default -> throw new IllegalArgumentException("Unknown player skin carrier "+joint);
        });
    }
    @Override public void renderHand(MatrixStack matrices,int light,boolean left) {
        sneaking=riding=false; handSwingProgress=0; setVisible(true);
        setAngles(player,0,0,0,0,0);
        String arm=left?"bipedLeftArm":"bipedRightArm";
        var pivot=rest(arm).pivot();
        matrices.push();
        matrices.translate((left?5:-5)/16f-pivot.x,2/16f-pivot.y,-pivot.z);
        draw(matrices,light,OverlayTexture.DEFAULT_UV,1,1,1,1,arm);
        matrices.pop();
    }
    void renderResident(KoboldEntity resident,float delta,MatrixStack matrices,VertexConsumerProvider buffers,int light) {
        this.buffers=buffers;
        shape(KoboldGeometry.Shape.uniform(KoboldMorph.MAX,resident.physique()*KoboldMorph.MAX/2,false));
        scales=KoboldTextures.atlas(resident.palette(),resident.physique());
        joints.values().forEach(ModelPart::resetTransform);
        float stride=resident.limbAnimator.getPos(delta),speed=resident.limbAnimator.getSpeed(delta);
        float swing=MathHelper.cos(stride*.6662f)*speed;
        leftLeg.pitch=rightArm.pitch=-swing; rightLeg.pitch=leftArm.pitch=swing;
        head.yaw=MathHelper.wrapDegrees(MathHelper.lerpAngleDegrees(delta,resident.prevHeadYaw,resident.headYaw)
                -MathHelper.lerpAngleDegrees(delta,resident.prevBodyYaw,resident.bodyYaw))*MathHelper.RADIANS_PER_DEGREE;
        head.pitch=resident.getPitch(delta)*MathHelper.RADIANS_PER_DEGREE;
        float age = resident.age+delta;
        float blinkAge = Petrification.poseLocked(resident) ? Petrification.state(resident).animationAge : age;
        pose(stride,speed,age,0,blink(resident,blinkAge));
        draw(matrices,light,net.minecraft.client.render.entity.LivingEntityRenderer.getOverlay(resident,0),1,1,1,1,null);
        clear();
    }
}
