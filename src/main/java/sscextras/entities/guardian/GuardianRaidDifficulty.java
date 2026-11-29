package sscextras.entities.guardian;

import net.minecraft.entity.EntityType;

/** Guardian raid policy; the native Raid still owns spawning, actors and victory. */
public enum GuardianRaidDifficulty {
    EASY(new int[][]{{4,0,0,0,0}, {5,1,0,0,0}}),
    MEDIUM(new int[][]{{5,1,0,0,0}, {6,2,1,0,0}, {6,2,1,1,0}}),
    HARD(new int[][]{{6,2,1,0,0}, {7,3,1,0,0}, {8,3,1,1,0}, {8,4,1,1,1}}),
    VERY_HARD(new int[][]{{8,3,1,0,0}, {8,4,2,1,0}, {9,4,2,1,0}, {10,4,2,2,1}, {10,5,2,2,2}});

    private static final int[][] WEIGHTS = {
            {70,30,0,0}, {60,40,0,0}, {50,40,10,0}, {40,40,20,0},
            {35,35,25,5}, {30,30,30,10}, {25,25,35,15}, {20,20,40,20}
    };
    private final int[][] waves;
    GuardianRaidDifficulty(int[][] waves) { this.waves = waves; }
    public int waves() { return waves.length; }
    public boolean warns() { return this == HARD || this == VERY_HARD; }

    public int attackers(int wave) {
        return java.util.Arrays.stream(waves[wave - 1]).sum();
    }

    public int variants(int wave) {
        return ordinal() + wave / 2;
    }
    public static GuardianRaidDifficulty roll(int night, int roll) {
        if (night < 1 || roll < 0 || roll >= 100) throw new IllegalArgumentException("Invalid raid night/roll");
        int[] weights = WEIGHTS[Math.min(night, WEIGHTS.length) - 1];
        for (var tier : values()) {
            roll -= weights[tier.ordinal()];
            if (roll < 0) return tier;
        }
        throw new IllegalStateException("Guardian raid weights must total 100");
    }
    public int count(EntityType<?> type, int wave) {
        int column = type == EntityType.PILLAGER ? 0 : type == EntityType.VINDICATOR ? 1
                : type == EntityType.WITCH ? 2 : type == EntityType.RAVAGER ? 3 : type == EntityType.EVOKER ? 4 : -1;
        return column < 0 || wave < 1 || wave > waves.length ? 0 : waves[wave - 1][column];
    }
}
