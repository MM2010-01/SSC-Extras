package sscextras.diet;

import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.MathHelper;

/** Diet is independent of form/anatomy and survives death, reconnect and body changes. */
public final class DietState implements AutoSyncedComponent {
    private final PlayerEntity owner;
    private int step;
    private boolean trained;
    private boolean scavenger;
    private boolean scavengerHistory;
    private double nutritionRemainder;
    long nextHint;
    public DietState(PlayerEntity owner) { this.owner = owner; }
    public static DietState get(PlayerEntity player) { return DietComponents.KEY.get(player); }
    public int step() { return step; }
    public boolean trained() { return trained; }
    public boolean scavenger() { return scavenger; }
    public boolean scavengerHistory() { return scavengerHistory; }
    public void set(int step, boolean scavenger) {
        set(step, scavenger, scavenger);
    }
    void set(int step, boolean scavenger, boolean history) {
        if (owner.getWorld().isClient) return;
        step = MathHelper.clamp(step, -3, 3);
        scavenger &= step != 0;
        if (trained && this.step == step && this.scavenger == scavenger && scavengerHistory == history) return;
        trained = true;
        this.step = step; this.scavenger = scavenger; scavengerHistory = history;
        DietComponents.KEY.sync(owner);
    }
    /** Retain fractional hunger points instead of rounding away small meals' third-step gains. */
    int nutrition(int hunger, double multiplier) {
        double total = Math.max(0, hunger * multiplier) + nutritionRemainder;
        int whole = (int)Math.floor(total + 1e-9);
        if (!owner.getWorld().isClient) nutritionRemainder = Math.max(0, total - whole);
        return whole;
    }
    @Override public void readFromNbt(NbtCompound nbt) {
        step = MathHelper.clamp(nbt.getInt("Step"), -3, 3);
        scavenger = step != 0 && nbt.getBoolean("Scavenger");
        scavengerHistory = nbt.contains("ScavengerHistory") ? nbt.getBoolean("ScavengerHistory") : scavenger;
        trained = nbt.contains("Trained") ? nbt.getBoolean("Trained") : step != 0 || scavengerHistory;
        double remainder = nbt.getDouble("NutritionRemainder");
        nutritionRemainder = Double.isFinite(remainder) ? MathHelper.clamp(remainder, 0, Math.nextDown(1d)) : 0;
    }
    @Override public void writeToNbt(NbtCompound nbt) {
        nbt.putInt("Step", step); nbt.putBoolean("Scavenger", scavenger);
        nbt.putBoolean("Trained", trained);
        nbt.putBoolean("ScavengerHistory", scavengerHistory);
        nbt.putDouble("NutritionRemainder", nutritionRemainder);
    }
}
