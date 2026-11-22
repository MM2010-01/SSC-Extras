package sscextras.client;

import java.util.LinkedHashMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.util.FormTextureUtils;
import sscextras.entities.kobold.KoboldAppearance;
import sscextras.entities.player.bodymorph.BodyParts;

final class KoboldTextures {
    private record Key(Identifier atlas, FormTextureUtils.ColorSetting colors) {}
    private static final LinkedHashMap<Key,Identifier> CUSTOM = new LinkedHashMap<>(32,.75f,true);
    private static final String[] PROFILES={"strong","average","slender"};
    static Identifier atlas(int preset,int body) {
        return BodyParts.id("textures/kobold/"+PROFILES[body]+"_"+KoboldAppearance.preset(preset).id()+".png");
    }
    static Identifier player(AbstractClientPlayerEntity player,int body) {
        int choice=sscextras.entities.player.bodymorph.BodyMorphState.get(player).koboldPalette();
        var atlas=atlas(KoboldAppearance.palette(player.getUuid(),choice),body);
        var mask=BodyParts.id("textures/kobold/"+PROFILES[body]+"_mask.png");
        if (FormTextureUtils.useTempFormTexture && player==MinecraftClient.getInstance().player && FormTextureUtils.tempFormTextureProcessor!=null)
            return FormTextureUtils.tempFormTextureProcessor.getTexture(atlas.hashCode(),"texture",atlas,mask,false);
        var colors=FormTextureUtils.getPlayerColorSetting(player);
        if (colors==null) return atlas;
        var key=new Key(atlas,colors);
        var cached=CUSTOM.get(key);
        if (cached!=null) return cached;
        var manager=MinecraftClient.getInstance().getTextureManager();
        if(CUSTOM.size()>=64) manager.destroyTexture(CUSTOM.remove(CUSTOM.keySet().iterator().next()));
        var baked=FormTextureUtils.BakeTexture(atlas,mask,colors,false);
        CUSTOM.put(key,baked); return baked;
    }
    static void clear() {
        KoboldSurfaces.clear();
        var manager=MinecraftClient.getInstance().getTextureManager();
        CUSTOM.values().forEach(manager::destroyTexture); CUSTOM.clear();
    }
}
