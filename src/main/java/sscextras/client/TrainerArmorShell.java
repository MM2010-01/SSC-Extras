package sscextras.client;

import java.util.*;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Four rigid tube walls per leg section, baked once and drawn on the actual animated joints. */
final class TrainerArmorShell {
    private record Section(String joint,RiggedMesh.Part surface,float toeHalfWidth,float margin) { }
    private final List<Section> sections;
    private TrainerArmorShell(List<Section> sections) { this.sections=List.copyOf(sections); }

    static TrainerArmorShell fit(RiggedMesh.Part material,ModelPart root,boolean boots) {
        if(material.vertices().length==0)return new TrainerArmorShell(List.of());
        var atlas=new Atlas(material);
        float margin=Math.max(.28f,atlas.dilation()*.72f)/16;
        var sections=new ArrayList<Section>();
        String[] names=boots?new String[]{"upper","lower","pastern","knee_joint","hock_joint","paw","toe1"}
                :new String[]{"upper","lower","knee_joint","hock_joint"};
        for(String name:names) {
            var joint=TrainerLimbModel.joint(root,name);
            var bounds=RiggedMesh.bounds(List.of(RiggedMesh.cuboids(joint,path->path.isEmpty())));
            if(bounds==null)continue;
            float top=switch(name){case "upper"->0;case "lower"->1f/3;case "pastern"->2f/3;case "knee_joint"->.25f;case "hock_joint"->.55f;default->.84f;};
            float bottom=switch(name){case "upper"->1f/3;case "lower"->2f/3;case "knee_joint"->.42f;case "hock_joint"->2f/3;default->1;};
            var min=new Vector3f(bounds[0]).sub(margin,margin,margin);var max=new Vector3f(bounds[1]).add(margin,margin,margin);
            float toeHalfWidth=0;
            if(name.equals("toe1")) {
                // One toe box spans the three toes; adjacent coplanar boxes would depth-fight.
                toeHalfWidth=(bounds[1].x-bounds[0].x)/2;min.x=-1;max.x=1;
            }
            Vector3f[] corners=new Vector3f[8];
            for(int i=0;i<8;i++)corners[i]=new Vector3f((i&1)==0?min.x:max.x,(i&2)==0?min.y:max.y,(i&4)==0?min.z:max.z);
            int[][] faces={{0,4,6,2},{5,1,3,7},{0,1,5,4},{2,6,7,3},{1,0,2,3},{4,5,7,6}};
            boolean closed=boots&&(name.equals("paw")||name.startsWith("toe"));
            float[] values=new float[(closed?6:4)*32];int offset=0;
            for(int face=0;face<6;face++) {
                if(!closed&&(face==2||face==3))continue;
                int[] indices=faces[face];var a=corners[indices[0]];var b=corners[indices[1]];var c=corners[indices[2]];
                var normal=new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).normalize();
                for(int index:indices) {
                    var p=corners[index];var uv=atlas.uv(face,(index&1)==0?0:1,(index&2)==0?0:1,(index&4)==0?0:1,top,bottom);
                    for(float value:new float[]{p.x,p.y,p.z,uv.x,uv.y,normal.x,normal.y,normal.z})values[offset++]=value;
                }
            }
            sections.add(new Section(name,new RiggedMesh.Part(0,false,values,null),toeHalfWidth,margin));
        }
        return new TrainerArmorShell(sections);
    }

    void render(ModelPart root,MatrixStack matrices,VertexConsumer vertices,int light,int overlay,float red,float green,float blue,float alpha) {
        for(var section:sections) {
            matrices.push();var joint=TrainerLimbModel.joint(root,section.joint);joint.rotate(matrices);
            if(section.toeHalfWidth>0) {
                float spread=(TrainerLimbModel.joint(root,"toe2").pivotX-TrainerLimbModel.joint(root,"toe0").pivotX)/32;
                matrices.scale((spread+section.toeHalfWidth*joint.xScale+section.margin)/joint.xScale,1,1);
            }
            RiggedMesh.emit(section.surface,matrices,null,vertices,light,red,green,blue,alpha,overlay);
            matrices.pop();
        }
    }
    int vertexCount() { return sections.stream().mapToInt(section->section.surface.vertices().length/8).sum(); }

    /** Native baked face UVs retain the selected material, mirrored leg, dye, trim and glint passes. */
    private static final class Atlas {
        private final float[][] faces=new float[6][];
        private final Vector3f min,max;
        Atlas(RiggedMesh.Part material) {
            var bounds=RiggedMesh.bounds(List.of(material));min=bounds[0];max=bounds[1];
            float[] input=material.vertices();float[] sizes=new float[6];
            for(int i=0;i<input.length;i+=32) {
                float nx=input[i+5],ny=input[i+6],nz=input[i+7];
                int face=Math.abs(nx)>.5f?(nx<0?0:1):Math.abs(ny)>.5f?(ny<0?2:3):(nz<0?4:5);
                float area=new Vector3f(input[i+8]-input[i],input[i+9]-input[i+1],input[i+10]-input[i+2])
                        .cross(input[i+24]-input[i],input[i+25]-input[i+1],input[i+26]-input[i+2]).lengthSquared();
                if(faces[face]==null||area>sizes[face]){faces[face]=Arrays.copyOfRange(input,i,i+32);sizes[face]=area;}
            }
        }
        float dilation() { return Math.max(0,(max.x-min.x)*8-2); }
        Vector2f uv(int face,float x,float y,float z,float top,float bottom) {
            // New rims need opaque leg texels: vanilla leg cap patches are transparent.
            if(face==2||face==3){face=4;y=z;z=0;}
            var p=new Vector3f(MathHelper.lerp(x,min.x,max.x),MathHelper.lerp(MathHelper.lerp(y,top,bottom),min.y,max.y),MathHelper.lerp(z,min.z,max.z));
            var q=faces[face];if(q==null)q=faces[4];
            var d=new Vector3f(p).sub(q[0],q[1],q[2]);
            var u=new Vector3f(q[8]-q[0],q[9]-q[1],q[10]-q[2]);
            var v=new Vector3f(q[24]-q[0],q[25]-q[1],q[26]-q[2]);
            float a=d.dot(u)/u.lengthSquared(),b=d.dot(v)/v.lengthSquared();
            return new Vector2f(q[3]+a*(q[11]-q[3])+b*(q[27]-q[3]),q[4]+a*(q[12]-q[4])+b*(q[28]-q[4]));
        }
    }
}
