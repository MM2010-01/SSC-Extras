package sscextras.structures.farm;

import com.mojang.serialization.Codec;
import net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.gen.chunk.placement.SpreadType;
import net.minecraft.world.gen.chunk.placement.StructurePlacementType;

/** A native searchable grid; village midpoint eligibility belongs to the structure. */
public final class DrakeFarmPlacement extends RandomSpreadStructurePlacement {
    static final int SPACING = 18;
    public static final int VILLAGE_RADIUS_CHUNKS = 96, MIDPOINT_TOLERANCE = 128;
    public static final Codec<DrakeFarmPlacement> CODEC = Codec.unit(DrakeFarmPlacement::new);
    public DrakeFarmPlacement() {
        // Seventeen chunks leave room for both neighboring farms to shift by two chunks.
        super(SPACING, 16, SpreadType.LINEAR, 14501921);
    }
    @Override public StructurePlacementType<?> getType() { return DrakeFarms.PLACEMENT; }
}
