package sscextras.entities.drakes;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.world.gen.chunk.placement.StructurePlacementType;
import net.minecraft.world.gen.structure.StructureType;
import sscextras.screen.MountMerchantScreenHandler;
import sscextras.structures.drakes.DrakeStableMaintenance;
import sscextras.structures.drakes.MountMerchantMaintenance;
import sscextras.structures.drakes.MountMerchantPiece;
import sscextras.structures.drakes.MountMerchantPlacement;
import sscextras.structures.drakes.MountMerchantStructure;

public final class MountMerchants {
    public static final int STABLE_RANGE = 384;
    public static final int PRICE = 128;
    public static final EntityType<MountMerchantEntity> MERCHANT = Registry.register(Registries.ENTITY_TYPE, EarthenDrake.id("mount_merchant"),
            FabricEntityTypeBuilder.create(SpawnGroup.CREATURE, MountMerchantEntity::new)
                    .dimensions(EntityDimensions.fixed(.6f, 1.95f)).trackRangeBlocks(64).build());
    public static final EntityType<MountBuyerEntity> BUYER = Registry.register(Registries.ENTITY_TYPE, EarthenDrake.id("mount_buyer"),
            FabricEntityTypeBuilder.create(SpawnGroup.CREATURE, MountBuyerEntity::new)
                    .dimensions(EntityDimensions.fixed(.6f, 1.95f)).trackRangeBlocks(64).build());
    public static final ScreenHandlerType<MountMerchantScreenHandler> SCREEN = Registry.register(Registries.SCREEN_HANDLER,
            EarthenDrake.id("mount_merchant"), new net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType<>(MountMerchantScreenHandler::new));
    public static final StructurePieceType PIECE = Registry.register(Registries.STRUCTURE_PIECE,
            EarthenDrake.id("mount_merchant"), (context, nbt) -> new MountMerchantPiece(nbt));
    public static final StructureType<MountMerchantStructure> STRUCTURE = Registry.register(Registries.STRUCTURE_TYPE,
            EarthenDrake.id("mount_merchant"), () -> MountMerchantStructure.CODEC);
    public static final StructurePlacementType<MountMerchantPlacement> PLACEMENT = Registry.register(Registries.STRUCTURE_PLACEMENT,
            EarthenDrake.id("near_illagers"), () -> MountMerchantPlacement.CODEC);

    private MountMerchants() { }
    public static boolean trader(net.minecraft.entity.Entity entity) {
        return entity instanceof MountMerchantEntity || entity instanceof MountBuyerEntity;
    }
    public static void register() {
        FabricDefaultAttributeRegistry.register(MERCHANT, net.minecraft.entity.mob.PillagerEntity.createPillagerAttributes());
        FabricDefaultAttributeRegistry.register(BUYER, net.minecraft.entity.mob.PillagerEntity.createPillagerAttributes());
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
            if (!(player instanceof net.minecraft.server.network.ServerPlayerEntity serverPlayer)
                    || player.isCreative() || player.isSpectator()) return;
            for (var merchant : world.getEntitiesByClass(MountMerchantEntity.class,
                    new net.minecraft.util.math.Box(pos).expand(64), keeper -> keeper.isAlive() && !keeper.isRemoved() && keeper.site() != null)) {
                var expected = MountMerchantMaintenance.expected(merchant.site(), pos);
                if (expected != null && !expected.isAir() && DrakeStableMaintenance.matches(state, expected))
                    merchant.shopBlockBroken(serverPlayer);
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.getServer().getTicks() % 20 == 0) MountMarket.get(world.getServer()).tickVacancies(world);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof MountMerchantEntity merchant) merchant.interrupt();
            if (entity instanceof MountBuyerEntity buyer) buyer.interrupt();
        });
    }
}
