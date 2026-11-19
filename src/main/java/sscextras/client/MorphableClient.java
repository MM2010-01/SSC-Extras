package sscextras.client;

import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.render.fluid.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import sscextras.blocks.fluids.MorphableFluid;

public final class MorphableClient {
    private MorphableClient() { }
    public static void register() {
        FluidRenderHandlerRegistry.INSTANCE.register(MorphableFluid.STILL,MorphableFluid.FLOWING,
                new SimpleFluidRenderHandler(new Identifier("minecraft","block/water_still"),
                        new Identifier("minecraft","block/water_flow"),0xb58be8));
        BlockRenderLayerMap.INSTANCE.putFluids(RenderLayer.getTranslucent(),MorphableFluid.STILL,MorphableFluid.FLOWING);
        ColorProviderRegistry.ITEM.register((stack,tint)->tint==1?0xb58be8:-1,MorphableFluid.BUCKET);
    }
}
