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
import sscextras.entities.guardian.GuardianRaidRoster;
import sscextras.entities.guardian.GuardianMonsterWave;
import sscextras.entities.guardian.GuardianRaids;

/** Only marked Guardian raids override wave policy; native Raid owns the lifecycle. */
@Mixin(Raid.class)
public abstract class GuardianRaidMixin implements GuardianRaids.Access {
    @Shadow @Final @Mutable private int waveCount;
    @Shadow private int preRaidTicks;
    @Shadow private int wavesSpawned;
    @Shadow private int badOmenLevel;
    @Shadow @Final private ServerBossBar bar;
    @Shadow @Final private ServerWorld world;
    @Shadow private float totalHealth;
    @Unique private GuardianRaidDifficulty sscextras$difficulty;
    @Unique private GuardianMonsterWave sscextras$monsters;
    @Unique private boolean sscextras$reportedFinish;

    @Override public GuardianRaidDifficulty guardianDifficulty() { return sscextras$difficulty; }
    @Override public GuardianMonsterWave guardianMonsters() { return sscextras$monsters; }
    @Override public void guardianConfigure(GuardianRaidDifficulty difficulty, GuardianRaidRoster roster) {
        sscextras$difficulty = difficulty;
        sscextras$monsters = roster == GuardianRaidRoster.ILLAGERS ? null : new GuardianMonsterWave(roster);
        waveCount = difficulty.waves(); preRaidTicks = 600; badOmenLevel = 1;
    }
    @Inject(method = "<init>(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/nbt/NbtCompound;)V", at = @At("TAIL"))
    private void sscextras$read(ServerWorld world, NbtCompound tag, CallbackInfo ci) {
        if (!tag.contains("SscExtrasGuardianDifficulty")) return;
        int tier = tag.getInt("SscExtrasGuardianDifficulty");
        if (tier >= 0 && tier < GuardianRaidDifficulty.values().length) {
            sscextras$difficulty = GuardianRaidDifficulty.values()[tier];
            sscextras$monsters = GuardianMonsterWave.read(tag);
        }
    }
    @Inject(method = "writeNbt", at = @At("RETURN"))
    private void sscextras$write(NbtCompound tag, CallbackInfoReturnable<NbtCompound> cir) {
        if (sscextras$difficulty != null) cir.getReturnValue().putInt("SscExtrasGuardianDifficulty", sscextras$difficulty.ordinal());
        if (sscextras$monsters != null) sscextras$monsters.write(cir.getReturnValue());
    }
    @Inject(method = "getCount", at = @At("HEAD"), cancellable = true)
    private void sscextras$count(@Coerce Object member, int wave, boolean extra, CallbackInfoReturnable<Integer> cir) {
        if (sscextras$difficulty != null)
            cir.setReturnValue(sscextras$monsters == null
                    ? sscextras$difficulty.count(((GuardianRaidMemberAccessor)member).guardianEntityType(), wave) : 0);
    }
    @Inject(method = "getBonusCount", at = @At("HEAD"), cancellable = true)
    private void sscextras$bonus(@Coerce Object member, Random random, int wave, LocalDifficulty local, boolean extra, CallbackInfoReturnable<Integer> cir) {
        if (sscextras$difficulty != null) cir.setReturnValue(0);
    }
    @Inject(method = "hasExtraWave", at = @At("HEAD"), cancellable = true)
    private void sscextras$extra(CallbackInfoReturnable<Boolean> cir) {
        if (sscextras$difficulty != null) cir.setReturnValue(false);
    }
    @Inject(method = "spawnNextWave", at = @At(value = "INVOKE", target = "Lnet/minecraft/village/raid/Raid;updateBar()V"))
    private void sscextras$spawnMonsters(BlockPos pos, CallbackInfo ci) {
        if (sscextras$monsters != null) totalHealth += sscextras$monsters.spawn((Raid)(Object)this, sscextras$difficulty, pos);
    }
    @Inject(method = "addToWave(ILnet/minecraft/entity/raid/RaiderEntity;Z)Z", at = @At("HEAD"), cancellable = true)
    private void sscextras$keepRoster(int wave, net.minecraft.entity.raid.RaiderEntity mob, boolean countHealth, CallbackInfoReturnable<Boolean> cir) {
        if (sscextras$monsters != null) cir.setReturnValue(false);
    }
    @Inject(method = "getRaiderCount", at = @At("RETURN"), cancellable = true)
    private void sscextras$remaining(CallbackInfoReturnable<Integer> cir) {
        if (sscextras$monsters != null) cir.setReturnValue(cir.getReturnValueI() + sscextras$monsters.size());
    }
    @Inject(method = "getCurrentRaiderHealth", at = @At("RETURN"), cancellable = true)
    private void sscextras$health(CallbackInfoReturnable<Float> cir) {
        if (sscextras$monsters != null) cir.setReturnValue(cir.getReturnValueF() + sscextras$monsters.health(world));
    }
    @Inject(method = "removeObsoleteRaiders", at = @At("TAIL"))
    private void sscextras$updateMembers(CallbackInfo ci) {
        if (sscextras$monsters != null) sscextras$monsters.update((Raid)(Object)this);
    }
    @Inject(method = "invalidate", at = @At("HEAD"))
    private void sscextras$releaseMembers(CallbackInfo ci) {
        if (sscextras$monsters != null) sscextras$monsters.release(world);
    }
    @Inject(method = "tick", at = @At("RETURN"))
    private void sscextras$bar(CallbackInfo ci) {
        var raid = (Raid)(Object)this;
        if (sscextras$difficulty == null) return;
        if (raid.isFinished() && !sscextras$reportedFinish) {
            if (sscextras$monsters != null) sscextras$monsters.release(world);
            GuardianRaids.recordFinish((ServerWorld)raid.getWorld(), raid);
            sscextras$reportedFinish = true;
        }
        if (raid.isFinished() || raid.hasStopped()) return;
        int remaining = raid.getRaiderCount();
        if (wavesSpawned == 0 && preRaidTicks > 0) bar.setPercent(1 - preRaidTicks / 600f);
        if (remaining == 0 && wavesSpawned < waveCount)
            bar.setName(Text.translatable("event.ssc-extras.guardian_raid.preparing", wavesSpawned + 1, waveCount));
        else bar.setName(Text.translatable("event.ssc-extras.guardian_raid.wave", wavesSpawned, waveCount, remaining));
    }
}
