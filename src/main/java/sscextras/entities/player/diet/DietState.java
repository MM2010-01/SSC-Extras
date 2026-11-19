package sscextras.entities.player.diet;

import dev.onyxstudios.cca.api.v3.component.sync.AutoSyncedComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.MathHelper;

/** Diet is independent of form/anatomy and survives death, reconnect and body changes. */
public final class DietState implements AutoSyncedComponent {
    /** Exact thirds and all meal increments fit in these integer units. */
    public static final int UNITS_PER_POINT = 300, STEP_UNITS = 10000, MAX_UNITS = 3 * STEP_UNITS;
    public static final int CONDITIONER_UNITS = 10050; // 33.5 progress points.
    private final PlayerEntity owner;
    private int step, progressUnits;
    private boolean trained;
    private boolean scavenger;
    private boolean scavengerHistory;
    private double nutritionRemainder;
    long nextHint;
    public DietState(PlayerEntity owner) { this.owner = owner; }
    public static DietState get(PlayerEntity player) { return DietComponents.KEY.get(player); }
    public int step() { return step; }
    private long revision;
    /** Transient view invalidation for presentation, never a saved gameplay value. */
    public long revision() { return revision; }
    public int progressUnits() { return progressUnits; }
    public double progress() { return progressUnits / (double)UNITS_PER_POINT; }
    public boolean trained() { return trained; }
    public boolean scavenger() { return scavenger; }
    public boolean scavengerHistory() { return scavengerHistory; }
    public void set(int step, boolean scavenger) {
        set(step, scavenger, scavenger);
    }
    void set(int step, boolean scavenger, boolean history) {
        if (owner.getWorld().isClient) return;
        step = MathHelper.clamp(step, -3, 3);
        update(step * STEP_UNITS, step, scavenger, history);
    }
    /** Move the meter without snapping away fractional progress or immediately losing an attained tier. */
    public void setProgress(int units, boolean scavenger) {
        setProgress(units, scavenger, scavenger || scavengerHistory);
    }
    void setProgress(int units, boolean scavenger, boolean history) {
        if (owner.getWorld().isClient) return;
        units = MathHelper.clamp(units, -MAX_UNITS, MAX_UNITS);
        update(units, tier(step, units), scavenger, history);
    }
    private static int tier(int previous, int units) {
        if (units == 0) return 0;
        int direction = Integer.signum(units), amount = Math.abs(units);
        int level = Integer.signum(previous) == direction ? Math.abs(previous) : 0;
        while (level < 3 && amount >= (level + 1) * STEP_UNITS) level++;
        while (level > 0 && amount <= (level - 1) * STEP_UNITS) level--;
        return level * direction;
    }
    private void update(int units, int step, boolean scavenger, boolean history) {
        scavenger &= units != 0;
        if (trained && progressUnits == units && this.step == step && this.scavenger == scavenger && scavengerHistory == history) return;
        revision++;
        trained = true;
        progressUnits = units; this.step = step; this.scavenger = scavenger; scavengerHistory = history;
        DietComponents.KEY.sync(owner);
    }
    /** Retain fractional hunger points instead of rounding away small meals' third-step gains. */
    int nutrition(int hunger, double multiplier) {
        return nutrition(hunger * multiplier);
    }
    public int previewNutrition(double amount) { return (int)Math.floor(Math.max(0, amount) + nutritionRemainder + 1e-9); }
    int nutrition(double amount) {
        double total = Math.max(0, amount) + nutritionRemainder;
        int whole = (int)Math.floor(total + 1e-9);
        double next = Math.max(0, total - whole);
        if (!owner.getWorld().isClient && Math.abs(next - nutritionRemainder) > 1e-9) {
            nutritionRemainder = next;
            DietComponents.KEY.sync(owner);
        }
        return whole;
    }
    @Override public void readFromNbt(NbtCompound nbt) {
        revision++;
        step = MathHelper.clamp(nbt.getInt("Step"), -3, 3);
        progressUnits = nbt.contains("ProgressUnits") ? MathHelper.clamp(nbt.getInt("ProgressUnits"), -MAX_UNITS, MAX_UNITS) : step * STEP_UNITS;
        step = tier(step, progressUnits);
        scavenger = progressUnits != 0 && nbt.getBoolean("Scavenger");
        scavengerHistory = nbt.contains("ScavengerHistory") ? nbt.getBoolean("ScavengerHistory") : scavenger;
        trained = nbt.contains("Trained") ? nbt.getBoolean("Trained") : progressUnits != 0 || scavengerHistory;
        double remainder = nbt.getDouble("NutritionRemainder");
        nutritionRemainder = Double.isFinite(remainder) ? MathHelper.clamp(remainder, 0, Math.nextDown(1d)) : 0;
    }
    @Override public void writeToNbt(NbtCompound nbt) {
        nbt.putInt("ProgressUnits", progressUnits);
        nbt.putInt("Step", step); nbt.putBoolean("Scavenger", scavenger);
        nbt.putBoolean("Trained", trained);
        nbt.putBoolean("ScavengerHistory", scavengerHistory);
        nbt.putDouble("NutritionRemainder", nutritionRemainder);
    }
}
