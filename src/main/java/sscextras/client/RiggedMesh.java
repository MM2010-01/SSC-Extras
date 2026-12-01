package sscextras.client;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Vector3f;

/** Saved mesh data shared by authored player rigs. Pose and texture policy belong to the caller. */
public final class RiggedMesh {
    public record Part(int texture, boolean core, float[] vertices, int[] tailJoints, Identifier bodyPart, Part exterior) {
        public Part(int texture, boolean core, float[] vertices, int[] tailJoints, Identifier bodyPart) {
            this(texture, core, vertices, tailJoints, bodyPart, null);
        }
        public Part(int texture, boolean core, float[] vertices, int[] tailJoints) { this(texture,core,vertices,tailJoints,null); }
    }
    public record Bone(String name, String parent, Vector3f pivot, List<Part> parts) { }
    public final Map<String, Bone> bones;
    public final Map<String, Part> namedParts;
    public final Identifier[] textures, emission;

    private RiggedMesh(Map<String, Bone> bones, Map<String, Part> namedParts, Identifier[] textures, Identifier[] emission) {
        this.namedParts = Map.copyOf(namedParts);
        this.bones = Collections.unmodifiableMap(bones); this.textures = textures; this.emission = emission;
    }

    public static RiggedMesh load(Identifier source, Identifier textureDirectory) throws IOException {
        var resources = MinecraftClient.getInstance().getResourceManager();
        JsonObject data;
        try (var reader = resources.getResourceOrThrow(source).getReader()) {
            data = JsonParser.parseReader(reader).getAsJsonObject();
        }
        var names = data.getAsJsonArray("textures");
        var textures = new Identifier[names.size()]; var emission = new Identifier[names.size()];
        for (int i = 0; i < names.size(); i++) {
            textures[i] = new Identifier(textureDirectory.getNamespace(), textureDirectory.getPath() + names.get(i).getAsString());
            var glow = new Identifier(textures[i].toString().replace(".png", "_emission.png"));
            if (resources.getResource(glow).isPresent()) emission[i] = glow;
        }
        var bones = new LinkedHashMap<String, Bone>();
        var namedParts = new HashMap<String, Part>();
        for (var value : data.getAsJsonArray("bones")) {
            var object = value.getAsJsonObject(); var parts = new ArrayList<Part>();
            for (var entry : object.getAsJsonArray("parts")) {
                var part = entry.getAsJsonObject(); int[] joints = null;
                if (part.has("tail_joints")) {
                    var array = part.getAsJsonArray("tail_joints"); joints = new int[array.size()];
                    for (int i = 0; i < joints.length; i++) joints[i] = array.get(i).getAsInt();
                }
                var full = new Part(part.get("texture").getAsInt(), part.get("core").getAsBoolean(),
                        floats(part.getAsJsonArray("vertices")), joints,
                        part.has("body_part") ? new Identifier(part.get("body_part").getAsString()) : null);
                var surface = part.has("interior_quads") ? withExterior(full, part.getAsJsonArray("interior_quads")) : full;
                parts.add(surface);
                if (part.has("name")) namedParts.put(part.get("name").getAsString(), surface);
            }
            String name = object.get("name").getAsString();
            String parent = object.get("parent").isJsonNull() ? null : object.get("parent").getAsString();
            if (bones.put(name, new Bone(name, parent, new Vector3f(floats(object.getAsJsonArray("pivot"))), List.copyOf(parts))) != null)
                throw new IOException("Duplicate rig bone in " + source + ": " + name);
        }
        for (var bone : bones.values()) if (bone.parent() != null && !bones.containsKey(bone.parent()))
            throw new IOException("Missing parent in " + source + ": " + bone.parent());
        return new RiggedMesh(bones, namedParts, textures, emission);
    }

    private static float[] floats(JsonArray array) {
        float[] result = new float[array.size()];
        for (int i = 0; i < result.length; i++) result[i] = array.get(i).getAsFloat();
        return result;
    }

    /** Keep the full authored order for translucent draws and for geometry consumers. */
    private static Part withExterior(Part full, JsonArray interior) throws IOException {
        if (interior.isEmpty()) return full;
        float[] vertices = full.vertices();
        int quads = vertices.length / 32;
        if (full.tailJoints() != null || vertices.length % 32 != 0 || interior.size() > quads)
            throw new IOException("Invalid interior quads on a rigged mesh part");
        var keep = new BitSet(quads);
        keep.set(0, quads);
        int previous = -1;
        for (var entry : interior) {
            int index = entry.getAsInt();
            if (index <= previous || index >= quads) throw new IOException("Invalid interior quad index " + index);
            keep.clear(index);
            previous = index;
        }
        return new Part(full.texture(), full.core(), vertices, null, full.bodyPart(), selectQuads(full, keep));
    }

    /** Copy a load-time face selection in authored order, keeping its joint bindings. */
    static Part selectQuads(Part source, BitSet keep) {
        int count = keep.cardinality();
        if (count * 32 == source.vertices().length) return source;
        var output = new float[count * 32];
        var joints = source.tailJoints() == null ? null : new int[count * 4];
        int next = 0;
        for (int quad = keep.nextSetBit(0); quad >= 0; quad = keep.nextSetBit(quad + 1)) {
            System.arraycopy(source.vertices(), quad * 32, output, next * 32, 32);
            if (joints != null) System.arraycopy(source.tailJoints(), quad * 4, joints, next * 4, 4);
            next++;
        }
        return new Part(source.texture(), source.core(), output, joints, source.bodyPart());
    }

    /** Unposed bounds in mesh coordinates; empty geometry has no bounds. */
    public static Vector3f[] bounds(List<Part> parts) {
        var min = new Vector3f(Float.POSITIVE_INFINITY); var max = new Vector3f(Float.NEGATIVE_INFINITY);
        for (var part : parts) for (int i = 0; i < part.vertices().length; i += 8) {
            var v = part.vertices(); var point = new Vector3f(v[i], v[i + 1], v[i + 2]);
            min.min(point); max.max(point);
        }
        return Float.isFinite(min.x) ? new Vector3f[]{min, max} : null;
    }

    /** Capture a baked native part in its own frame, retaining its UVs and static children. */
    public static Part cuboids(net.minecraft.client.model.ModelPart root) {
        return cuboids(root,path->true);
    }
    public static Part cuboids(net.minecraft.client.model.ModelPart root,java.util.function.Predicate<String> include) {
        var values = new ArrayList<Float>();
        var capture = new VertexConsumer() {
            private float x, y, z, u, v, nx, ny, nz;
            public VertexConsumer vertex(double x, double y, double z) { this.x=(float)x; this.y=(float)y; this.z=(float)z; return this; }
            public VertexConsumer color(int r, int g, int b, int a) { return this; }
            public VertexConsumer texture(float u, float v) { this.u=u; this.v=v; return this; }
            public VertexConsumer overlay(int u, int v) { return this; }
            public VertexConsumer light(int u, int v) { return this; }
            public VertexConsumer normal(float x, float y, float z) { nx=x; ny=y; nz=z; return this; }
            public void next() { for(float value:new float[]{x,y,z,u,v,nx,ny,nz})values.add(value); }
            public void fixedColor(int r, int g, int b, int a) { }
            public void unfixColor() { }
        };
        var matrices = new MatrixStack();
        root.rotate(matrices);
        matrices.peek().getPositionMatrix().invert();
        matrices.peek().getNormalMatrix().invert();
        root.forEachCuboid(matrices, (entry, path, index, cube) -> {
            if(include.test(path))cube.renderCuboid(entry,capture,0,0,1,1,1,1);
        });
        return new Part(0, false, floats(values), null);
    }

    /** Split existing textured faces at joint planes before a piecewise surface deformation. */
    public static Part deform(Part source, float[] planes, java.util.function.UnaryOperator<Vector3f> map) {
        return deform(source,planes,map,false);
    }
    /** Model-load preparation only. Keep unsplit quads; drawing resolves their two original normals. */
    public static Part prepareDeformation(Part source,float[] planes) {
        return deform(source,planes,point->point,true);
    }
    private static Part deform(Part source,float[] planes,java.util.function.UnaryOperator<Vector3f> map,boolean retainQuads) {
        var output=new ArrayList<Float>();float[] input=source.vertices();
        for(int i=0;i<input.length;i+=32) {
            boolean split=false;
            for(float plane:planes) {
                float min=Math.min(Math.min(input[i+1],input[i+9]),Math.min(input[i+17],input[i+25]));
                float max=Math.max(Math.max(input[i+1],input[i+9]),Math.max(input[i+17],input[i+25]));
                if(min<plane&&max>plane){split=true;break;}
            }
            if(retainQuads&&!split){for(int k=0;k<32;k++)output.add(input[i+k]);continue;}
            for(int triangle=0;triangle<2;triangle++) {
            if(triangle==1&&input[i+16]==input[i+24]&&input[i+17]==input[i+25]&&input[i+18]==input[i+26])continue;
            int[] corners=triangle==0?new int[]{0,1,2}:new int[]{2,3,0};
            List<float[]> polygon=new ArrayList<>();
            for(int v:corners)polygon.add(Arrays.copyOfRange(input,i+v*8,i+v*8+8));
            for(int section=0;section<=planes.length;section++) {
                var face=clip(clip(polygon,section==0?Float.NEGATIVE_INFINITY:planes[section-1],true),
                        section==planes.length?Float.POSITIVE_INFINITY:planes[section],false);
                if(face.size()<3)continue;
                for(var v:face) { var point=map.apply(new Vector3f(v[0],v[1],v[2]));v[0]=point.x;v[1]=point.y;v[2]=point.z; }
                for(int n=1;n<face.size()-1;n++) {
                    var a=face.get(0);var b=face.get(n);var c=face.get(n+1);
                    var normal=new Vector3f(b[0]-a[0],b[1]-a[1],b[2]-a[2]).cross(c[0]-a[0],c[1]-a[1],c[2]-a[2]);
                    if(normal.lengthSquared()<1e-10f)continue;normal.normalize();
                    for(var v:new float[][]{a,b,c,c}) { for(int k=0;k<5;k++)output.add(v[k]);output.add(normal.x);output.add(normal.y);output.add(normal.z); }
                }
            }
        }
        }
        return new Part(source.texture(),source.core(),floats(output),null,source.bodyPart());
    }

    /** Draw retained joint-cut faces; no clipping, mesh buffers or player-specific geometry caches. */
    public static void emitMapped(Part mesh,java.util.function.UnaryOperator<Vector3f> map,MatrixStack matrices,
            VertexConsumer consumer,int light,float red,float green,float blue,float alpha,int overlay) {
        var a=new Vector3f();var b=new Vector3f();var c=new Vector3f();var d=new Vector3f();
        var first=new Vector3f();var second=new Vector3f();var edge=new Vector3f();var v=mesh.vertices();
        for(int i=0;i<v.length;i+=32) {
            map.apply(a.set(v[i],v[i+1],v[i+2]));map.apply(b.set(v[i+8],v[i+9],v[i+10]));
            map.apply(c.set(v[i+16],v[i+17],v[i+18]));map.apply(d.set(v[i+24],v[i+25],v[i+26]));
            first.set(b).sub(a).cross(edge.set(c).sub(a));float area=first.lengthSquared();
            second.set(d).sub(c).cross(edge.set(a).sub(c));float other=second.lengthSquared();
            if(area>=1e-10f)first.normalize();if(other>=1e-10f)second.normalize();
            boolean quad=area>=1e-10f&&other>=1e-10f&&first.distanceSquared(second)<1e-12f;
            if(area>=1e-10f) {
                mappedVertex(a,first,v,i,matrices,consumer,light,red,green,blue,alpha,overlay);
                mappedVertex(b,first,v,i+8,matrices,consumer,light,red,green,blue,alpha,overlay);
                mappedVertex(c,first,v,i+16,matrices,consumer,light,red,green,blue,alpha,overlay);
                mappedVertex(quad?d:c,first,v,quad?i+24:i+16,matrices,consumer,light,red,green,blue,alpha,overlay);
            }
            if(!quad&&other>=1e-10f) {
                mappedVertex(c,second,v,i+16,matrices,consumer,light,red,green,blue,alpha,overlay);
                mappedVertex(d,second,v,i+24,matrices,consumer,light,red,green,blue,alpha,overlay);
                mappedVertex(a,second,v,i,matrices,consumer,light,red,green,blue,alpha,overlay);
                mappedVertex(a,second,v,i,matrices,consumer,light,red,green,blue,alpha,overlay);
            }
        }
    }
    private static void mappedVertex(Vector3f p,Vector3f n,float[] vertices,int i,MatrixStack m,VertexConsumer out,
            int light,float red,float green,float blue,float alpha,int overlay) {
        out.vertex(m.peek().getPositionMatrix(),p.x,p.y,p.z).color(red,green,blue,alpha)
                .texture(vertices[i+3],vertices[i+4]).overlay(overlay).light(light)
                .normal(m.peek().getNormalMatrix(),n.x,n.y,n.z).next();
    }

    /** Interpolate matching saved anchors directly into the consumer, retaining native joint bindings. */
    public static void emitInterpolated(Part a,Part b,float mix,MatrixStack matrices,MatrixStack.Entry[] joints,
            VertexConsumer out,int light,float red,float green,float blue,float alpha,int overlay) {
        if(mix==0||mix==1){emit(mix==0?a:b,matrices,joints,out,light,red,green,blue,alpha,overlay);return;}
        var p=new Vector3f();var n=new Vector3f();var v=a.vertices();var w=b.vertices();
        for(int i=0;i<v.length;i+=8) {
            p.set(lerp(mix,v,w,i),lerp(mix,v,w,i+1),lerp(mix,v,w,i+2));
            n.set(lerp(mix,v,w,i+5),lerp(mix,v,w,i+6),lerp(mix,v,w,i+7));
            float length=n.length();if(length>1e-7f)n.div(length);
            var entry=a.tailJoints()==null?matrices.peek():joints[a.tailJoints()[i/8]];
            entry.getPositionMatrix().transformPosition(p);entry.getNormalMatrix().transform(n);
            out.vertex(p.x,p.y,p.z).color(red,green,blue,alpha)
                    .texture(lerp(mix,v,w,i+3),lerp(mix,v,w,i+4)).overlay(overlay).light(light).normal(n.x,n.y,n.z).next();
        }
    }
    private static float lerp(float mix,float[] a,float[] b,int i) { return net.minecraft.util.math.MathHelper.lerp(mix,a[i],b[i]); }

    private static float[] floats(List<Float> values) {
        var result=new float[values.size()];for(int i=0;i<result.length;i++)result[i]=values.get(i);return result;
    }
    /** Clip a textured surface against n.dot(position) <= distance, without adding a cap. */
    public static Part clip(Part source, Vector3f normal, float distance, boolean inside) {
        var output=new ArrayList<Float>();var input=source.vertices();
        for(int i=0;i<input.length;i+=32) {
            var polygon=new ArrayList<float[]>();
            for(int v=0;v<4;v++)polygon.add(Arrays.copyOfRange(input,i+v*8,i+v*8+8));
            var face=clip(polygon,normal,distance,inside);
            for(int n=1;n<face.size()-1;n++) {
                var a=face.get(0);var b=face.get(n);var c=face.get(n+1);
                if(new Vector3f(b[0]-a[0],b[1]-a[1],b[2]-a[2]).cross(c[0]-a[0],c[1]-a[1],c[2]-a[2]).lengthSquared()<1e-14f)continue;
                for(var vertex:new float[][]{a,b,c,c})for(float value:vertex)output.add(value);
            }
        }
        return new Part(source.texture(),source.core(),floats(output),null,source.bodyPart());
    }
    private static List<float[]> clip(List<float[]> input,float plane,boolean above) {
        if(!Float.isFinite(plane))return input.stream().map(float[]::clone).toList();
        return clip(input,new Vector3f(0,1,0),plane,!above);
    }
    private static List<float[]> clip(List<float[]> input,Vector3f normal,float plane,boolean inside) {
        var result=new ArrayList<float[]>();if(input.isEmpty())return result;
        var prev=input.get(input.size()-1);float pd=normal.dot(prev[0],prev[1],prev[2])-plane;
        boolean was=inside?pd<=0:pd>=0;
        for(var curr:input) { float cd=normal.dot(curr[0],curr[1],curr[2])-plane;boolean keep=inside?cd<=0:cd>=0;
            if(keep!=was) { float t=pd/(pd-cd);float[] v=new float[8];for(int k=0;k<8;k++)v[k]=net.minecraft.util.math.MathHelper.lerp(t,prev[k],curr[k]);result.add(v); }
            if(keep)result.add(curr.clone());prev=curr;pd=cd;was=keep;
        }
        return result;
    }

    public static void emit(Part mesh, MatrixStack matrices, MatrixStack.Entry[] perVertexJoints,
            VertexConsumer consumer, int light, float red, float green, float blue, float alpha, int overlay) {
        emit(mesh, matrices, perVertexJoints, consumer, light, red, green, blue, alpha, overlay, null);
    }

    /** Optional native atlas sprite; query its UVs while drawing so animation visibility tracking remains native. */
    public static void emit(Part mesh, MatrixStack matrices, MatrixStack.Entry[] perVertexJoints,
            VertexConsumer consumer, int light, float red, float green, float blue, float alpha, int overlay,
            net.minecraft.client.texture.Sprite sprite) {
        float[] v = mesh.vertices();
        if (mesh.tailJoints() != null) {
            var p = new Vector3f(); var n = new Vector3f();
            for (int i = 0; i < v.length; i += 8) {
                var joint = perVertexJoints[mesh.tailJoints()[i / 8]];
                joint.getPositionMatrix().transformPosition(v[i], v[i+1], v[i+2], p);
                joint.getNormalMatrix().transform(v[i+5], v[i+6], v[i+7], n);
                consumer.vertex(p.x, p.y, p.z).color(red, green, blue, alpha)
                        .texture(sprite == null ? v[i+3] : sprite.getFrameU(v[i+3]*16),
                                sprite == null ? v[i+4] : sprite.getFrameV(v[i+4]*16))
                        .overlay(overlay).light(light).normal(n.x, n.y, n.z).next();
            }
            return;
        }
        var position = matrices.peek().getPositionMatrix(); var normal = matrices.peek().getNormalMatrix();
        for (int i = 0; i < v.length; i += 8) consumer.vertex(position, v[i], v[i+1], v[i+2])
                .color(red, green, blue, alpha)
                .texture(sprite == null ? v[i+3] : sprite.getFrameU(v[i+3]*16),
                        sprite == null ? v[i+4] : sprite.getFrameV(v[i+4]*16)).overlay(overlay)
                .light(light).normal(normal, v[i+5], v[i+6], v[i+7]).next();
    }
}
