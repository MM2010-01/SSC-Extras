package sscextras.structures.farm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ChunkLevels;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.StructurePresence;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.gen.structure.Structure;
import org.jetbrains.annotations.Nullable;
import sscextras.entities.golem.DrakeGolem;
import sscextras.structures.CompanionPlacement;
import sscextras.mixin.FarmChunkFutureAccessor;

/** A farm entrance resolved on demand for a farmer's explorer map or a travel ticket. */
public record FarmDestination(ServerWorld world, BlockPos gate) {
    private static final RegistryKey<Structure> FARM = RegistryKey.of(RegistryKeys.STRUCTURE, DrakeGolem.id("drake_farm"));
    private static final int EXPLORER_SEARCH_RADIUS = 100;
    private static final int REFERENCE_CHUNKS = 8;

    @Nullable
    public static FarmDestination nearest(ServerWorld world, BlockPos from) {
        var gate = nearestGate(world, from);
        if (gate != null) return new FarmDestination(world, gate);
        var overworld = world.getServer().getOverworld();
        if (world == overworld) return null;
        gate = nearestGate(overworld, project(world, from, overworld));
        return gate == null ? null : new FarmDestination(overworld, gate);
    }

    private static BlockPos project(ServerWorld world, BlockPos from, ServerWorld overworld) {
        double scale = DimensionType.getCoordinateScaleFactor(world.getDimension(), overworld.getDimension());
        return overworld.getWorldBorder().clamp(from.getX() * scale, from.getY(), from.getZ() * scale);
    }

    private static BlockPos registeredGate(ServerWorld world, BlockPos from) {
        return FarmSite.registered(world).map(FarmSite::frontGate)
                .min(Comparator.comparingDouble(gate -> distanceSquared(from, gate))).orElse(null);
    }

    private static double distanceSquared(BlockPos from, BlockPos gate) {
        return gate.getSquaredDistance(from.getX(), gate.getY(), from.getZ());
    }

    private static int startRadius(BlockPos from, BlockPos gate) {
        // Every tile, including the entrance, lies within eight chunks of its native start.
        return (int)Math.ceil(Math.sqrt(distanceSquared(from, gate)) / 16) + REFERENCE_CHUNKS;
    }

    private static double minimumGateDistanceSquared(BlockPos from, ChunkPos start) {
        int margin = REFERENCE_CHUNKS * 16;
        int x = MathHelper.clamp(from.getX(), start.getStartX() - margin, start.getEndX() + margin);
        int z = MathHelper.clamp(from.getZ(), start.getStartZ() - margin, start.getEndZ() + margin);
        return from.getSquaredDistance(x, from.getY(), z);
    }

    private static BlockPos nearestGate(ServerWorld world, BlockPos from) {
        var byDistance = Comparator.comparingDouble((BlockPos gate) -> distanceSquared(from, gate));
        var best = registeredGate(world, from);
        var accessor = world.getStructureAccessor();
        var entry = world.getRegistryManager().get(RegistryKeys.STRUCTURE).getEntry(FARM).orElse(null);
        if (entry == null || !accessor.shouldGenerateStructures()) return best;

        var chunks = world.getChunkManager();
        if (best == null || startRadius(from, best) > DrakeFarmPlacement.SPACING) {
            var found = chunks.getChunkGenerator().locateStructure(world, RegistryEntryList.of(entry), from,
                    EXPLORER_SEARCH_RADIUS, false);
            if (found == null) return best;
            var gate = gateAtStart(world, entry.value(), new ChunkPos(found.getFirst()));
            if (gate == null) return best;
            if (best == null || byDistance.compare(gate, best) < 0) best = gate;
        }

        // Vanilla returns the first start on a square ring. A different start can have a closer gate.
        var candidates = new ArrayList<>(CompanionPlacement.sourceChunks(chunks.getStructurePlacementCalculator(),
                entry::equals, new ChunkPos(from), startRadius(from, best)));
        candidates.sort(Comparator.comparingDouble(chunk -> minimumGateDistanceSquared(from, chunk)));
        for (var candidate : candidates) {
            if (minimumGateDistanceSquared(from, candidate) >= distanceSquared(from, best)) break;
            if (accessor.getStructurePresence(candidate, entry.value(), false) == StructurePresence.START_NOT_PRESENT) continue;
            var gate = gateAtStart(world, entry.value(), candidate);
            if (gate != null && byDistance.compare(gate, best) < 0) best = gate;
        }
        return best;
    }

    private static BlockPos gateAtStart(ServerWorld world, Structure structure, ChunkPos chunk) {
        return gateIn(world.getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS), structure);
    }

    private static BlockPos gateIn(net.minecraft.world.chunk.Chunk chunk, Structure structure) {
        var farm = FarmSite.fromStart(chunk.getStructureStart(structure));
        return farm == null ? null : farm.frontGate();
    }

    /** Server-thread cursor for an explorer map. Each step requests at most one native start and never waits. */
    public static final class MapSearch {
        private static final ChunkTicketType<UUID> TICKET = ChunkTicketType.create("ssc_extras_farm_map", UUID::compareTo);
        private static final int TICKET_RADIUS = ChunkLevels.getLevelFromType(net.minecraft.server.world.ChunkLevelType.FULL)
                - ChunkLevels.getLevelFromStatus(ChunkStatus.STRUCTURE_STARTS);
        private final UUID request = UUID.randomUUID();
        private ServerWorld world;
        private BlockPos from, best;
        private RegistryEntry<Structure> entry;
        private int radius, limit;
        private boolean initialized;
        private Iterator<ChunkPos> candidates = List.<ChunkPos>of().iterator();
        private CompletableFuture<BlockPos> pending;

        public MapSearch(ServerWorld world, BlockPos from) {
            this.world = world;
            this.from = from.toImmutable();
        }

        private void begin(ServerWorld target, BlockPos origin) {
            initialized = true;
            world = target;
            from = origin.toImmutable();
            best = registeredGate(world, from);
            entry = world.getRegistryManager().get(RegistryKeys.STRUCTURE).getEntry(FARM).orElse(null);
            radius = -1;
            limit = -1;
            if (entry != null && world.getStructureAccessor().shouldGenerateStructures()) {
                for (var placement : world.getChunkManager().getStructurePlacementCalculator().getPlacements(entry))
                    if (placement instanceof net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement spread)
                        limit = Math.max(limit, (EXPLORER_SEARCH_RADIUS + 1) * spread.getSpacing() - 1);
            }
        }

        public boolean step() {
            if (!initialized) begin(world, from);
            if (pending != null) {
                if (!pending.isDone()) return false;
                var gate = pending.getNow(null);
                pending = null;
                if (gate != null && (best == null || distanceSquared(from, gate) < distanceSquared(from, best))) best = gate;
            }
            if (!candidates.hasNext()) {
                if (radius >= limit || best != null && startRadius(from, best) <= radius) {
                    var overworld = world.getServer().getOverworld();
                    if (best != null || world == overworld) return true;
                    begin(overworld, project(world, from, overworld));
                    return false;
                }
                int next = Math.min(limit, radius + DrakeFarmPlacement.SPACING);
                var band = new ArrayList<>(CompanionPlacement.sourceChunks(world.getChunkManager().getStructurePlacementCalculator(),
                        entry::equals, new ChunkPos(from), radius, next));
                band.sort(Comparator.comparingDouble(chunk -> minimumGateDistanceSquared(from, chunk)));
                candidates = band.iterator();
                radius = next;
            }
            if (candidates.hasNext()) {
                var chunk = candidates.next();
                if (best == null || minimumGateDistanceSquared(from, chunk) < distanceSquared(from, best))
                    pending = requestGate(chunk);
                else candidates = List.<ChunkPos>of().iterator(); // Sorted remainder cannot improve this gate.
            }
            return false;
        }

        private CompletableFuture<BlockPos> requestGate(ChunkPos pos) {
            var chunks = world.getChunkManager();
            var structure = entry.value();
            chunks.addTicket(TICKET, pos, TICKET_RADIUS, request);
            try {
                return ((FarmChunkFutureAccessor)chunks).sscExtras$requestChunk(pos.x, pos.z, ChunkStatus.STRUCTURE_STARTS, true)
                        .thenApplyAsync(result -> result.left().map(chunk -> gateIn(chunk, structure)).orElse(null), world.getServer())
                        .whenCompleteAsync((gate, error) -> chunks.removeTicket(TICKET, pos, TICKET_RADIUS, request), world.getServer());
            } catch (RuntimeException error) {
                chunks.removeTicket(TICKET, pos, TICKET_RADIUS, request);
                throw error;
            }
        }

        @Nullable public FarmDestination result() { return best == null ? null : new FarmDestination(world, best); }
    }
}
