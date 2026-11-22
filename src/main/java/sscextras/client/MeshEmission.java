package sscextras.client;

import java.io.IOException;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Identifier;

/** Resource-load selection for additive eyes layers. Never cuts faces or changes their UVs. */
public final class MeshEmission {
    private final Map<Identifier,IdentityHashMap<RiggedMesh.Part,RiggedMesh.Part>> selected=new HashMap<>();

    public MeshEmission(Collection<RiggedMesh.Part> parts,Collection<Identifier> textures) {
        var resources=MinecraftClient.getInstance().getResourceManager();
        for(var texture:new HashSet<>(textures)) {
            if(texture==null)continue;
            // Animated maps can expose other pixels later. Preserve their whole surface.
            if(resources.getResource(new Identifier(texture+".mcmeta")).isPresent())continue;
            var resource=resources.getResource(texture);if(resource.isEmpty())continue;
            try(var stream=resource.get().getInputStream();var image=NativeImage.read(stream)) {
                var byPart=new IdentityHashMap<RiggedMesh.Part,RiggedMesh.Part>();
                for(var part:parts)byPart.put(part,select(part,image));
                selected.put(texture,byPart);
            } catch(IOException ignored) { /* Leave unreadable resource handling to the native texture loader. */ }
        }
    }
    /** Unknown/animated resources conservatively retain every face; empty selections are legal. */
    public RiggedMesh.Part part(RiggedMesh.Part source,Identifier texture) {
        var parts=selected.get(texture);return parts==null?source:parts.getOrDefault(source,source);
    }
    static RiggedMesh.Part select(RiggedMesh.Part source,NativeImage image) {
        var vertices = source.vertices();
        var keep = new BitSet(vertices.length / 32);
        for (int i = 0; i < vertices.length; i += 32)
            if (lit(vertices, i, image)) keep.set(i / 32);
        return RiggedMesh.selectQuads(source, keep);
    }
    private static boolean lit(float[] v,int start,NativeImage image) {
        float minU=Float.POSITIVE_INFINITY,minV=minU,maxU=Float.NEGATIVE_INFINITY,maxV=maxU;
        for(int i=start;i<start+32;i+=8) {
            float u=v[i+3],w=v[i+4];if(!Float.isFinite(u)||!Float.isFinite(w)||u<0||u>1||w<0||w>1)return true;
            minU=Math.min(minU,u);maxU=Math.max(maxU,u);minV=Math.min(minV,w);maxV=Math.max(maxV,w);
        }
        // A texel of padding retains edge/filter contributions. Wrap at atlas boundaries.
        for(int y=(int)Math.floor(minV*image.getHeight())-1;y<=(int)Math.floor(maxV*image.getHeight())+1;y++)
            for(int x=(int)Math.floor(minU*image.getWidth())-1;x<=(int)Math.floor(maxU*image.getWidth())+1;x++)
                if((image.getColor(Math.floorMod(x,image.getWidth()),Math.floorMod(y,image.getHeight()))&0xffffff)!=0)return true;
        return false;
    }
}
