package sscextras.client;

import java.util.*;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Rigid, hollow armor sleeves on the existing trainer bones; never edits the underlying limb. */
final class TrainerArmorShell {
    private TrainerArmorShell() { }
    private record Plane(Vector3f normal,float distance) { }
    private record Box(RiggedMesh.Part surface,List<Plane> planes) { }
    private static final String[] JOINTS={"upper","lower","pastern","knee_joint","hock_joint","paw","toe0","toe1","toe2"};

    static RiggedMesh.Part fit(RiggedMesh.Part material,ModelPart root,boolean boots) {
        if(material.vertices().length==0)return material;
        var atlas=new Atlas(material);
        var inner=new ArrayList<Box>();var outer=new ArrayList<Box>();
        // Match the approved 0.36-pixel outer margin for the native 0.5-pixel leggings dilation.
        float margin=Math.max(.28f,atlas.dilation()*.72f);
        for(String name:JOINTS) {
            var joint=TrainerLimbModel.joint(root,name);
            var skin=RiggedMesh.cuboids(joint,path->path.isEmpty());
            var bounds=RiggedMesh.bounds(List.of(skin));if(bounds==null)continue;
            float top=switch(name){case "upper"->0;case "lower"->1f/3;case "pastern"->2f/3;case "knee_joint"->.25f;case "hock_joint"->.55f;default->.84f;};
            float bottom=switch(name){case "upper"->1f/3;case "lower"->2f/3;case "knee_joint"->.42f;case "hock_joint"->2f/3;default->1;};
            inner.add(box(joint,bounds,.12f,name.equals("upper"),atlas,top,bottom,true));
            boolean covered=boots||name.equals("upper")||name.equals("lower")||name.endsWith("_joint");
            if(covered)outer.add(box(joint,bounds,margin,false,atlas,top,bottom,false));
        }
        var result=new ArrayList<RiggedMesh.Part>();
        // Boundary of the outer union minus the body-clearance union. Cutting the
        // actual neighboring bones leaves open sleeves and solid rims at the joins.
        for(int i=0;i<outer.size();i++) {
            var surface=outer.get(i).surface;
            for(int j=0;j<outer.size();j++)if(j!=i)surface=subtract(surface,outer.get(j),j>i);
            for(var cavity:inner)surface=subtract(surface,cavity);
            result.add(surface);
        }
        for(int i=0;i<inner.size();i++)for(int j=0;j<outer.size();j++) {
            var surface=intersection(inner.get(i).surface,outer.get(j));
            for(int k=0;k<j;k++)surface=subtract(surface,outer.get(k));
            for(int k=0;k<inner.size();k++)if(k!=i)surface=subtract(surface,inner.get(k),k>i);
            result.add(surface);
        }
        return join(result);
    }

    private static Box box(ModelPart joint,Vector3f[] bounds,float margin,boolean openHip,Atlas atlas,float top,float bottom,boolean inward) {
        var padding=new Vector3f(margin/joint.xScale,margin/joint.yScale,margin/joint.zScale).div(16);
        var min=new Vector3f(bounds[0]).sub(padding);var max=new Vector3f(bounds[1]).add(padding);
        if(openHip)min.y-=3/(16*joint.yScale);
        var stack=new MatrixStack();joint.rotate(stack);var transform=stack.peek().getPositionMatrix();
        Vector3f[] corners=new Vector3f[8];
        for(int i=0;i<8;i++)corners[i]=transform.transformPosition(new Vector3f((i&1)==0?min.x:max.x,(i&2)==0?min.y:max.y,(i&4)==0?min.z:max.z));
        int[][] faces={{0,4,6,2},{5,1,3,7},{0,1,5,4},{2,6,7,3},{1,0,2,3},{4,5,7,6}};
        var values=new ArrayList<Float>();var planes=new ArrayList<Plane>();
        for(int face=0;face<6;face++) {
            int[] indices=faces[face];var a=corners[indices[0]];var b=corners[indices[1]];var c=corners[indices[2]];
            var normal=new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).normalize();
            planes.add(new Plane(normal,normal.dot(a)));
            for(int v=0;v<4;v++) {
                int index=indices[inward?3-v:v];var p=corners[index];
                var uv=atlas.uv(face,(index&1)==0?0:1,(index&2)==0?0:1,(index&4)==0?0:1,top,bottom);
                for(float value:new float[]{p.x,p.y,p.z,uv.x,uv.y,normal.x*(inward?-1:1),normal.y*(inward?-1:1),normal.z*(inward?-1:1)})values.add(value);
            }
        }
        float[] data=new float[values.size()];for(int i=0;i<data.length;i++)data[i]=values.get(i);
        return new Box(new RiggedMesh.Part(0,false,data,null),planes);
    }
    private static RiggedMesh.Part intersection(RiggedMesh.Part surface,Box box) {
        for(var plane:box.planes)surface=RiggedMesh.clip(surface,plane.normal,plane.distance,true);
        return surface;
    }
    private static RiggedMesh.Part subtract(RiggedMesh.Part surface,Box box) {
        return subtract(surface,box,false);
    }
    private static RiggedMesh.Part subtract(RiggedMesh.Part surface,Box box,boolean keepBoundary) {
        var outside=new ArrayList<RiggedMesh.Part>();
        for(var plane:box.planes) {
            if(surface.vertices().length==0)break;
            // Coplanar toe/cap surfaces have one deterministic owner. A tiny
            // clipping tolerance avoids depth fighting without opening a visible seam.
            float distance=plane.distance+(keepBoundary?-2e-6f:2e-6f);
            outside.add(RiggedMesh.clip(surface,plane.normal,distance,false));
            surface=RiggedMesh.clip(surface,plane.normal,distance,true);
        }
        return join(outside);
    }
    private static RiggedMesh.Part join(List<RiggedMesh.Part> parts) {
        float[] data=new float[parts.stream().mapToInt(p->p.vertices().length).sum()];int offset=0;
        for(var part:parts){System.arraycopy(part.vertices(),0,data,offset,part.vertices().length);offset+=part.vertices().length;}
        return new RiggedMesh.Part(0,false,data,null);
    }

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
