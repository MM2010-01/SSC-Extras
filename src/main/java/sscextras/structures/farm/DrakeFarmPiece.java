package sscextras.structures.farm;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Dismounting;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.village.VillagerProfession;
import net.minecraft.village.VillagerType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.SimpleStructurePiece;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.structure.processor.BlockIgnoreStructureProcessor;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.ChunkRegion;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.WrapperProtoChunk;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import sscextras.entities.golem.DrakeGolem;
import sscextras.blocks.pedestal.GuardianOffering;
import sscextras.events.farm.FarmPlots;
import sscextras.events.farm.FarmStorage;

/** Structure starts describe the farm without loading its block palettes. */
public final class DrakeFarmPiece extends StructurePiece {
    private final FarmSite farm;
    private final Identifier templateId;
    private final int layoutVersion;
    private int spawned;
    private final boolean clearAbove;
    public FarmSite farm() { return farm; }
    public DrakeFarmPiece(BlockPos origin, int x, int z) {
        super(DrakeFarms.PIECE, 0, BlockBox.create(origin.add(x * 16, 0, z * 16),
                origin.add(Math.min((x + 1) * 16, DrakeFarmLayout.WIDTH) - 1, DrakeFarmLayout.HEIGHT - 1,
                        Math.min((z + 1) * 16, DrakeFarmLayout.DEPTH) - 1)));
        setOrientation(Direction.NORTH);
        farm = new FarmSite(origin);
        layoutVersion = DrakeFarmLayout.VERSION;
        templateId = DrakeGolem.id(DrakeFarmLayout.template(layoutVersion, x, z));
        clearAbove = true;
    }
    public DrakeFarmPiece(NbtCompound tag) {
        super(DrakeFarms.PIECE, tag);
        farm = new FarmSite(BlockPos.fromLong(tag.getLong("FarmOrigin"))); spawned = tag.getInt("FarmSpawned");
        layoutVersion = Math.max(1, tag.getInt("FarmLayoutVersion"));
        var name = tag.getString("Template");
        var tile = name.substring(name.lastIndexOf('/') + 1).split("_");
        templateId = DrakeGolem.id(DrakeFarmLayout.template(layoutVersion, Integer.parseInt(tile[0]), Integer.parseInt(tile[1])));
        clearAbove = tag.getBoolean("FarmClearAbove");
    }
    private BlockPos tileOrigin() {
        return new BlockPos(boundingBox.getMinX(), boundingBox.getMinY(), boundingBox.getMinZ());
    }
    @Override protected void writeNbt(StructureContext context, NbtCompound tag) {
        tag.putString("Template", templateId.toString());
        tag.putInt("TPX", boundingBox.getMinX()); tag.putInt("TPY", boundingBox.getMinY()); tag.putInt("TPZ", boundingBox.getMinZ());
        tag.putLong("FarmOrigin", farm.origin().asLong()); tag.putInt("FarmSpawned", spawned);
        tag.putInt("FarmLayoutVersion", layoutVersion);
        tag.putBoolean("FarmClearAbove", clearAbove);
    }

    /** Resolve the template through vanilla only while its tile is being placed. */
    private static final class TileTemplate extends SimpleStructurePiece {
        TileTemplate(StructureTemplateManager templates, Identifier id, StructurePlacementData data, BlockPos pos) {
            super(DrakeFarms.PIECE, 0, templates, id, id.toString(), data, pos);
        }
        @Override protected void handleMetadata(String metadata, BlockPos pos, ServerWorldAccess world, Random random, BlockBox box) { }
    }
    /** First placement, after neighboring decoration and before native proto-to-full conversion. */
    public static void placeGeneratedChunk(ServerWorld world, ProtoChunk chunk) {
        ChunkRegion region = null;
        var chunkPos = chunk.getPos();
        int queuedEntities = chunk.getEntities().size();
        var box = new BlockBox(chunkPos.getStartX(), world.getBottomY(), chunkPos.getStartZ(),
                chunkPos.getEndX(), world.getTopY() - 1, chunkPos.getEndZ());
        for (var entry : chunk.getStructureReferences().entrySet()) {
            if (!(entry.getKey() instanceof DrakeFarmStructure)) continue;
            for (long reference : entry.getValue()) {
                var startPos = new ChunkPos(reference);
                // The current FULL future is still pending; read this proto directly.
                var holder = startPos.equals(chunkPos) ? chunk
                        : world.getChunk(startPos.x, startPos.z, ChunkStatus.STRUCTURE_STARTS);
                var start = holder.getStructureStart(entry.getKey());
                if (start == null) continue;
                for (var piece : start.getChildren()) {
                    if (!(piece instanceof DrakeFarmPiece tile) || !tile.clearAbove
                            || !tile.boundingBox.intersects(box)) continue;
                    if (region == null) {
                        var neighbors = new java.util.ArrayList<Chunk>(9);
                        for (int z = chunkPos.z - 1; z <= chunkPos.z + 1; z++)
                            for (int x = chunkPos.x - 1; x <= chunkPos.x + 1; x++)
                                neighbors.add(x == chunkPos.x && z == chunkPos.z ? chunk
                                        : world.getChunk(x, z, ChunkStatus.FEATURES));
                        region = new ChunkRegion(world, neighbors, ChunkStatus.FEATURES, 1);
                    }
                    int previousSpawns = tile.spawned;
                    tile.placeFarm(region, world.getStructureAccessor().forRegion(region),
                            world.getChunkManager().getChunkGenerator(), Random.create(world.getSeed() ^ chunkPos.toLong()),
                            box, chunkPos, tile.tileOrigin());
                    tile.settleAnimals(region, chunk, queuedEntities);
                    if (tile.spawned != previousSpawns) {
                        // The resident mask belongs to the native start, which may already have been saved.
                        if (holder instanceof WrapperProtoChunk wrapped) wrapped.getWrappedChunk().setNeedsSaving(true);
                        else holder.setNeedsSaving(true);
                    }
                }
            }
        }
        // LIGHT already ran against the old hillside. Seed vanilla propagation from the finished chunk.
        if (region != null) world.getChunkManager().getLightingProvider().propagateLight(chunkPos);
    }

    /** A saved farm may already have stale light data. Queue vanilla checks only for its dim sources. */
    static void checkSavedLights(ServerWorld world, WorldChunk chunk) {
        if (chunk.getStructureReferences().keySet().stream().noneMatch(DrakeFarmStructure.class::isInstance)) return;
        var lighting = world.getChunkManager().getLightingProvider();
        var blockLight = lighting.get(LightType.BLOCK);
        chunk.forEachBlockMatchingPredicate(state -> state.isOf(Blocks.LANTERN) || state.isOf(Blocks.GLOWSTONE),
                (pos, state) -> {
                    if (blockLight.getLightLevel(pos) < state.getLuminance()) lighting.checkBlock(pos);
                });
    }

    /** SPAWN queued biome animals against the hillside before this tile cut it down. */
    private void settleAnimals(ChunkRegion region, ProtoChunk chunk, int queuedEntities) {
        for (int i = 0; i < queuedEntities; i++) {
            var tag = chunk.getEntities().get(i);
            var type = EntityType.fromNbt(tag).orElse(null);
            if (type == null || type.getSpawnGroup() != SpawnGroup.CREATURE
                    || SpawnRestriction.getLocation(type) != SpawnRestriction.Location.ON_GROUND) continue;
            var position = tag.getList("Pos", NbtElement.DOUBLE_TYPE);
            if (position.size() != 3) continue;
            double x = position.getDouble(0), y = position.getDouble(1), z = position.getDouble(2);
            var floor = BlockPos.ofFloored(x, farm.origin().getY() + 3, z);
            if (y < boundingBox.getMinY() || !boundingBox.contains(floor)) continue;
            var box = type.createSimpleBoundingBox(x, y, z);
            if (!region.getBlockCollisions(null, box).iterator().hasNext()
                    && region.getBlockCollisions(null, box.offset(0, -.01, 0)).iterator().hasNext()) continue;

            // Search from the walking surface so a removed hillside does not leave a herd on the barn roof.
            for (var candidate : BlockPos.iterateOutwards(floor, 15, boundingBox.getBlockCountY(), 15)) {
                if (!boundingBox.contains(candidate) || !region.getFluidState(candidate).isEmpty()) continue;
                var landing = Dismounting.findRespawnPos(type, region, candidate, true);
                if (landing == null || region.containsFluid(type.getDimensions().getBoxAt(landing))) continue;
                position.set(0, NbtDouble.of(landing.x));
                position.set(1, NbtDouble.of(landing.y));
                position.set(2, NbtDouble.of(landing.z));
                break;
            }
        }
    }
    @Override public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator,
            Random random, BlockBox chunkBox, ChunkPos chunk, BlockPos pivot) {
        // Natural generation waits for adjacent FEATURES. Commands use the same clear-then-place operation immediately.
        if (clearAbove && world instanceof ChunkRegion) return;
        placeFarm(world, accessor, generator, random, chunkBox, chunk, pivot);
    }
    private void placeFarm(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator,
            Random random, BlockBox chunkBox, ChunkPos chunk, BlockPos pivot) {
        var pos = tileOrigin();
        var data = new StructurePlacementData().setIgnoreEntities(true);
        if (clearAbove) {
            // The clear owns all air. Keep authored shapes across tile seams and skip redundant air writes.
            data.setUpdateNeighbors(true).addProcessor(BlockIgnoreStructureProcessor.IGNORE_AIR);
        }
        var tile = new TileTemplate(world.toServerWorld().getStructureTemplateManager(), templateId, data, pos);
        var size = tile.getTemplate().getSize();
        var cursor = new BlockPos.Mutable();
        for (int x = 0; x < size.getX(); x++) for (int z = 0; z < size.getZ(); z++) {
            cursor.set(pos.getX() + x, pos.getY(), pos.getZ() + z);
            if (!chunkBox.contains(cursor)) continue;
            int top = world.getTopY(Heightmap.Type.WORLD_SURFACE, cursor.getX(), cursor.getZ());
            // Older pieces carved the explicit air inside their template, but kept any terrain above it.
            if (!clearAbove) top = Math.min(top, pos.getY() + size.getY());
            for (int y = pos.getY(); y < top; y++) {
                cursor.setY(y);
                if (!world.isAir(cursor)) world.setBlockState(cursor, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
        tile.generate(world, accessor, generator, random, chunkBox, chunk, pivot);
        for (int x = 0; x < size.getX(); x++) for (int z = 0; z < size.getZ(); z++) {
            var below = pos.add(x, -1, z).mutableCopy();
            if (!chunkBox.contains(below.up())) continue;
            while (below.getY() > world.getBottomY() && (world.isAir(below) || !world.getFluidState(below).isEmpty())) {
                world.setBlockState(below, Blocks.DIRT.getDefaultState(), 2); below.move(net.minecraft.util.math.Direction.DOWN);
            }
        }
        for (var local : DrakeFarmLayout.GUARDIAN_HOMES) {
            var home = farm.at(local);
            if (boundingBox.contains(home) && chunkBox.contains(home) && world.getBlockEntity(home) instanceof GuardianOffering offering)
                offering.prepareFarmResident(farm, layoutVersion);
        }
        var farmers = DrakeFarmLayout.FARMERS;
        for (int index = 0; index < farmers.length; index++) {
            var at = farm.at(farmers[index]);
            if ((spawned & 1 << index) != 0 || !boundingBox.contains(at) || !chunkBox.contains(at)) continue;
            if (spawnFarmer(world, farm, index, layoutVersion, net.minecraft.util.math.Vec3d.ofBottomCenter(at), SpawnReason.STRUCTURE))
                spawned |= 1 << index;
        }
        var home = farm.at(DrakeFarmLayout.workerHome(layoutVersion, 0));
        if ((spawned & 128) == 0 && boundingBox.contains(home) && chunkBox.contains(home)) {
            if (layoutVersion < DrakeFarmLayout.CORELESS_STALL) {
                var worker = DrakeFarms.WORKER.create(world.toServerWorld());
                if (worker != null) {
                    worker.setFarm(farm, home, world.getBlockState(home));
                    FarmPlots.tagResident(worker, layoutVersion);
                    if (world.spawnEntity(worker)) spawned |= 128;
                }
                return;
            }
            var model = sscextras.entities.guardian.GuardianCores.SHELL.create(world.toServerWorld());
            var slab = world.getBlockState(home);
            if (model != null && sscextras.blocks.pedestal.DrakePedestal.isPedestal(slab)) {
                model.prepareDrakeModel(home, slab);
                FarmPlots.tagResident(model, layoutVersion);
                if (world.spawnEntity(model)) spawned |= 128;
            }
        }
    }
    public static boolean spawnFarmer(ServerWorldAccess world, FarmSite farm, int slot, int version,
                                      net.minecraft.util.math.Vec3d at, SpawnReason reason) {
        var villager = EntityType.VILLAGER.create(world.toServerWorld());
        if (villager == null) return false;
        if (reason != SpawnReason.STRUCTURE) {
            at = sscextras.events.VillagerWork.safeStation(villager, at, box -> farm.area().contains(box.getCenter())
                    && world.toServerWorld().getOtherEntities(null, box, e -> e.isAlive() && !e.isSpectator()).isEmpty());
            if (at == null) return false;
        }
        villager.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
        villager.initialize(world, world.getLocalDifficulty(villager.getBlockPos()), reason, null, null);
        villager.setVillagerData(villager.getVillagerData().withType(VillagerType.PLAINS).withProfession(VillagerProfession.FARMER));
        villager.setExperience(1); villager.setPersistent(); villager.addCommandTag("ssc_extras_farm_farmer");
        FarmPlots.tagResident(villager, version);
        FarmStorage.identify(villager, farm, slot);
        return world.spawnEntity(villager);
    }
}
