package sscextras.entities.guardian;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

/** One private roster roll per admitted village night. */
public enum GuardianRaidRoster {
    ILLAGERS, CLASSIC, MIXED, CREEPERS, SPIDER_JOCKEYS, BABY_ZOMBIES;

    public static GuardianRaidRoster roll(int roll) {
        if (roll < 0 || roll >= 100) throw new IllegalArgumentException("Invalid guardian raid roster roll");
        if (roll < 45) return ILLAGERS;
        if (roll < 85) return CLASSIC;
        if (roll < 97) return MIXED;
        return switch (roll) {
            case 97 -> CREEPERS;
            case 98 -> SPIDER_JOCKEYS;
            default -> BABY_ZOMBIES;
        };
    }

    private static final Fighter[] CLASSIC_MOBS = {Fighter.ZOMBIE, Fighter.SKELETON, Fighter.CREEPER, Fighter.SPIDER};
    private static final Fighter[] VARIANTS = {Fighter.HUSK, Fighter.STRAY, Fighter.BABY, Fighter.CHICKEN_JOCKEY, Fighter.SPIDER_JOCKEY};

    int groups(int budget) {
        return this == SPIDER_JOCKEYS ? (budget + 1) / 2 : budget;
    }

    Fighter fighter(int index, int offset, int variants, Random random) {
        return switch (this) {
            case CLASSIC -> CLASSIC_MOBS[(index + offset) % CLASSIC_MOBS.length];
            case MIXED -> index < variants ? VARIANTS[random.nextInt(VARIANTS.length)]
                    : CLASSIC_MOBS[(index + offset) % CLASSIC_MOBS.length];
            case CREEPERS -> Fighter.CREEPER;
            case SPIDER_JOCKEYS -> Fighter.SPIDER_JOCKEY;
            case BABY_ZOMBIES -> index < Math.max(1, variants) ? Fighter.CHICKEN_JOCKEY : Fighter.BABY;
            case ILLAGERS -> throw new IllegalStateException("Illager waves use native raid members");
        };
    }

    enum Fighter {
        ZOMBIE(EntityType.ZOMBIE), SKELETON(EntityType.SKELETON), CREEPER(EntityType.CREEPER),
        SPIDER(EntityType.SPIDER), HUSK(EntityType.HUSK), STRAY(EntityType.STRAY),
        BABY(EntityType.ZOMBIE), CHICKEN_JOCKEY(EntityType.CHICKEN), SPIDER_JOCKEY(EntityType.SPIDER);

        private final EntityType<? extends MobEntity> base;
        Fighter(EntityType<? extends MobEntity> base) { this.base = base; }

        MobEntity create(ServerWorld world, BlockPos pos) {
            var mob = initialize(base, world, pos, this == BABY);
            if (mob == null) return null;
            // Vanilla spider initialization can supply its own skeleton passenger.
            if (this == SPIDER) mob.removeAllPassengers();
            if (this == SPIDER_JOCKEY && !mob.hasPassengers()) {
                var rider = initialize(EntityType.SKELETON, world, pos, false);
                if (rider == null || !rider.startRiding(mob)) return null;
            } else if (this == CHICKEN_JOCKEY) {
                ((ChickenEntity)mob).setHasJockey(true);
                var rider = initialize(EntityType.ZOMBIE, world, pos, true);
                if (rider == null || !rider.startRiding(mob)) return null;
            }
            return mob;
        }

        private static MobEntity initialize(EntityType<? extends MobEntity> type, ServerWorld world, BlockPos pos, boolean baby) {
            var mob = type.create(world);
            if (mob == null) return null;
            mob.refreshPositionAndAngles(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, world.random.nextFloat() * 360, 0);
            mob.initialize(world, world.getLocalDifficulty(pos), SpawnReason.EVENT,
                    mob instanceof ZombieEntity ? new ZombieEntity.ZombieData(baby, false) : null, null);
            mob.setOnGround(true);
            return mob;
        }
    }
}
