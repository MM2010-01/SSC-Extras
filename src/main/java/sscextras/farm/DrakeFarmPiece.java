package sscextras.farm;

import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.village.VillagerProfession;
import net.minecraft.village.VillagerType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.structure.SimpleStructurePiece;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplateManager;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import sscextras.golem.DrakeGolem;
import sscextras.guardian.GuardianOffering;

/** One native template tile per chunk avoids scanning the million-block farm for every chunk. */
public final class DrakeFarmPiece extends SimpleStructurePiece {
    private final FarmSite farm;
    private final int layoutVersion;
    private int spawned;
    private final boolean clearAbove;
    public FarmSite farm() { return farm; }
    public DrakeFarmPiece(StructureTemplateManager templates, BlockPos origin, int x, int z) {
        super(DrakeFarms.PIECE, 0, templates, DrakeGolem.id("drake_farm/" + x + "_" + z),
                DrakeGolem.id("drake_farm/" + x + "_" + z).toString(), new StructurePlacementData().setIgnoreEntities(true), origin.add(x * 16, 0, z * 16));
        farm = new FarmSite(origin);
        layoutVersion = DrakeFarmLayout.VERSION;
        clearAbove = true;
    }
    public DrakeFarmPiece(StructureTemplateManager templates, NbtCompound tag) {
        super(DrakeFarms.PIECE, currentTemplate(tag), templates, id -> new StructurePlacementData().setIgnoreEntities(true));
        farm = new FarmSite(BlockPos.fromLong(tag.getLong("FarmOrigin"))); spawned = tag.getInt("FarmSpawned");
        layoutVersion = savedVersion(tag);
        clearAbove = tag.getBoolean("FarmClearAbove");
    }
    private static int savedVersion(NbtCompound tag) { return Math.max(1, tag.getInt("FarmLayoutVersion")); }
    /** Only the eight changed stable tiles retain their saved geometry for existing farms. */
    private static NbtCompound currentTemplate(NbtCompound tag) {
        var copy = tag.copy();
        var name = tag.getString("Template");
        var tile = name.substring(name.lastIndexOf('/') + 1).split("_");
        copy.putString("Template", "ssc-extras:" + DrakeFarmLayout.template(savedVersion(tag), Integer.parseInt(tile[0]), Integer.parseInt(tile[1])));
        return copy;
    }
    @Override protected void writeNbt(StructureContext context, NbtCompound tag) {
        super.writeNbt(context, tag); tag.putLong("FarmOrigin", farm.origin().asLong()); tag.putInt("FarmSpawned", spawned);
        tag.putInt("FarmLayoutVersion", layoutVersion);
        tag.putBoolean("FarmClearAbove", clearAbove);
    }
    @Override protected void handleMetadata(String metadata, BlockPos pos, ServerWorldAccess world, Random random, BlockBox box) { }
    @Override public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator generator,
            Random random, BlockBox chunkBox, ChunkPos chunk, BlockPos pivot) {
        if (clearAbove) {
            var size = template.getSize();
            var cursor = new BlockPos.Mutable();
            for (int x = 0; x < size.getX(); x++) for (int z = 0; z < size.getZ(); z++) {
                cursor.set(pos.getX() + x, pos.getY(), pos.getZ() + z);
                if (!chunkBox.contains(cursor)) continue;
                int top = world.getTopY(Heightmap.Type.WORLD_SURFACE, cursor.getX(), cursor.getZ());
                for (int y = pos.getY() + size.getY(); y < top; y++) {
                    cursor.setY(y);
                    if (!world.isAir(cursor)) world.setBlockState(cursor, Blocks.AIR.getDefaultState(), 2);
                }
            }
        }
        super.generate(world, accessor, generator, random, chunkBox, chunk, pivot);
        var size = template.getSize();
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
            var villager = EntityType.VILLAGER.create(world.toServerWorld());
            if (villager == null) continue;
            villager.refreshPositionAndAngles(at.getX() + .5, at.getY(), at.getZ() + .5, 0, 0);
            villager.initialize(world, world.getLocalDifficulty(at), SpawnReason.STRUCTURE, null, null);
            villager.setVillagerData(villager.getVillagerData().withType(VillagerType.PLAINS).withProfession(VillagerProfession.FARMER));
            villager.setExperience(1); villager.setPersistent(); villager.addCommandTag("ssc_extras_farm_farmer");
            FarmPlots.tagResident(villager, layoutVersion);
            FarmStorage.identify(villager, farm, index);
            // Native brains claim the authored beds after their chunks are available.
            if (world.spawnEntity(villager)) spawned |= 1 << index;
        }
        var home = farm.at(DrakeFarmLayout.workerHome(layoutVersion, 0));
        if ((spawned & 128) == 0 && boundingBox.contains(home) && chunkBox.contains(home)) {
            var worker = DrakeFarms.WORKER.create(world.toServerWorld());
            if (worker != null) {
                worker.setFarm(farm, home, world.getBlockState(home));
                FarmPlots.tagResident(worker, layoutVersion);
                if (world.spawnEntity(worker)) spawned |= 128;
            }
        }
    }
}
