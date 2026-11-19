package sscextras.entities.trainer;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import sscextras.blocks.trainer.PackagedDrakeTrainingSet;
import sscextras.items.trainer.QuadrupedalTrainer;

/** Explicitly created training mobs; no natural spawning habitat is registered. */
public final class EnchantedTrainingSet {
    public static final EntityType<EnchantedTrainingSetEntity> TYPE = Registry.register(Registries.ENTITY_TYPE,
            QuadrupedalTrainer.id("enchanted_quad_training_set"),
            FabricEntityTypeBuilder.create(SpawnGroup.MONSTER, EnchantedTrainingSetEntity::new)
                    .dimensions(EntityDimensions.fixed(.9f, 1.2f)).trackRangeBlocks(64).trackedUpdateRate(2).build());
    public static final Item SPAWN_EGG = Registry.register(Registries.ITEM,
            QuadrupedalTrainer.id("enchanted_quad_training_set_spawn_egg"),
            new SpawnEggItem(TYPE, 0xb8c2d1, 0xb87ce8, new Item.Settings()));
    public static final EntityType<EnchantedTrainingSetEntity> DRAKE_TYPE = Registry.register(Registries.ENTITY_TYPE,
            QuadrupedalTrainer.id("enchanted_drake_training_set"),
            FabricEntityTypeBuilder.create(SpawnGroup.MONSTER, EnchantedTrainingSetEntity::new)
                    .dimensions(EntityDimensions.fixed(.9f, 1.2f)).trackRangeBlocks(64).trackedUpdateRate(2).build());
    public static final Item DRAKE_SPAWN_EGG = Registry.register(Registries.ITEM,
            QuadrupedalTrainer.id("enchanted_drake_training_set_spawn_egg"),
            new SpawnEggItem(DRAKE_TYPE, 0x8268aa, 0xd9e1ee, new Item.Settings()));

    public static void register() {
        FabricDefaultAttributeRegistry.register(TYPE, EnchantedTrainingSetEntity.attributes());
        FabricDefaultAttributeRegistry.register(DRAKE_TYPE, EnchantedTrainingSetEntity.attributes());
        PackagedDrakeTrainingSet.register();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> {
            entries.add(SPAWN_EGG); entries.add(DRAKE_SPAWN_EGG);
        });
    }
    private EnchantedTrainingSet() { }
}
