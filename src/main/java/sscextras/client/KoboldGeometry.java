package sscextras.client;

import java.io.IOException;
import java.util.*;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.Identifier;
import sscextras.entities.kobold.KoboldParts;
import sscextras.entities.kobold.KoboldMorph;
import org.joml.Vector3f;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.BodyMorphState;

/** Immutable rest buffers, shared until the resource generation or a scroll parameter changes. */
final class KoboldGeometry {
    record Shape(Map<Identifier, BodyMorphState.Entry> entries, int baseline, int inherited, int build, boolean slim) {
        static Shape uniform(int units, int build, boolean slim) { return new Shape(Map.of(), units, 0, build, slim); }
        float growth(Identifier site) {
            var entry = entries.get(site);
            int units = entry == null ? baseline : KoboldParts.units(entry, inherited);
            return units / (float)BodyMorphState.MAX_PROGRESS;
        }
    }
    record Joint(String parent, String owner, float growth, Vector3f pivot, List<RiggedMesh.Part> surface, List<RiggedMesh.Part> skin,
                 Vector3f[] bounds) {}
    private static final Map<String,RiggedMesh> ENDPOINTS = new HashMap<>();
    private static final LinkedHashMap<Shape,KoboldGeometry> CACHE = new LinkedHashMap<>(32,.75f,true);
    private static int generation = -1;
    final Map<String,Joint> joints = new LinkedHashMap<>();
    private final Map<String,net.minecraft.client.model.ModelPart> attachments = new HashMap<>();
    net.minecraft.client.model.ModelPart attachment(String name) {
        return attachments.computeIfAbsent(name,key -> {
            var joint=joints.get(key);
            return AuthoredPlayerModel.attachmentPart(joint.surface(),joint.pivot(),new org.joml.Quaternionf(),new Vector3f(1));
        });
    }
    final float torso, floorOffset, humanWidth, humanHeight;
    final boolean hasSkin;
    static KoboldGeometry get(Shape shape) {
        if (generation != FormPlayerModels.generation()) {
            ENDPOINTS.clear(); CACHE.clear(); generation = FormPlayerModels.generation();
        }
        var mesh = CACHE.get(shape);
        if (mesh != null) return mesh;
        if (CACHE.size() == 32) CACHE.remove(CACHE.keySet().iterator().next());
        mesh = new KoboldGeometry(shape); CACHE.put(shape,mesh); return mesh;
    }
    private static RiggedMesh endpoint(String name) {
        return ENDPOINTS.computeIfAbsent(name, key -> {
            try { return RiggedMesh.load(BodyParts.id("kobold/"+key+".json"),BodyParts.id("textures/kobold/")); }
            catch (IOException error) { throw new IllegalStateException("Missing Kobold rig "+key,error); }
        });
    }
    private KoboldGeometry(Shape shape) {
        int max = BodyMorphState.MAX_PROGRESS;
        torso = shape.growth(BodyParts.BODY);
        humanWidth = KoboldMorph.widthFactor(shape.build);
        humanHeight = KoboldMorph.heightFactor(shape.build);
        boolean hasCarriers = false;
        float floor = Float.NEGATIVE_INFINITY;
        float build = shape.build * 2f/max;
        var human = endpoint(shape.slim ? "slim" : "human");
        var from = endpoint(build <= 1 ? "strong" : "average");
        var to = endpoint(build <= 1 ? "average" : "slender");
        float weight = build <= 1 ? build : build-1;
        for (var bone : from.bones.values()) {
            String name = bone.name(), parent = bone.parent();
            var other = to.bones.get(name); var start = human.bones.get(name);
            var endPivot = new Vector3f(bone.pivot()).lerp(other.pivot(),weight);
            float growth = bone.parts().isEmpty() ? torso : shape.growth(bone.parts().get(0).bodyPart());
            var humanPivot = humanPoint(new Vector3f(start.pivot()));
            var pivot = new Vector3f(humanPivot).lerp(endPivot,growth);
            if (parent != null) {
                var parentJoint = joints.get(parent);
                var endParent = new Vector3f(from.bones.get(parent).pivot()).lerp(to.bones.get(parent).pivot(),weight);
                var humanParent = human.bones.get(parent).pivot();
                pivot.set(start.pivot()).sub(humanParent).mul(humanWidth,humanHeight,humanWidth)
                        .lerp(new Vector3f(endPivot).sub(endParent),parentJoint.growth()).add(parentJoint.pivot());
            }
            String owner = AuthoredPlayerModel.PLAYER_JOINTS.contains(name) ? name : parent==null ? null : joints.get(parent).owner;
            var surface = new ArrayList<RiggedMesh.Part>(); var skins = new ArrayList<RiggedMesh.Part>();
            boolean eyelid = name.endsWith("_eyelid");
            for (int i=0;i<bone.parts().size();i++) {
                var a=bone.parts().get(i); var b=other.parts().get(i); var h=start.parts().get(i);
                float amount = shape.growth(a.bodyPart());
                if (h.texture()!=1 && amount==0 && !eyelid || h.texture()==1 && !a.core() && amount==1) continue;
                // Bring each independently blended surface to the mixed chain's attachment.
                var offset = new Vector3f(pivot).sub(new Vector3f(humanPivot).lerp(endPivot,amount));
                if (amount != growth && (a.bodyPart().getPath().endsWith("/pads") || a.bodyPart().getPath().endsWith("/claw"))) {
                    var attach = socket(a,b,weight,endPivot);
                    var humanAttach = humanPoint(new Vector3f(h.vertices()[0],h.vertices()[1],h.vertices()[2]));
                    offset.add(attach.sub(endPivot).sub(humanAttach.sub(humanPivot)).mul(growth-amount));
                }
                if (amount==1 && (weight==0 || weight==1) && offset.lengthSquared()<1e-12f) {
                    surface.add(weight==0?a:b); continue;
                }
                var vertices=a.vertices().clone();
                for (int j=0;j<vertices.length;j+=8) {
                    for (int k=0;k<8;k++) {
                        int v=j+k;
                        float destination=MathHelper.lerp(weight,a.vertices()[v],b.vertices()[v]);
                        float source = h.vertices()[v];
                        if (k==0 || k==2) source *= humanWidth;
                        if (k==1) source = 1.5f + (source-1.5f)*humanHeight;
                        vertices[v]=(k==3 || k==4) ? destination : MathHelper.lerp(amount,source,destination);
                        if (k<3) vertices[v]+=offset.get(k);
                    }
                    float norm=MathHelper.sqrt(vertices[j+5]*vertices[j+5]+vertices[j+6]*vertices[j+6]+vertices[j+7]*vertices[j+7]);
                    if(norm>0) for(int k=5;k<8;k++) vertices[j+k]/=norm;
                }
                surface.add(new RiggedMesh.Part(0,a.core(),vertices,null));
                if (amount<1 && h.texture()==1) {
                    var skin=vertices.clone();
                    for (int j=0;j<skin.length;j+=8) { skin[j+3]=h.vertices()[j+3]; skin[j+4]=h.vertices()[j+4]; }
                    skins.add(new RiggedMesh.Part(0,false,skin,null));
                    skins.add(outerSkin(owner,h,skin,1-amount));
                }
            }
            var core = surface.stream().filter(RiggedMesh.Part::core).toList();
            var bounds = RiggedMesh.bounds(core.isEmpty() ? surface : core);
            joints.put(name,new Joint(parent,owner,growth,pivot,List.copyOf(surface),List.copyOf(skins),bounds));
            hasCarriers |= !skins.isEmpty();
            if (name.endsWith("_foot") || name.contains("_toe_")) {
                var contact = RiggedMesh.bounds(surface);
                if (contact != null) floor = Math.max(floor,contact[1].y);
            }
        }
        floorOffset = 1.5f-floor;
        hasSkin = hasCarriers;
    }
    private Vector3f humanPoint(Vector3f point) {
        return point.sub(0,1.5f,0).mul(humanWidth,humanHeight,humanWidth).add(0,1.5f,0);
    }
    private static Vector3f socket(RiggedMesh.Part a,RiggedMesh.Part b,float weight,Vector3f joint) {
        // A claw grows out of its proximal end. A pad expands about its contact surface.
        if (a.bodyPart().getPath().endsWith("/pads")) {
            var aa=RiggedMesh.bounds(List.of(a)); var bb=RiggedMesh.bounds(List.of(b));
            return new Vector3f(aa[0]).add(aa[1]).mul(.5f).lerp(new Vector3f(bb[0]).add(bb[1]).mul(.5f),weight);
        }
        var nearest = new Vector3f();
        float distance = Float.POSITIVE_INFINITY;
        var point = new Vector3f();
        for (int i=0; i<a.vertices().length; i+=8) {
            point.set(MathHelper.lerp(weight,a.vertices()[i],b.vertices()[i]),MathHelper.lerp(weight,a.vertices()[i+1],b.vertices()[i+1]),
                    MathHelper.lerp(weight,a.vertices()[i+2],b.vertices()[i+2]));
            float d = point.distanceSquared(joint);
            if (d<distance) { nearest.set(point); distance=d; }
        }
        return nearest;
    }
    private RiggedMesh.Part outerSkin(String name,RiggedMesh.Part human,float[] inner,float remaining) {
        // Vanilla's six second-layer boxes share the base box layout at separate UV offsets.
        int u=switch (name) {
            case "bipedHead" -> 32;
            case "bipedLeftArm" -> 16;
            case "bipedLeftLeg" -> -16;
            default -> 0;
        };
        float v=u==0 ? .25f : 0;
        float dilation=remaining*(name.equals("bipedHead") ? .5f : .25f)/16;
        var bounds=RiggedMesh.bounds(List.of(human));
        var center=new Vector3f(bounds[0]).add(bounds[1]).mul(.5f);
        var shell=inner.clone();
        for (int i=0;i<shell.length;i+=8) {
            for (int axis=0;axis<3;axis++) shell[i+axis]+=dilation*(axis==1 ? humanHeight : humanWidth)
                    *Math.signum(human.vertices()[i+axis]-center.get(axis));
            shell[i+3]+=u/64f; shell[i+4]+=v;
        }
        return new RiggedMesh.Part(1,false,shell,null);
    }
}
