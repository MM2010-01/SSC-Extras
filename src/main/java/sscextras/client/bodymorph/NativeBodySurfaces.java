package sscextras.client.bodymorph;

import com.google.gson.*;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;
import net.minecraft.entity.player.PlayerEntity;
import net.onixary.shapeShifterCurseFabric.player_form.ability.FormAbilityManager;
import sscextras.bodymorph.BodyParts;

/** Exact exported cube-index bindings. Reload replaces the table; no model-name inference during rendering. */
public final class NativeBodySurfaces {
    private static Map<Identifier,Map<String,List<Identifier>>> bindings;
    private NativeBodySurfaces() { }
    public static void clear() { bindings=null; }
    private static Map<Identifier,Map<String,List<Identifier>>> bindings() {
        if(bindings!=null)return bindings;
        var result=new LinkedHashMap<Identifier,Map<String,List<Identifier>>>();
        try(var reader=MinecraftClient.getInstance().getResourceManager().getResourceOrThrow(BodyParts.id("body_morph/native_surfaces.json")).getReader()) {
            for(var form:JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                var bones=new LinkedHashMap<String,List<Identifier>>();
                for(var bone:form.getValue().getAsJsonObject().entrySet()) {
                    var parts=new ArrayList<Identifier>();for(var value:bone.getValue().getAsJsonArray())parts.add(new Identifier(value.getAsString()));
                    bones.put(bone.getKey(),List.copyOf(parts));
                }
                result.put(new Identifier(form.getKey()),Map.copyOf(bones));
            }
        } catch(java.io.IOException exception) { throw new IllegalStateException("Missing native anatomy surfaces",exception); }
        bindings=Map.copyOf(result);return bindings;
    }
    public static boolean hasModel(PlayerEntity player) { return bindings().containsKey(FormAbilityManager.getForm(player).FormID); }
    public static boolean ownsLimb(PlayerEntity player,Identifier paw) {
        var form=bindings().get(FormAbilityManager.getForm(player).FormID);
        return form!=null&&form.getOrDefault("$limbs",List.of()).contains(paw);
    }
    public static Identifier part(PlayerEntity player,String bone,int cube) {
        var form=bindings().get(FormAbilityManager.getForm(player).FormID);var parts=form==null?null:form.get(bone);
        return parts==null||cube<0||cube>=parts.size()?null:parts.get(cube);
    }
}
