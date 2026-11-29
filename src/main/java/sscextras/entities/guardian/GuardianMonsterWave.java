package sscextras.entities.guardian;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ai.NoPenaltyTargeting;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.raid.Raid;
import sscextras.events.guardian.GuardianVillages;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Non-illager participants in a native Raid, whose own wave collection only accepts RaiderEntity. */
public final class GuardianMonsterWave {
    public interface Member {
        int guardianRaidId();
        void guardianRaidId(int id);
    }

    public final GuardianRaidRoster roster;
    // A freshly loaded raid can tick before its entities. Count missing UUIDs during that grace period.
    private final Map<UUID, Integer> members = new LinkedHashMap<>();

    public GuardianMonsterWave(GuardianRaidRoster roster) { this.roster = roster; }

    public int size() { return members.size(); }

    public float spawn(Raid raid, GuardianRaidDifficulty difficulty, BlockPos pos) {
        var world = (ServerWorld)raid.getWorld();
        int wave = raid.getGroupsSpawned();
        int groups = roster.groups(difficulty.attackers(wave));
        int offset = world.random.nextInt(4);
        for (int i = 0; i < groups; i++) {
            var mob = roster.fighter(i, offset, difficulty.variants(wave), world.random).create(world, pos);
            if (mob == null || !world.spawnNewEntityAndPassengers(mob)) continue;
            mob.streamSelfAndPassengers().filter(HostileEntity.class::isInstance).forEach(fighter -> {
                members.put(fighter.getUuid(), 0);
                ((Member)fighter).guardianRaidId(raid.getRaidId());
            });
        }
        return health(world);
    }

    public float health(ServerWorld world) {
        float health = 0;
        for (UUID id : members.keySet()) if (world.getEntity(id) instanceof HostileEntity mob) health += mob.getHealth();
        return health;
    }

    public void update(Raid raid) {
        if (members.isEmpty()) return;
        var world = (ServerWorld)raid.getWorld();
        var villagers = GuardianVillages.villagers(world, raid.getCenter());
        var iter = members.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            if (!(world.getEntity(entry.getKey()) instanceof HostileEntity mob)) {
                if (entry.getValue() >= 30) iter.remove();
                else entry.setValue(entry.getValue() + 1);
                continue;
            }
            if (!mob.isAlive() || raid.getCenter().getSquaredDistance(mob.getBlockPos()) >= Raid.SQUARED_MAX_RAIDER_DISTANCE) {
                ((Member)mob).guardianRaidId(0);
                iter.remove();
                continue;
            }
            entry.setValue(0);
            ((Member)mob).guardianRaidId(raid.getRaidId());
            advance(mob, raid.getCenter(), villagers);
        }
        if (raid.getTotalHealth() > 0) raid.updateBar();
    }

    private static void advance(HostileEntity mob, BlockPos center, List<VillagerEntity> villagers) {
        if (mob.getTarget() != null && mob.getTarget().isAlive()) return;
        var villager = villagers.stream().filter(mob::canTarget)
                .min(Comparator.comparingDouble(mob::squaredDistanceTo)).orElse(null);
        if (villager != null && mob.squaredDistanceTo(villager) <= 24 * 24) {
            mob.setTarget(villager);
            return;
        }
        var destination = villager != null ? villager.getPos() : Vec3d.ofCenter(center);
        var step = NoPenaltyTargeting.findTo(mob, 15, 4, destination, Math.PI / 2);
        if (step != null) mob.getNavigation().startMovingTo(step.x, step.y, step.z, 1);
    }

    public static void removed(HostileEntity mob, Entity killer) {
        int id = ((Member)mob).guardianRaidId();
        if (id == 0 || !(mob.getWorld() instanceof ServerWorld world)) return;
        var raid = world.getRaidManager().getRaid(id);
        if (raid == null) return;
        var wave = ((GuardianRaids.Access)raid).guardianMonsters();
        if (wave == null || wave.members.remove(mob.getUuid()) == null) return;
        ((Member)mob).guardianRaidId(0);
        if (killer instanceof PlayerEntity) raid.addHero(killer);
        raid.updateBar();
        world.getRaidManager().markDirty();
    }

    public void release(ServerWorld world) {
        for (UUID id : members.keySet()) if (world.getEntity(id) instanceof Member mob) mob.guardianRaidId(0);
        members.clear();
    }

    public void write(NbtCompound tag) {
        tag.putString("SscExtrasGuardianRoster", roster.name());
        var list = new NbtList();
        for (var id : members.keySet()) list.add(NbtHelper.fromUuid(id));
        tag.put("SscExtrasGuardianMonsters", list);
    }

    public static GuardianMonsterWave read(NbtCompound tag) {
        for (var roster : GuardianRaidRoster.values()) {
            if (roster == GuardianRaidRoster.ILLAGERS || !roster.name().equals(tag.getString("SscExtrasGuardianRoster"))) continue;
            var wave = new GuardianMonsterWave(roster);
            for (var id : tag.getList("SscExtrasGuardianMonsters", NbtElement.INT_ARRAY_TYPE))
                wave.members.put(NbtHelper.toUuid(id), 0);
            return wave;
        }
        return null;
    }
}
