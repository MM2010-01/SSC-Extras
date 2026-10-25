package sscextras.client.bodymorph;

import java.io.IOException;
import java.util.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector3f;
import sscextras.client.RiggedMesh;

/** Saved growth anchors shared by the snout/tail skin and their fitted equipment. Client resources only. */
public final class StretcherMeshes {
    public static final Identifier MATERIAL = new Identifier("ssc-extras","textures/entity/body_morph/stretcher-mold-materials.png");
    private static final Map<String,RiggedMesh[]> SOURCES = new HashMap<>();
    private static final Map<String,Frame> FRAMES = new LinkedHashMap<>(32,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,Frame> entry) { return size()>32; }
    };
    public record Frame(Map<String,RiggedMesh.Bone> bones) {
        public RiggedMesh.Bone bone(String name) { return Objects.requireNonNull(bones.get(name),name); }
        /** Absolute rest pivot in renderer blocks; native part pivots use pixels. */
        public Vector3f pivot(String name) { return new Vector3f(bone(name).pivot()); }
    }
    private StretcherMeshes() { }
    public static void clear() { SOURCES.clear();FRAMES.clear(); }
    public static Frame at(String kind,float progress) {
        int units=MathHelper.clamp(Math.round(progress*24000),0,24000);
        String key=kind+":"+units;Frame frame=FRAMES.get(key);if(frame!=null)return frame;
        var sources=SOURCES.computeIfAbsent(kind,StretcherMeshes::load);
        int first=Math.min(3,units/6000);float mix=(units-first*6000)/6000f;
        if(mix==0)frame=new Frame(sources[first].bones);
        else if(mix==1)frame=new Frame(sources[first+1].bones);
        else {
            var bones=new LinkedHashMap<String,RiggedMesh.Bone>();
            for(var a:sources[first].bones.values()) {
                var b=sources[first+1].bones.get(a.name());var parts=new ArrayList<RiggedMesh.Part>();
                for(int i=0;i<a.parts().size();i++) {
                    var p=a.parts().get(i);var q=b.parts().get(i);float[] vertices=new float[p.vertices().length];
                    for(int n=0;n<vertices.length;n++)vertices[n]=MathHelper.lerp(mix,p.vertices()[n],q.vertices()[n]);
                    for(int n=0;n<vertices.length;n+=8) {
                        float x=vertices[n+5],y=vertices[n+6],z=vertices[n+7],length=MathHelper.sqrt(x*x+y*y+z*z);
                        if(length>1e-7f){vertices[n+5]/=length;vertices[n+6]/=length;vertices[n+7]/=length;}
                    }
                    parts.add(new RiggedMesh.Part(p.texture(),p.core(),vertices,p.tailJoints(),p.bodyPart()));
                }
                bones.put(a.name(),new RiggedMesh.Bone(a.name(),a.parent(),new Vector3f(a.pivot()).lerp(b.pivot(),mix),List.copyOf(parts)));
            }
            frame=new Frame(Collections.unmodifiableMap(bones));
        }
        FRAMES.put(key,frame);return frame;
    }
    private static RiggedMesh[] load(String kind) {
        if(!kind.equals("snout")&&!kind.equals("tail"))throw new IllegalArgumentException("Unknown stretcher mesh: "+kind);
        var stages=new RiggedMesh[5];
        try {
            for(int i=0;i<stages.length;i++)stages[i]=RiggedMesh.load(
                    new Identifier("ssc-extras",String.format(Locale.ROOT,"models/body_morph/%s_%03d.json",kind,i*25)),
                    new Identifier("ssc-extras","textures/entity/body_morph/"));
        } catch(IOException error) { throw new IllegalStateException("Cannot load approved "+kind+" growth meshes",error); }
        for(int i=1;i<stages.length;i++) {
            if(!stages[0].bones.keySet().equals(stages[i].bones.keySet()))throw new IllegalStateException("Changed "+kind+" growth rig");
            for(var a:stages[0].bones.values()) {
                var b=stages[i].bones.get(a.name());
                if(!Objects.equals(a.parent(),b.parent())||a.parts().size()!=b.parts().size())throw new IllegalStateException("Changed growth bone: "+a.name());
                for(int n=0;n<a.parts().size();n++) {
                    var p=a.parts().get(n);var q=b.parts().get(n);
                    if(p.texture()!=q.texture()||p.vertices().length!=q.vertices().length||!Arrays.equals(p.tailJoints(),q.tailJoints()))
                        throw new IllegalStateException("Changed growth topology: "+a.name());
                }
            }
        }
        return stages;
    }
}
