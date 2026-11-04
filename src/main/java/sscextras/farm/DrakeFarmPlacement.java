package sscextras.farm;

import com.mojang.serialization.Codec;
import net.minecraft.world.gen.chunk.placement.StructurePlacementType;
import sscextras.worldgen.CompanionPlacement;

public final class DrakeFarmPlacement extends CompanionPlacement {
    public static final int OFFSET_CHUNKS = 16, SHARING_RADIUS_CHUNKS = 40;
    public static final Codec<DrakeFarmPlacement> CODEC = Codec.unit(DrakeFarmPlacement::new);
    public DrakeFarmPlacement() {
        super(entry -> entry.getKey().map(key -> key.getValue().toString().equals("minecraft:village_plains")).orElse(false), OFFSET_CHUNKS, 0);
    }
    @Override public StructurePlacementType<?> getType() { return DrakeFarms.PLACEMENT; }
}
