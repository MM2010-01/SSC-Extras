package sscextras.client.bodymorph;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.entities.player.bodymorph.BodyParts;

/** Exact exported cube-index bindings. Reload replaces the table; no model-name inference during rendering. */
public final class NativeBodySurfaces {
    private static Map<Identifier,Map<String,List<Identifier>>> bindings;
    private static Map<Identifier,List<String>> pawBones;
    private static final Map<software.bernie.geckolib.cache.object.GeoBone,
            IdentityHashMap<software.bernie.geckolib.cache.object.GeoCube,Integer>> CUBE_INDICES = new IdentityHashMap<>();
    private static final List<String> DEFAULT_PAWS=List.of("bipedLeftArm","bipedRightArm","bipedLeftLeg","bipedRightLeg");
    private NativeBodySurfaces() { }
    public static void clear() { bindings=null; pawBones=null; CUBE_INDICES.clear(); }
    private static Map<Identifier,Map<String,List<Identifier>>> bindings() {
        if(bindings!=null)return bindings;
        var result=new LinkedHashMap<Identifier,Map<String,List<Identifier>>>();
        var paws=new LinkedHashMap<Identifier,List<String>>();
        try(var reader=MinecraftClient.getInstance().getResourceManager().getResourceOrThrow(BodyParts.id("body_morph/native_surfaces.json")).getReader()) {
            for(var form:JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                var bones=new LinkedHashMap<String,List<Identifier>>();
                for(var bone:form.getValue().getAsJsonObject().entrySet()) {
                    if(bone.getKey().equals("$paw_bones")) {
                        var names=new ArrayList<String>();for(var value:bone.getValue().getAsJsonArray())names.add(value.getAsString());
                        if(names.size()!=4)throw new IllegalStateException("Expected four native paw bones: "+form.getKey());
                        paws.put(new Identifier(form.getKey()),List.copyOf(names));continue;
                    }
                    var parts=new ArrayList<Identifier>();for(var value:bone.getValue().getAsJsonArray())parts.add(new Identifier(value.getAsString()));
                    bones.put(bone.getKey(),List.copyOf(parts));
                }
                result.put(new Identifier(form.getKey()),Map.copyOf(bones));
            }
        } catch(java.io.IOException exception) { throw new IllegalStateException("Missing native anatomy surfaces",exception); }
        pawBones=Map.copyOf(paws);bindings=Map.copyOf(result);return bindings;
    }
    public static boolean hasModel(PlayerEntity player) { return bindings().containsKey(FormUtils.getPlayerForm(player).getFormID()); }
    public static int pawIndex(PlayerEntity player,String bone) {
        bindings();return pawBones.getOrDefault(FormUtils.getPlayerForm(player).getFormID(),DEFAULT_PAWS).indexOf(bone);
    }
    public static boolean ownsLimb(PlayerEntity player,Identifier paw) {
        var form=bindings().get(FormUtils.getPlayerForm(player).getFormID());
        return form!=null&&form.getOrDefault("$limbs",List.of()).contains(paw);
    }
    public static Identifier part(PlayerEntity player,String bone,int cube) {
        return part(FormUtils.getPlayerForm(player).getFormID(), bone, cube);
    }
    public static Identifier part(Identifier formId, software.bernie.geckolib.cache.object.GeoBone bone,
                                  software.bernie.geckolib.cache.object.GeoCube cube) {
        var indices = CUBE_INDICES.computeIfAbsent(bone, key -> {
            var result = new IdentityHashMap<software.bernie.geckolib.cache.object.GeoCube,Integer>();
            var firstIndices = new HashMap<software.bernie.geckolib.cache.object.GeoCube,Integer>();
            var cubes = key.getCubes();
            for (int i = 0; i < cubes.size(); i++) {
                var cubeAtIndex = cubes.get(i);
                firstIndices.putIfAbsent(cubeAtIndex, i);
                result.put(cubeAtIndex, firstIndices.get(cubeAtIndex));
            }
            return result;
        });
        return part(formId, bone.getName(), indices.getOrDefault(cube, -1));
    }
    private static Identifier part(Identifier formId, String bone, int cube) {
        var form=bindings().get(formId);var parts=form==null?null:form.get(bone);
        return parts==null||cube<0||cube>=parts.size()?null:parts.get(cube);
    }
}
