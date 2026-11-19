package sscextras.entities.player.instinct;

import net.minecraft.util.Identifier;
import net.minecraft.nbt.NbtList;

public interface InstinctTarget {
    double sscExtras$getBlockedGain();
    void sscExtras$addBlockedGain(double amount);
    Identifier sscExtras$getTarget();

    void sscExtras$setTarget(Identifier target);
    float sscExtras$getAttemptedRate();
    void sscExtras$setAttemptedRate(float rate);
    NbtList sscExtras$takeLegacyImmediateEffects();
}
