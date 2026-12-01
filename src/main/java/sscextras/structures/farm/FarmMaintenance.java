package sscextras.structures.farm;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.block.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.structures.drakes.DrakeStableMaintenance;
import sscextras.events.*;
import sscextras.entities.golem.DrakeGolem;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.entities.guardian.GuardianShellEntity;
import sscextras.events.farm.FarmPlots;
import sscextras.events.farm.FarmStorage;
import sscextras.mixin.FarmTemplateAccessor;

/** Authored-block policy and bounded scans; native actor ticks own work and shared reservations. */
public final class FarmMaintenance {
    private record Tile(List<Map.Entry<BlockPos, BlockState>> cells, Map<BlockPos, BlockState> blocks) { }
    private static final Map<StructureTemplate, Tile> TEMPLATES = new WeakHashMap<>();
    private static final int COLUMNS = (DrakeFarmLayout.WIDTH + 15) / 16;
    private static final int ROWS = (DrakeFarmLayout.DEPTH + 15) / 16;
    private FarmMaintenance() { }
    /** Upgrade only the original imported doorway trim when its carpet/door still match. */
    public static void correctEntrance(ServerWorld world, FarmSite farm) {
        var door = farm.at(DrakeFarmLayout.FARMHOUSE_DOOR); var trim = door.up(2);
        if (!world.isChunkLoaded(trim) || !FarmPlots.modern(world, farm)) return;
        var old = Blocks.SPRUCE_TRAPDOOR.getDefaultState().with(TrapdoorBlock.FACING, Direction.NORTH)
                .with(TrapdoorBlock.HALF, net.minecraft.block.enums.BlockHalf.BOTTOM).with(TrapdoorBlock.OPEN, true);
        if (!world.getBlockState(trim).equals(old) || !world.getBlockState(door).isOf(Blocks.SPRUCE_DOOR)
                || world.getBlockState(door).get(DoorBlock.FACING) != Direction.NORTH
                || !world.getBlockState(door.south()).isOf(Blocks.RED_CARPET)
                || !world.getBlockState(door.south().down()).isOf(Blocks.STONE)) return;
        // A villager on the carpet is 1/80 block taller than the old two-block opening.
        world.setBlockState(trim, old.with(TrapdoorBlock.HALF, net.minecraft.block.enums.BlockHalf.TOP)
                .with(TrapdoorBlock.OPEN, false), Block.NOTIFY_ALL);
    }
    private static Tile tile(ServerWorld world, FarmSite farm, int x, int z) {
        var template = world.getStructureTemplateManager().getTemplate(DrakeGolem.id(DrakeFarmLayout.template(FarmPlots.layoutVersion(world, farm), x, z))).orElse(null);
        if (template == null) return new Tile(List.of(), Map.of());
        return TEMPLATES.computeIfAbsent(template, source -> {
            var palettes = ((FarmTemplateAccessor)source).sscExtras$palettes();
            if (palettes.isEmpty()) return new Tile(List.of(), Map.of());
            var blocks = new LinkedHashMap<BlockPos, BlockState>();
            for (var entry : palettes.get(0).getAll()) {
                var state = entry.state();
                var pos = entry.pos();
                // Natural soil, growing crops and liquids are not construction work. Keep authored floors and furnishings.
                if (pos.getY() < 2 || state.isAir() || state.getBlock() instanceof PlantBlock || state.getBlock() instanceof FluidBlock
                        || state.isIn(net.minecraft.registry.tag.BlockTags.DIRT) || state.isOf(Blocks.DIRT_PATH) || state.isOf(Blocks.FARMLAND)) continue;
                blocks.put(pos, state);
            }
            return new Tile(List.copyOf(blocks.entrySet()), blocks);
        });
    }
    public static BlockState expected(ServerWorld world, FarmSite farm, BlockPos pos) {
        if (!farm.contains(pos)) return null;
        var local = pos.subtract(farm.origin());
        var state = tile(world, farm, local.getX() / 16, local.getZ() / 16).blocks.get(new BlockPos(local.getX() % 16, local.getY(), local.getZ() % 16));
        return repairMaterial(world, farm, pos, state);
    }
    private static BlockState repairMaterial(ServerWorld world, FarmSite farm, BlockPos pos, BlockState state) {
        // Once a plot opens its crop cells belong to the farmer, including former lamp positions.
        if (state != null && state.isOf(Blocks.LANTERN) && FarmFields.at(world, farm, pos) != null) return null;
        return state;
    }
    private static boolean missing(BlockState actual, BlockState expected) {
        return expected != null && (actual.isAir() || actual.isReplaceable()) && !DrakeStableMaintenance.matches(actual, expected);
    }
    private static BlockState missingMaterial(ServerWorld world, FarmSite farm, BlockPos pos) {
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var expected = expected(world, farm, pos);
        return missing(chunk.getBlockState(pos), expected) ? expected : null;
    }
    public static boolean damaged(ServerWorld world, FarmSite farm, BlockPos pos) {
        return missingMaterial(world, farm, pos) != null;
    }
    public static boolean repair(ServerWorld world, FarmSite farm, BlockPos pos, MobEntity worker) {
        var expected = missingMaterial(world, farm, pos);
        if (expected == null) return false;
        var footprint = new LinkedHashMap<BlockPos, BlockState>();
        footprint.put(pos, expected);
        var other = otherHalf(pos, expected);
        if (other != null) footprint.put(other, expected(world, farm, other));
        for (var entry : footprint.entrySet()) {
            if (entry.getValue() == null || !world.isChunkLoaded(entry.getKey())) return false;
            var actual = world.getBlockState(entry.getKey());
            if (!DrakeStableMaintenance.matches(actual, entry.getValue()) && !actual.isAir() && !actual.isReplaceable()) return false;
        }
        if (!DrakeStableMaintenance.repair(world, footprint, worker)) return false;
        FarmStalls.restoreSign(world, pos); return true;
    }
    private static BlockPos otherHalf(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof DoorBlock)
            return state.get(DoorBlock.HALF) == net.minecraft.block.enums.DoubleBlockHalf.LOWER ? pos.up() : pos.down();
        if (state.getBlock() instanceof BedBlock) {
            var facing = state.get(BedBlock.FACING);
            return pos.offset(state.get(BedBlock.PART) == net.minecraft.block.enums.BedPart.FOOT ? facing : facing.getOpposite());
        }
        return null;
    }
    private static boolean available(MobEntity actor) {
        if (!actor.isAlive() || actor.isRemoved() || actor.isAiDisabled() || actor.hasVehicle() || actor.getTarget() != null) return false;
        if (actor instanceof GuardianShellEntity guardian) return guardian.canRespond() && !guardian.placedStatue();
        return actor instanceof VillagerEntity villager && !villager.isBaby() && !villager.isSleeping()
                && villager.getCustomer() == null && villager.getWorld().isDay()
                && VillagerWork.canCarryProp(villager);
    }
    public static final class Work {
        private int tileIndex = -1, cursor, batchEnd;
        private long nextScan;
        private Repair event;
        public boolean owns(NpcEvent job) { return job != null && event == job; }
        public void stop() { if (event != null) event.finish(); event = null; }
        /** Schedule a known damaged block using the same admission as the background scan. */
        public boolean request(MobEntity actor, FarmSite farm, BlockPos pos) {
            if (event != null || !available(actor) || !(actor.getWorld() instanceof ServerWorld world)) return false;
            var material = missingMaterial(world, farm, pos);
            return material != null && startRepair(actor, farm, pos, material);
        }
        private boolean startRepair(MobEntity actor, FarmSite farm, BlockPos pos, BlockState material) {
            var candidate = new Repair(actor, farm, pos, material);
            if (!candidate.start()) return false;
            event = candidate; return true;
        }
        public boolean tick(MobEntity actor, FarmSite farm) {
            if (!(actor.getWorld() instanceof ServerWorld world)) { stop(); return false; }
            if (farm == null) {
                stop();
                if (actor instanceof VillagerEntity villager && villager.getCommandTags().contains("ssc_extras_farm_farmer")
                        && world.getTime() >= nextScan) {
                    nextScan = world.getTime() + 200;
                    var start = world.getStructureAccessor().getStructureContaining(actor.getBlockPos(), net.minecraft.registry.tag.StructureTags.VILLAGE);
                    for (var piece : start.getChildren()) if (piece instanceof DrakeFarmPiece farmPiece) {
                        FarmStorage.identify(villager, farmPiece.farm()); return false;
                    }
                    world.getEntitiesByClass(GuardianShellEntity.class, actor.getBoundingBox().expand(GuardianShellEntity.FARM_SIGHT_RANGE),
                            g -> g.farm() != null && g.farm().contains(actor.getBlockPos()))
                            .stream().findFirst().ifPresent(g -> FarmStorage.identify(villager, g.farm()));
                }
                return false;
            }
            if (event != null) {
                event.tick();
                if (event.status() != NpcEvent.Status.FINISHED) return true;
                event = null; nextScan = world.getTime() + 40;
            }
            if (world.getTime() < nextScan || !available(actor)
                    || DrakeOutpostOwnership.get(world.getServer()).assignments().owner(actor.getUuid()) != null) return false;
            nextScan = world.getTime() + 20;
            if (tileIndex < 0) tileIndex = actor.getRandom().nextInt(COLUMNS * ROWS);
            int x = tileIndex % COLUMNS, z = tileIndex / COLUMNS;
            var origin = farm.at(new BlockPos(x * 16, 0, z * 16));
            var chunks = world.getChunkManager();
            if (chunks.getWorldChunk(origin.getX() >> 4, origin.getZ() >> 4) == null) { advance(); return false; }
            var tile = tile(world, farm, x, z);
            var bounds = farm.bounds();
            if (cursor >= batchEnd) batchEnd = cursor + 256;
            while (cursor < batchEnd && cursor < tile.cells.size()) {
                var cell = tile.cells.get(cursor++);
                var pos = origin.add(cell.getKey());
                var chunk = chunks.getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null || !bounds.contains(pos) || !missing(chunk.getBlockState(pos), cell.getValue())
                        || repairMaterial(world, farm, pos, cell.getValue()) == null) continue;
                if (startRepair(actor, farm, pos, cell.getValue())) return true;
                // Trying another working position can launch several paths. Resume this batch on the next tick.
                if (cursor < batchEnd && cursor < tile.cells.size()) nextScan = world.getTime() + 1;
                break;
            }
            if (cursor >= tile.cells.size()) advance();
            return false;
        }
        private void advance() { tileIndex = (tileIndex + 1) % (COLUMNS * ROWS); cursor = batchEnd = 0; }
    }
    private static final class Repair extends AssignedNpcEvent {
        private final MobEntity actor;
        private final FarmSite farm;
        private final BlockPos target;
        private final BlockState material;
        private final Box footprint;
        private Vec3d stand;
        private int ticks, progress;
        Repair(MobEntity actor, FarmSite farm, BlockPos target, BlockState material) {
            this.actor = actor; this.farm = farm; this.target = target;
            this.material = material;
            var other = otherHalf(target, material);
            footprint = other == null ? new Box(target) : new Box(target).union(new Box(other));
        }
        private boolean canWorkFrom(Vec3d feet) {
            if (footprint.intersects(actor.getDimensions(actor.getPose()).getBoxAt(feet))) return false;
            var center = Vec3d.ofCenter(target);
            if (feet.add(0, Math.min(1.5, actor.getHeight() * .7), 0).squaredDistanceTo(center) > 16) return false;
            var eye = feet.add(0, actor.getStandingEyeHeight(), 0);
            var hit = actor.getWorld().raycast(new RaycastContext(eye, center,
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, actor));
            return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(target);
        }
        boolean start() {
            // Wait for missing supports before assigning torches and other attached furnishings.
            // Doors/beds are restored as a dependent pair by repair().
            if (!(material.getBlock() instanceof DoorBlock) && !(material.getBlock() instanceof BedBlock)
                    && !material.canPlaceAt(actor.getWorld(), target)) return false;
            var world = (ServerWorld)actor.getWorld();
            var owners = DrakeOutpostOwnership.get(world.getServer()).assignments();
            var block = GuardianPedestal.reservation(world, target);
            if (owners.owner(block) != null || owners.owner(actor.getUuid()) != null) return false;
            stand = findStation();
            if (stand == null || !reserve(owners, List.of(actor.getUuid(), block))) return false;
            if (actor instanceof VillagerEntity villager) {
                VillagerWork.markWorker(villager);
                VillagerWork.prop(villager, material.getBlock().asItem());
            }
            resume(); return true;
        }
        private Vec3d findStation() {
            if (actor.getWorld().isSpaceEmpty(actor, actor.getBoundingBox()) && canWorkFrom(actor.getPos())) return actor.getPos();
            var candidates = new ArrayList<Vec3d>();
            var area = farm.area();
            for (var direction : Direction.Type.HORIZONTAL) {
                var candidate = VillagerWork.safeStation(actor, Vec3d.ofBottomCenter(target.offset(direction, 2)),
                        box -> box.intersects(area) && !box.intersects(footprint));
                if (candidate != null && !candidates.contains(candidate)) candidates.add(candidate);
            }
            if (actor instanceof GuardianShellEntity) {
                var air = Vec3d.ofCenter(target).add(0, 1.5, 0);
                if (actor.getWorld().isSpaceEmpty(actor, actor.getDimensions(actor.getPose()).getBoxAt(air))) candidates.add(air);
            }
            candidates.sort(Comparator.comparingDouble(actor::squaredDistanceTo));
            for (var candidate : candidates) {
                if (!canWorkFrom(candidate)) continue;
                if (actor instanceof GuardianShellEntity guardian && !guardian.canReachRepair(candidate)) continue;
                if (actor instanceof VillagerEntity && actor.squaredDistanceTo(candidate) >= 1.44) {
                    var path = actor.getNavigation().findPathTo(BlockPos.ofFloored(candidate), 0);
                    if (path == null || !path.reachesTarget()) continue;
                }
                return candidate;
            }
            return null;
        }
        void tick() {
            var world = (ServerWorld)actor.getWorld();
            if (!available(actor) || !owns(actor.getUuid()) || ++ticks > 1200 || !damaged(world, farm, target)) { finish(); return; }
            actor.getLookControl().lookAt(Vec3d.ofCenter(target));
            boolean there = actor instanceof VillagerEntity villager
                    ? VillagerWork.walk(villager, stand, .8, VillagerWork.Recovery.NONE,
                            box -> canWorkFrom(new Vec3d(box.getCenter().x, box.minY, box.getCenter().z)))
                    : ((GuardianShellEntity)actor).repairApproach(stand, canWorkFrom(actor.getPos()));
            if (!there) { progress = 0; return; }
            if (++progress % 10 != 0) return;
            actor.swingHand(Hand.MAIN_HAND);
            var sound = material.getSoundGroup();
            if (progress == 30) {
                if (repair(world, farm, target, actor))
                    world.playSound(null, target, sound.getPlaceSound(), SoundCategory.BLOCKS, sound.getVolume(), sound.getPitch());
                finish();
            } else {
                var at = Vec3d.ofCenter(target);
                world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, material), at.x, at.y, at.z, 4, .2, .2, .2, .02);
                world.playSound(null, target, sound.getHitSound(), SoundCategory.BLOCKS, .45f, sound.getPitch());
            }
        }
        @Override protected void releaseParticipants() {
            if (!owns(actor.getUuid())) return;
            if (actor instanceof VillagerEntity villager) VillagerWork.releaseWorker(villager);
            else if (actor instanceof GuardianShellEntity guardian) guardian.stopRepair();
        }
    }
    public static void register() {
        ServerEntityEvents.ENTITY_UNLOAD.register((actor, world) -> {
            var event = DrakeOutpostOwnership.get(world.getServer()).assignments().owner(actor.getUuid());
            if (event instanceof Repair repair) repair.finish();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> TEMPLATES.clear());
    }
}
