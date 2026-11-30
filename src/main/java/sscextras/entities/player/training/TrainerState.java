package sscextras.entities.player.training;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.MathHelper;
import sscextras.entities.player.PlayerStance;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.items.trainer.QuadrupedalTrainer;

/** The player owns QUAD and its molded limbs; accessories never carry or transfer progress. */
public final class TrainerState {
    public static final String SAVE_KEY = "SscExtrasQuadrupedalTrainer";
    public interface Owner {
        TrainerState sscExtras$trainer();
        int sscExtras$trainerHands();
        int sscExtras$trainerFeet();
        int sscExtras$trainerQuad();
        int sscExtras$trainerEquipment();
        void sscExtras$trainerSnapshot(int quad, int equipment);
    }
    private final PlayerEntity player;
    public TrainerState(PlayerEntity player) { this.player = player; }
    public int handsTicks() { return TrainerMorphs.units(player, true); }
    public int feetTicks() { return TrainerMorphs.units(player, false); }
    public void anatomy(int hands, int feet) { TrainerMorphs.set(player, hands, feet); }
    public int handsQuad, feetQuad, recoveryTicks, milestones;
    public final int[] activityTicks = new int[3];
    public net.minecraft.util.math.Vec3d previousPosition;
    public boolean moving;
    public int walkingTicks, standingTicks;
    public int lastHint = Integer.MIN_VALUE;
    public net.minecraft.util.Identifier autoRejectedForm;
    public int lastTick = Integer.MIN_VALUE;
    public PlayerStance.Request stance;

    public static TrainerState get(PlayerEntity player) { return ((Owner)player).sscExtras$trainer(); }
    public int quad() { return (handsQuad + feetQuad) / 2; }
    public void quad(int hands, int feet) {
        handsQuad = MathHelper.clamp(hands, 0, QuadrupedalTrainer.MAX_PROGRESS);
        feetQuad = MathHelper.clamp(feet, 0, QuadrupedalTrainer.MAX_PROGRESS);
        morph(0);
    }
    /** Worn molds choose the limbs; their current QUAD contribution determines the shape. */
    public void morph(int molds) {
        QuadrupedalTrainer.MOLD.morph(player, TrainerMorphs.HANDS, handsQuad, (molds & QuadrupedalTrainer.HANDS) != 0);
        QuadrupedalTrainer.MOLD.morph(player, TrainerMorphs.FEET, feetQuad, (molds & QuadrupedalTrainer.FEET) != 0);
        sscextras.entities.player.bodymorph.PawPads.retainCompleted(player);
    }
    public void write(NbtCompound root) {
        root.put(SAVE_KEY, snapshot());
    }
    public NbtCompound snapshot() {
        var nbt = new NbtCompound();
        nbt.putInt("Version", 2);
        nbt.putInt("HandsQuad", handsQuad); nbt.putInt("FeetQuad", feetQuad);
        nbt.putInt("Quad", quad()); nbt.putInt("Milestones", milestones);
        return nbt;
    }
    public void read(NbtCompound root) {
        var nbt = root.getCompound(SAVE_KEY);
        readTraining(nbt, !root.contains(BodyMorphState.SAVE_KEY) && root.contains(SAVE_KEY) && nbt.getInt("Version") < 2);
    }
    /** A golem vessel carries its physical training alongside its molded anatomy. */
    public void restoreTraining(NbtCompound snapshot) { readTraining(snapshot, false); }
    private void readTraining(NbtCompound nbt, boolean migrateAnatomy) {
        int handsTicks = MathHelper.clamp(nbt.getInt("Hands"), 0, QuadrupedalTrainer.MAX_PROGRESS);
        int feetTicks = MathHelper.clamp(nbt.getInt("Feet"), 0, QuadrupedalTrainer.MAX_PROGRESS);
        if (migrateAnatomy) {
            BodyMorphState.get(player).clear(TrainerMorphs.SHAPE);
            anatomy(handsTicks, feetTicks);
        }
        // Version 1.31.6 stored anatomy only; keep its visible training progress.
        if (nbt.contains("HandsQuad") && nbt.contains("FeetQuad")) quad(nbt.getInt("HandsQuad"), nbt.getInt("FeetQuad"));
        else if (!nbt.contains("Quad")) quad(handsTicks, feetTicks);
        else {
            // Preserve the prior gauge exactly, including recovery or ritual gain.
            // Allocate its halves as close to the saved limb proportions as possible.
            int total = 2 * MathHelper.clamp(nbt.getInt("Quad"), 0, QuadrupedalTrainer.MAX_PROGRESS);
            int hands = MathHelper.clamp((total + handsTicks - feetTicks) / 2,
                    Math.max(0, total - QuadrupedalTrainer.MAX_PROGRESS), Math.min(QuadrupedalTrainer.MAX_PROGRESS, total));
            quad(hands, total - hands);
        }
        milestones = nbt.contains("Milestones") ? nbt.getInt("Milestones") : QuadrupedalTrainer.reachedMilestones(quad());
        lastTick = Integer.MIN_VALUE; autoRejectedForm = null;
        resetActivity(); resetGait(); recoveryTicks = 0; previousPosition = null; moving = false;
    }
    public void resetActivity() { java.util.Arrays.fill(activityTicks, 0); }
    public void resetGait() {
        walkingTicks = standingTicks = 0;
        if (stance != null) { stance.close(); stance = null; }
    }
    public void sync(PlayerEntity player, int equipment) {
        ((Owner)player).sscExtras$trainerSnapshot(quad(), equipment);
        BodyMorphState.get(player).sync(player);
    }
}
