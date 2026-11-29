package sscextras.entities.guardian;

import static net.minecraft.SharedConstants.TICKS_PER_IN_GAME_DAY;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.PointOfInterestTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.raid.Raid;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.poi.PointOfInterestStorage;
import sscextras.config.SscExtrasConfig;
import java.util.Comparator;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.events.guardian.GuardianVillages;
import sscextras.events.guardian.GuardianWorldState;
import sscextras.items.guardian.GuardianEquipment;

/** Server-only nightly admission. Native RaidManager owns each admitted raid. */
public final class GuardianRaids {
    public static final int VILLAGE_RADIUS = 96;
    private GuardianRaids() { }

    public interface Access {
        GuardianRaidDifficulty guardianDifficulty();
        void guardianConfigure(GuardianRaidDifficulty difficulty, GuardianRaidRoster roster);
        GuardianMonsterWave guardianMonsters();
    }
    public interface Manager {
        Raid guardianCreate(BlockPos center, GuardianRaidDifficulty difficulty, GuardianRaidRoster roster);
        Raid guardianFindLegacyRaid(Village village);
    }

    /** Persistent village-area history, independent of its current player/pedestal claims. */
    public static final class Village {
        public final RegistryKey<World> world;
        public final BlockPos center;
        public int nights;
        public long lastDay = Long.MIN_VALUE;
        public int raidId;
        public boolean finished;
        public Village(RegistryKey<World> world, BlockPos center) {
            this.world = world; this.center = center.toImmutable();
        }
        public boolean contains(ServerWorld world, BlockPos pos) {
            return this.world.equals(world.getRegistryKey()) && center.getSquaredDistance(pos) < VILLAGE_RADIUS * VILLAGE_RADIUS;
        }
        public NbtCompound write() {
            var tag = new NbtCompound();
            tag.putString("World", world.getValue().toString()); tag.putLong("Center", center.asLong());
            tag.putInt("Nights", nights); tag.putLong("LastDay", lastDay);
            tag.putInt("RaidId", raidId); tag.putBoolean("Finished", finished); return tag;
        }
        public static Village read(NbtCompound tag) {
            var id = Identifier.tryParse(tag.getString("World"));
            if (id == null) return null;
            var village = new Village(RegistryKey.of(RegistryKeys.WORLD, id), BlockPos.fromLong(tag.getLong("Center")));
            village.nights = Math.max(0, tag.getInt("Nights"));
            village.lastDay = tag.contains("LastDay") ? tag.getLong("LastDay") : Long.MIN_VALUE;
            village.raidId = tag.getInt("RaidId"); village.finished = tag.getBoolean("Finished");
            return village;
        }
        private boolean matches(ServerWorld world, Raid raid) {
            // Older histories lack a native raid ID. Match their in-flight raid by its village area.
            return this.world.equals(world.getRegistryKey())
                    && (raidId == 0 ? contains(world, raid.getCenter()) : raidId == raid.getRaidId());
        }
    }

    public static void recordFinish(ServerWorld world, Raid raid) {
        var data = GuardianWorldState.get(world.getServer());
        data.raidVillages.stream().filter(village -> village.matches(world, raid))
                .min(Comparator.comparing((Village village) -> village.raidId == 0)
                        .thenComparingDouble(village -> village.center.getSquaredDistance(raid.getCenter())))
                .filter(village -> !village.finished || village.raidId != raid.getRaidId())
                .ifPresent(village -> {
                    village.raidId = raid.getRaidId();
                    village.finished = true;
                    data.markDirty();
                    world.updateSleepingPlayers();
                });
    }

    /** The village's admission day during the night, or no active night during daylight. */
    public static long raidNight(long time) {
        return Math.floorMod(time, TICKS_PER_IN_GAME_DAY) >= 13000 ? Math.floorDiv(time, TICKS_PER_IN_GAME_DAY) : Long.MIN_VALUE;
    }

    private static BlockPos finishedRaidCenter(ServerWorld world, GuardianWorldState.Village claim) {
        long night = raidNight(world.getTimeOfDay());
        if (night == Long.MIN_VALUE || claim == null || !claim.world.equals(world.getRegistryKey())) return null;
        var pedestal = claim.pedestal;
        var center = center(world, pedestal);
        if (center == null) center = pedestal;
        var village = history(world, pedestal, center);
        if (village == null || village.lastDay != night || village.nights == 0) return null;
        if (village.raidId == 0 && !village.finished) {
            // Old saves recorded the admitted night but omitted its raid ID and outcome.
            var raid = ((Manager)world.getRaidManager()).guardianFindLegacyRaid(village);
            if (raid != null) village.raidId = raid.getRaidId();
            village.finished = raid == null || raid.isFinished();
            GuardianWorldState.get(world.getServer()).markDirty();
        }
        return village.finished ? center : null;
    }

    public static boolean exemptFromNightVote(ServerPlayerEntity player) {
        return finishedTonight(player) && !GuardianSleep.onlyGuardians(player.getServerWorld().getPlayers());
    }

    static boolean finishedTonight(ServerPlayerEntity player) {
        return RuneboundGuardian.construct(player) && finishedRaidCenter(player.getServerWorld(), GuardianVillages.claim(player)) != null;
    }

    public static boolean finishedTonight(ServerPlayerEntity player, BlockPos pedestal) {
        var world = player.getServerWorld();
        var claim = GuardianVillages.claim(player);
        if (claim == null || !claim.pedestal.equals(pedestal) || claim.ritualTicks > 0) return false;
        var center = finishedRaidCenter(world, claim);
        if (center == null) return false;
        var localRaid = world.getRaidAt(pedestal);
        var centerRaid = world.getRaidAt(center);
        return (localRaid == null || localRaid.isFinished()) && (centerRaid == null || centerRaid.isFinished());
    }

    public static boolean ongoingAt(ServerWorld world, BlockPos pos) {
        var raid = world.getRaidAt(pos);
        return raid != null && ((Access)raid).guardianDifficulty() != null && !raid.isFinished() && !raid.hasStopped();
    }

    public static boolean eligible(ServerPlayerEntity player) {
        var world = player.getServerWorld();
        var claim = GuardianVillages.claim(player);
        var state = RuneboundGuardian.state(player);
        return RuneboundGuardian.stage(player) >= 2 && player.isAlive() && !player.isCreative() && !player.isSpectator()
                && !state.detached && state.ritualTicks == 0 && claim != null && claim.ritualTicks == 0
                && claim.world.equals(world.getRegistryKey())
                && player.squaredDistanceTo(GuardianPedestal.position(claim.pedestal)) <= GuardianEquipment.RANGE * GuardianEquipment.RANGE
                && world.isChunkLoaded(claim.pedestal) && GuardianPedestal.intact(world, claim.pedestal)
                && world.isNearOccupiedPointOfInterest(claim.pedestal)
                && !GuardianVillages.villagers(world, claim.pedestal).isEmpty();
    }

    /** Called once per second by the existing Guardian world tick. Never loads absent chunks. */
    public static void tick(ServerWorld world) {
        long time = world.getTimeOfDay(), phase = Math.floorMod(time, TICKS_PER_IN_GAME_DAY);
        if (!SscExtrasConfig.guardianNightlyRaids() || phase < 13000 || phase >= 23000
                || !world.getDimension().hasRaids() || world.getDifficulty() == Difficulty.PEACEFUL
                || world.getGameRules().getBoolean(GameRules.DISABLE_RAIDS)) return;
        // Stable order also makes simultaneous first bindings choose the same saved area.
        for (var player : world.getPlayers().stream().sorted(Comparator.comparing(ServerPlayerEntity::getUuid)).toList())
            if (eligible(player)) tryStart(player);
    }

    private static BlockPos center(ServerWorld world, BlockPos pedestal) {
        var pois = world.getPointOfInterestStorage().getInCircle(type -> type.isIn(PointOfInterestTypeTags.VILLAGE),
                pedestal, GuardianVillages.RADIUS, PointOfInterestStorage.OccupationStatus.IS_OCCUPIED).toList();
        if (pois.isEmpty()) return null;
        Vec3d sum = Vec3d.ZERO;
        for (var poi : pois) sum = sum.add(Vec3d.ofCenter(poi.getPos()));
        return BlockPos.ofFloored(sum.multiply(1.0 / pois.size()));
    }
    private static Village history(ServerWorld world, BlockPos pedestal, BlockPos center) {
        return GuardianWorldState.get(world.getServer()).raidVillages.stream()
                .filter(v -> v.contains(world, center) || v.contains(world, pedestal))
                .min(Comparator.comparingDouble(v -> v.center.getSquaredDistance(center))).orElse(null);
    }
    static Raid tryStart(ServerPlayerEntity player) {
        var world = player.getServerWorld();
        var pedestal = GuardianVillages.claim(player).pedestal;
        var center = center(world, pedestal);
        if (center == null) return null;
        if (!world.isChunkLoaded(center) || world.getRaidAt(center) != null || world.getRaidAt(pedestal) != null) return null;
        var data = GuardianWorldState.get(world.getServer());
        var village = history(world, pedestal, center);
        long day = Math.floorDiv(world.getTimeOfDay(), TICKS_PER_IN_GAME_DAY);
        if (village != null && day <= village.lastDay) return null;
        int night = village == null ? 1 : (int)Math.min(Integer.MAX_VALUE, (long)village.nights + 1);
        var difficulty = GuardianRaidDifficulty.roll(night, world.random.nextInt(100));
        var roster = GuardianRaidRoster.roll(world.random.nextInt(100));
        Raid raid = ((Manager)world.getRaidManager()).guardianCreate(center, difficulty, roster);
        if (village == null) { village = new Village(world.getRegistryKey(), center); data.raidVillages.add(village); }
        village.nights = night; village.lastDay = day; village.raidId = raid.getRaidId(); village.finished = false;
        data.markDirty();
        if (difficulty.warns()) {
            for (var nearby : world.getPlayers()) if (nearby.squaredDistanceTo(Vec3d.ofCenter(center)) <= 128 * 128)
                sscextras.entities.player.Announce.notice(nearby, Text.translatable("message.ssc-extras.guardian.raid_warning"));
        }
        world.playSound(null, center, SoundEvents.EVENT_RAID_HORN.value(), SoundCategory.HOSTILE, 6, 1);
        return raid;
    }
}
