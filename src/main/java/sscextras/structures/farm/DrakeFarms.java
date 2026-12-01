package sscextras.structures.farm;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.world.gen.chunk.placement.StructurePlacementType;
import net.minecraft.world.gen.structure.StructureType;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeWorkerEntity;
import sscextras.events.farm.FarmCommands;
import sscextras.events.farm.FarmConversions;
import sscextras.events.farm.FarmLabor;
import sscextras.events.farm.FarmMarket;
import sscextras.events.farm.FarmPlots;
import sscextras.events.farm.FarmPresentation;
import sscextras.items.farm.DrakeFarmTicket;

public final class DrakeFarms {
    public static final StructurePieceType PIECE = Registry.register(Registries.STRUCTURE_PIECE, DrakeGolem.id("drake_farm"),
            (context, tag) -> new DrakeFarmPiece(tag));
    public static final StructureType<DrakeFarmStructure> STRUCTURE = Registry.register(Registries.STRUCTURE_TYPE,
            DrakeGolem.id("drake_farm"), () -> DrakeFarmStructure.CODEC);
    public static final StructurePlacementType<DrakeFarmPlacement> PLACEMENT = Registry.register(Registries.STRUCTURE_PLACEMENT,
            DrakeGolem.id("near_plains_village"), () -> DrakeFarmPlacement.CODEC);
    public static final EntityType<DrakeWorkerEntity> WORKER = Registry.register(Registries.ENTITY_TYPE, DrakeGolem.id("drake_worker"),
            FabricEntityTypeBuilder.create(SpawnGroup.CREATURE, DrakeWorkerEntity::new)
                    .dimensions(EntityDimensions.fixed(1.14f, 1.97f)).trackRangeBlocks(96).build());
    private DrakeFarms() { }
    public static void register() {
        ServerChunkEvents.CHUNK_LOAD.register(DrakeFarmPiece::checkSavedLights);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            for (var structure : server.getRegistryManager().get(net.minecraft.registry.RegistryKeys.STRUCTURE))
                if (structure instanceof DrakeFarmStructure farm) farm.clearPlacementCaches();
        });
        FabricDefaultAttributeRegistry.register(WORKER, DrakeWorkerEntity.attributes());
        sscextras.items.golem.DrakeGolemSpawnEgg.register();
        sscextras.entities.player.PlayerNames.register(DrakeGolem.id("farm"),250,p->{var name=((FarmPresentation)p).sscExtras$farmName();return name.isBlank()?null:net.minecraft.text.Text.literal(name);});
        FarmPlots.register(); FarmMarket.register(); DrakeFarmTicket.register();
        FarmCommands.register(); FarmLabor.register(); FarmConversions.register(); FarmStalls.register(); FarmMaintenance.register();
    }
}
