package sscextras.client.bodymorph;

import java.io.IOException;
import java.util.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector3f;
import sscextras.client.RiggedMesh;
import static sscextras.entities.player.bodymorph.BodyMorphState.MAX_PROGRESS;

/** Saved growth anchors shared by the snout/tail skin and their fitted equipment. Client resources only. */
public final class StretcherMeshes {
    public static final Identifier MATERIAL = new Identifier("ssc-extras","textures/entity/body_morph/stretcher-mold-materials.png");
    private static final Map<String,RiggedMesh[]> SOURCES = new HashMap<>();
    public record Frame(RiggedMesh first,RiggedMesh second,float mix) {
        /** Absolute rest pivot in renderer blocks; native part pivots use pixels. */
        public Vector3f pivot(String name) {
            if(mix==0||mix==1)return new Vector3f((mix==0?first:second).bones.get(name).pivot());
            return new Vector3f(first.bones.get(name).pivot()).lerp(second.bones.get(name).pivot(),mix);
        }
        public void emit(String name,int texture,net.minecraft.client.util.math.MatrixStack matrices,
                net.minecraft.client.util.math.MatrixStack.Entry[] joints,net.minecraft.client.render.VertexConsumer consumer,
                int light,float red,float green,float blue,float alpha,int overlay) {
            var a=first.bones.get(name).parts();var b=second.bones.get(name).parts();
            for(int i=0;i<a.size();i++)if(texture<0||a.get(i).texture()==texture)
                RiggedMesh.emitInterpolated(a.get(i),b.get(i),mix,matrices,joints,consumer,light,red,green,blue,alpha,overlay);
        }
    }
    private StretcherMeshes() { }
    public static void clear() { SOURCES.clear(); }
    public static Frame at(String kind,float progress) {
        int units = MathHelper.clamp(Math.round(progress * MAX_PROGRESS), 0, MAX_PROGRESS);
        var sources=SOURCES.computeIfAbsent(kind,StretcherMeshes::load);
        int scaled = units * (sources.length - 1);
        int first = Math.min(sources.length - 2, scaled / MAX_PROGRESS);
        float mix = (scaled - first * MAX_PROGRESS) / (float)MAX_PROGRESS;
        return new Frame(sources[first],sources[first+1],mix);
    }
    private static RiggedMesh[] load(String kind) {
        if(!kind.equals("snout")&&!kind.equals("tail")&&!kind.equals("neck"))throw new IllegalArgumentException("Unknown stretcher mesh: "+kind);
        var stages=new RiggedMesh[5];
        try {
            for(int i=0;i<stages.length;i++)stages[i]=RiggedMesh.load(
                    new Identifier("ssc-extras",String.format(Locale.ROOT,"models/body_morph/%s_%03d.json",kind,i*100/(stages.length-1))),
                    new Identifier("ssc-extras","textures/entity/body_morph/"));
        } catch(IOException error) { throw new IllegalStateException("Cannot load approved "+kind+" growth meshes",error); }
        for(int i=1;i<stages.length;i++) {
            if(!stages[0].bones.keySet().equals(stages[i].bones.keySet()))throw new IllegalStateException("Changed "+kind+" growth rig");
            for(var a:stages[0].bones.values()) {
                var b=stages[i].bones.get(a.name());
                if(!Objects.equals(a.parent(),b.parent())||a.parts().size()!=b.parts().size())throw new IllegalStateException("Changed growth bone: "+a.name());
                for(int n=0;n<a.parts().size();n++) {
                    var p=a.parts().get(n);var q=b.parts().get(n);
                    if(p.texture()!=q.texture()||p.core()!=q.core()||!Objects.equals(p.bodyPart(),q.bodyPart())
                            ||p.vertices().length!=q.vertices().length||!Arrays.equals(p.tailJoints(),q.tailJoints()))
                        throw new IllegalStateException("Changed growth topology: "+a.name());
                }
            }
        }
        return stages;
    }
}
