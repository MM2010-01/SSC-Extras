package sscextras.mixin;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.raid.Raid;
import net.minecraft.village.raid.RaidManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import sscextras.entities.guardian.GuardianRaidDifficulty;
import sscextras.entities.guardian.GuardianRaids;
import java.util.Map;

/** Admit a native raid without consuming a player's unrelated Bad Omen effect. */
@Mixin(RaidManager.class)
public abstract class GuardianRaidManagerMixin implements GuardianRaids.Manager {
    @Shadow @Final private Map<Integer, Raid> raids;
    @Shadow @Final private ServerWorld world;
    @Shadow private int nextId() { throw new AssertionError(); }

    @Override public Raid guardianCreate(BlockPos center, GuardianRaidDifficulty difficulty) {
        var raid = new Raid(nextId(), world, center);
        ((GuardianRaids.Access)raid).guardianConfigure(difficulty);
        raids.put(raid.getRaidId(), raid);
        ((RaidManager)(Object)this).markDirty();
        return raid;
    }
}
