package sscextras.mixin;

import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.gen.feature.GeodeFeature;
import net.minecraft.world.gen.feature.GeodeFeatureConfig;
import net.minecraft.world.gen.feature.util.FeatureContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GeodeFeature.class)
abstract class WarrenGeodeMixin {
    @Unique private static final Identifier WARREN = new Identifier("ssc-extras", "kobold_warren");

    // A geode decorating a neighboring chunk can otherwise put a solid shell straight across a tunnel.
    @Inject(method = "generate", at = @At("HEAD"), cancellable = true)
    private void sscExtras$keepWarrenOpen(FeatureContext<GeodeFeatureConfig> context,
                                          CallbackInfoReturnable<Boolean> result) {
        if (!(context.getWorld() instanceof ChunkRegion region)) return;
        var structure = region.getRegistryManager().get(RegistryKeys.STRUCTURE).get(WARREN);
        if (structure == null) return;
        var origin = context.getOrigin();
        var config = context.getConfig();
        int min = config.minGenOffset;
        int max = config.maxGenOffset;
        var search = BlockBox.create(origin.add(min, min, min), origin.add(max, max, max));
        // FEATURES can write to the center chunk and its immediate neighbors.
        var center = region.getCenterPos();
        for (int z = Math.max(center.z - 1, search.getMinZ() >> 4); z <= Math.min(center.z + 1, search.getMaxZ() >> 4); z++) {
            for (int x = Math.max(center.x - 1, search.getMinX() >> 4); x <= Math.min(center.x + 1, search.getMaxX() >> 4); x++) {
                var refs = region.getChunk(x, z, ChunkStatus.STRUCTURE_REFERENCES).getStructureReferences().get(structure);
                if (refs == null) continue;
                for (long ref : refs) {
                    var pos = new ChunkPos(ref);
                    var owner = region.getChunk(pos.x, pos.z, ChunkStatus.STRUCTURE_STARTS, false);
                    // Edge references may lead beyond this generation region. Never load a chunk from a worker.
                    if (owner != null) {
                        var start = owner.getStructureStart(structure);
                        if (start == null || start.getChildren().stream().noneMatch(p -> p.getBoundingBox().intersects(search))) continue;
                    }
                    result.setReturnValue(false);
                    return;
                }
            }
        }
    }
}
