package sscextras.client;

import io.wispforest.accessories.api.client.AccessoriesRendererRegistry;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;

/** SSC Extras' existing form-aware feature renderers own its fitted equipment. */
final class AccessoriesClientIntegration {
    static void register() {
        for (var item : Registries.ITEM) {
            if (item instanceof AccessoryItem && Registries.ITEM.getId(item).getNamespace().equals("ssc-extras"))
                AccessoriesRendererRegistry.registerNoRenderer(item);
        }
        AccessoriesRendererRegistry.registerNoRenderer(Items.SADDLE);
    }
}
