package sscextras.structures.drakes;

import com.mojang.serialization.Codec;
import net.minecraft.world.gen.chunk.placement.StructurePlacementType;
import sscextras.entities.drakes.MountMerchants;

public final class MountMerchantPlacement extends sscextras.structures.CompanionPlacement {
    public static final int OFFSET_CHUNKS = 16;
    public static final Codec<MountMerchantPlacement> CODEC = Codec.unit(MountMerchantPlacement::new);
    public MountMerchantPlacement() { super(MountMerchantPlacement::source, OFFSET_CHUNKS, 0); }
    static boolean source(net.minecraft.registry.entry.RegistryEntry<net.minecraft.world.gen.structure.Structure> structure) {
        return structure.getKey().map(key -> key.getValue().toString()).filter(id ->
                id.equals("minecraft:pillager_outpost") || id.equals("minecraft:mansion")).isPresent();
    }
    @Override public StructurePlacementType<?> getType() { return MountMerchants.PLACEMENT; }
}
