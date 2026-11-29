package sscextras.events.farm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.map.MapIcon;
import net.minecraft.item.map.MapState;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeAccess;
import sscextras.structures.farm.FarmDestination;

/** Sample the native explorer-map biome grid over several ticks, then let vanilla paint it. */
public final class FarmExplorerChart {
    static final Text NAME = Text.translatable("filled_map.ssc-extras.drake_farm");
    private static final ThreadLocal<FarmExplorerChart> PAINTING = new ThreadLocal<>();
    private static final int WIDTH = 128, SCALE = 2, STRIDE = 1 << SCALE;
    private final FarmDestination destination;
    private final int left, top;
    private final List<RegistryEntry<Biome>> samples = new ArrayList<>(WIDTH * WIDTH);
    private final BlockPos.Mutable sample = new BlockPos.Mutable();
    private final BiomeAccess biomes;

    FarmExplorerChart(FarmDestination destination) {
        this.destination = destination;
        var world = destination.world();
        var gate = destination.gate();
        var state = MapState.of(gate.getX(), gate.getZ(), (byte)SCALE, true, true, world.getRegistryKey());
        left = state.centerX - WIDTH / 2 * STRIDE;
        top = state.centerZ - WIDTH / 2 * STRIDE;
        // An in-flight chunk must not make a map sample wait for generation.
        biomes = world.getBiomeAccess().withSource((x, y, z) -> {
            var chunk = world.getChunkManager().getWorldChunk(x >> 2, z >> 2);
            return chunk == null ? world.getGeneratorStoredBiome(x, y, z) : chunk.getBiomeForNoiseGen(x, y, z);
        });
    }

    ItemStack step() {
        long deadline = System.nanoTime() + 1_000_000;
        do {
            int index = samples.size();
            samples.add(biomes.getBiome(sample.set(left + index % WIDTH * STRIDE, 0, top + index / WIDTH * STRIDE)));
        } while (samples.size() < WIDTH * WIDTH && System.nanoTime() < deadline);
        if (samples.size() < WIDTH * WIDTH) return ItemStack.EMPTY;

        var gate = destination.gate();
        var map = FilledMapItem.createMap(destination.world(), gate.getX(), gate.getZ(), (byte)SCALE, true, true);
        PAINTING.set(this);
        try { FilledMapItem.fillExplorationMap(destination.world(), map); }
        finally { PAINTING.remove(); }
        MapState.addDecorationsNbt(map, gate, "+", MapIcon.Type.RED_X);
        return map.setCustomName(NAME);
    }

    public static RegistryEntry<Biome> sampledBiome(ServerWorld world, BlockPos pos) {
        var chart = PAINTING.get();
        if (chart == null || chart.destination.world() != world) return null;
        int x = pos.getX() - chart.left, z = pos.getZ() - chart.top;
        if (pos.getY() != 0 || x < 0 || z < 0 || x >= WIDTH * STRIDE || z >= WIDTH * STRIDE
                || x % STRIDE != 0 || z % STRIDE != 0) return null;
        return chart.samples.get(z / STRIDE * WIDTH + x / STRIDE);
    }
}
