package sscextras.mixin;

import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.raid.Raid;
import net.minecraft.world.LocalDifficulty;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import sscextras.entities.guardian.GuardianRaidDifficulty;
import sscextras.entities.guardian.GuardianRaids;

/** Only marked Guardian raids override wave policy; native Raid owns the lifecycle. */
@Mixin(Raid.class)
public abstract class GuardianRaidMixin implements GuardianRaids.Access {
    @Shadow @Final @Mutable private int waveCount;
    @Shadow private int preRaidTicks;
    @Shadow private int wavesSpawned;
    @Shadow private int badOmenLevel;
    @Shadow @Final private ServerBossBar bar;
    @Unique private GuardianRaidDifficulty sscextras$difficulty;
    @Unique private boolean sscextras$reportedFinish;

    @Override public GuardianRaidDifficulty guardianDifficulty() { return sscextras$difficulty; }
    @Override public void guardianConfigure(GuardianRaidDifficulty difficulty) {
        sscextras$difficulty = difficulty;
        waveCount = difficulty.waves(); preRaidTicks = 600; badOmenLevel = 1;
    }
    @Inject(method = "<init>(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"))
    private void sscextras$read(ServerWorld world, NbtCompound tag, CallbackInfo ci) {
        if (!tag.contains("SscExtrasGuardianDifficulty")) return;
        int tier = tag.getInt("SscExtrasGuardianDifficulty");
        if (tier >= 0 && tier < GuardianRaidDifficulty.values().length)
            sscextras$difficulty = GuardianRaidDifficulty.values()[tier];
    }
    @Inject(method = "writeNbt", at = @At("RETURN"))
    private void sscextras$write(NbtCompound tag, CallbackInfoReturnable<NbtCompound> cir) {
        if (sscextras$difficulty != null) cir.getReturnValue().putInt("SscExtrasGuardianDifficulty", sscextras$difficulty.ordinal());
    }
    @Inject(method = "getCount", at = @At("HEAD"), cancellable = true)
    private void sscextras$count(@Coerce Object member, int wave, boolean extra, CallbackInfoReturnable<Integer> cir) {
        if (sscextras$difficulty != null)
            cir.setReturnValue(sscextras$difficulty.count(((GuardianRaidMemberAccessor)member).guardianEntityType(), wave));
    }
    @Inject(method = "getBonusCount", at = @At("HEAD"), cancellable = true)
    private void sscextras$bonus(@Coerce Object member, Random random, int wave, LocalDifficulty local, boolean extra, CallbackInfoReturnable<Integer> cir) {
        if (sscextras$difficulty != null) cir.setReturnValue(0);
    }
    @Inject(method = "hasExtraWave", at = @At("HEAD"), cancellable = true)
    private void sscextras$extra(CallbackInfoReturnable<Boolean> cir) {
        if (sscextras$difficulty != null) cir.setReturnValue(false);
    }
    @Inject(method = "tick", at = @At("TAIL"))
    private void sscextras$bar(CallbackInfo ci) {
        var raid = (Raid)(Object)this;
        if (sscextras$difficulty == null) return;
        if (raid.isFinished() && !sscextras$reportedFinish) {
            GuardianRaids.recordFinish((ServerWorld)raid.getWorld(), raid);
            sscextras$reportedFinish = true;
        }
        if (raid.isFinished() || raid.hasStopped()) return;
        int remaining = raid.getRaiderCount();
        if (wavesSpawned == 0 && preRaidTicks > 0) bar.setPercent(1 - preRaidTicks / 600f);
        if (remaining == 0 && wavesSpawned < waveCount)
            bar.setName(Text.translatable("event.ssc-extras.guardian_raid.preparing", sscextras$difficulty.text(), wavesSpawned + 1, waveCount));
        else bar.setName(Text.translatable("event.ssc-extras.guardian_raid.wave", sscextras$difficulty.text(), wavesSpawned, waveCount, remaining));
    }
}
