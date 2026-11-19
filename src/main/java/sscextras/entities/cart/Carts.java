package sscextras.entities.cart;

import java.util.EnumMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.entity.*;
import net.minecraft.item.*;
import net.minecraft.registry.*;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.util.Identifier;
import sscextras.items.cart.CartItem;

public final class Carts {
    public static final TagKey<EntityType<?>> HAULERS=TagKey.of(RegistryKeys.ENTITY_TYPE,id("cart_haulers"));
    public static final EnumMap<CartKind,EntityType<CartEntity>> TYPES=new EnumMap<>(CartKind.class);
    public static final EnumMap<CartKind,CartItem> ITEMS=new EnumMap<>(CartKind.class);
    public static final ScreenHandlerType<CartScreenHandler> SCREEN=new ExtendedScreenHandlerType<>(CartScreenHandler::new);
    private Carts() { }
    public static Identifier id(String path) { return new Identifier("ssc-extras",path); }
    public static void register() {
        for (var kind:CartKind.values()) {
            TYPES.put(kind,Registry.register(Registries.ENTITY_TYPE,id(kind.id),
                    FabricEntityTypeBuilder.<CartEntity>create(SpawnGroup.MISC,(type,world)->new CartEntity(type,world,kind))
                    .dimensions(EntityDimensions.fixed(2.5f,kind.height)).trackRangeBlocks(96).trackedUpdateRate(2).build()));
            ITEMS.put(kind,Registry.register(Registries.ITEM,id(kind.id),new CartItem(kind)));
        }
        Registry.register(Registries.SCREEN_HANDLER,id("cart"),SCREEN);
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player,world,hand,target,hit)->CartTowing.useMount(player,target));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries->ITEMS.values().forEach(entries::add));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity,world)->{
            if (entity instanceof LivingEntity living && ((CartTowing.State)living).sscExtras$towedCart()!=null)
                ((CartTowing.State)living).sscExtras$towedCart().haulerUnloaded(living);
        });
    }
}
