package sscextras.client;

import java.util.ArrayDeque;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;

/** Bounded, read-only delta feedback shared by native-style HUD gauges. */
public final class GaugeFeedback {
    private static final int LIFETIME = 24, MAX_VISIBLE = 48;
    private static final long IDLE_MILLIS = 60_000;
    private record Popup(Text text, int color, float born, float speed, int lane) { }
    private final ArrayDeque<Popup> popups = new ArrayDeque<>();
    private Text loss, gain;
    private final double pooledPointsPerPopup;
    private final int poolTicks;
    private int gainColor, lossColor;
    private PlayerEntity previous;
    private int previousUnits, previousTick, sequence;
    private long activityTime, lastChangeTime;
    private Object previousContext;
    private double previousDisplay;
    private boolean displayObserved, activityObserved;
    private long pendingLoss, pendingGain;
    private long lossRemainder, gainRemainder;
    private boolean lossStarted, gainStarted;
    private int lastLossTick, lastGainTick;
    private float nextLoss, nextGain, now;
    private int rateTick;
    private long rateUnits;
    private double rate;
    public GaugeFeedback(String key, String insertion) {
        this(key, insertion, 0);
    }
    /** Positive values show the first change, then pool each direction for up to ten seconds. */
    public GaugeFeedback(String key, String insertion, int pooledPointsPerPopup) {
        this(Text.translatable(key + "loss").styled(style -> style.withInsertion(insertion)),
                Text.translatable(key + "gain").styled(style -> style.withInsertion(insertion)),
                pooledPointsPerPopup, 200, 0x91edb5, 0xffa698);
    }
    public GaugeFeedback(Text loss, Text gain, double pooledPointsPerPopup, int poolTicks, int gainColor, int lossColor) {
        if (!Double.isFinite(pooledPointsPerPopup) || pooledPointsPerPopup < 0 || poolTicks <= 0)
            throw new IllegalArgumentException("Invalid popup pooling policy");
        this.pooledPointsPerPopup = pooledPointsPerPopup;
        this.loss = loss.copy(); this.gain = gain.copy(); this.poolTicks = poolTicks;
        this.gainColor = gainColor; this.lossColor = lossColor;
    }
    public void reset() {
        previous = null; previousContext = null; popups.clear();
        displayObserved = activityObserved = false;
        pendingLoss = pendingGain = lossRemainder = gainRemainder = 0; sequence = 0;
        lossStarted = gainStarted = false;
        lastLossTick = lastGainTick = 0;
        nextLoss = nextGain = 0;
        rate = 0; rateUnits = 0;
    }
    /** Semantic labels may change without losing the sampled value or relabeling visible popups.
     * Queued/remainder feedback for a changed direction is discarded before its new meaning begins. */
    public void presentation(Text loss, Text gain, int gainColor, int lossColor) {
        if (!this.loss.equals(loss) || this.lossColor != lossColor) {
            this.loss = loss.copy(); this.lossColor = lossColor;
            pendingLoss = lossRemainder = 0; lossStarted = false; nextLoss = 0;
        }
        if (!this.gain.equals(gain) || this.gainColor != gainColor) {
            this.gain = gain.copy(); this.gainColor = gainColor;
            pendingGain = gainRemainder = 0; gainStarted = false; nextGain = 0;
        }
    }
    public void update(PlayerEntity player, int units, int unitsPerPoint, float delta) {
        update(player, units, unitsPerPoint, delta, player.age * 50L);
    }
    /** Supply monotonic milliseconds for elapsed-time hiding; popup/rate timing still follows player ticks. */
    public void update(PlayerEntity player, int units, int unitsPerPoint, float delta, long activityTime) {
        if (unitsPerPoint <= 0) throw new IllegalArgumentException("Units per point must be positive");
        now = player.age + delta;
        this.activityTime = activityTime;
        if (previous != player || player.age < previousTick) {
            reset(); lastChangeTime = activityTime; rateTick = player.age;
        }
        else if (units != previousUnits) {
            activityObserved = true;
            lastChangeTime = activityTime;
            boolean up = units > previousUnits;
            long changed = Math.abs((long)units - previousUnits);
            rateUnits += (long)units - previousUnits;
            long count;
            if (pooledPointsPerPopup > 0) {
                long threshold = Math.max(1, Math.round(unitsPerPoint * pooledPointsPerPopup));
                boolean fresh = !(up ? gainStarted : lossStarted)
                        || player.age - (up ? lastGainTick : lastLossTick) >= poolTicks;
                long pooled = changed + (fresh ? 0 : up ? gainRemainder : lossRemainder);
                count = pooled / threshold;
                long remainder = pooled % threshold;
                if (fresh && count == 0) {
                    count = 1;
                    remainder = 0; // This first small change already has its indicator.
                }
                if (up) { gainStarted = true; gainRemainder = remainder; }
                else { lossStarted = true; lossRemainder = remainder; }
                if (count > 0) {
                    if (up) lastGainTick = player.age;
                    else lastLossTick = player.age;
                }
            } else count = (changed + unitsPerPoint - 1) / unitsPerPoint;
            if (count > 0) {
                // Repeated small updates must obey the same spacing as a large queued change.
                // Each direction's first change is immediate; subsequent arrivals join its queue.
                if (up) {
                    if (pendingGain == 0 && now >= nextGain) { spawn(true, now, count - 1); count--; nextGain = now + spacing(count); }
                    pendingGain += count;
                } else {
                    if (pendingLoss == 0 && now >= nextLoss) { spawn(false, now, count - 1); count--; nextLoss = now + spacing(count); }
                    pendingLoss += count;
                }
            }
        }
        if (player.age - rateTick >= 20) {
            rate = rateUnits * 20d / unitsPerPoint / (player.age - rateTick);
            rateTick = player.age; rateUnits = 0;
        }
        previous = player; previousTick = player.age; previousUnits = units;
        popups.removeIf(popup -> (now - popup.born) * popup.speed >= LIFETIME);
        nextLoss = Math.max(nextLoss, now - 3 * spacing(pendingLoss));
        nextGain = Math.max(nextGain, now - 3 * spacing(pendingGain));
        for (int emitted = 0; emitted < 4 && pendingLoss > 0 && now >= nextLoss; emitted++) {
            spawn(false, nextLoss, pendingLoss); pendingLoss--; nextLoss += spacing(pendingLoss);
        }
        for (int emitted = 0; emitted < 4 && pendingGain > 0 && now >= nextGain; emitted++) {
            spawn(true, nextGain, pendingGain); pendingGain--; nextGain += spacing(pendingGain);
        }
    }
    /** Signed observed points per gameplay second, sampled in one-second windows. */
    public double rate() { return rate; }
    /** Call after update, even while idle-hidden, so real changes wake this gauge immediately. */
    public boolean visible(boolean autoHide, Object context, double displayedValue) {
        return visible(autoHide, context, displayedValue, false);
    }
    /** changesOnly keeps the initial observation silent; disabling auto-hide still forces visibility. */
    public boolean visible(boolean autoHide, Object context, double displayedValue, boolean changesOnly) {
        if (!java.util.Objects.equals(previousContext, context) || Double.compare(previousDisplay, displayedValue) != 0) {
            if (displayObserved) activityObserved = true;
            previousContext = context; previousDisplay = displayedValue; lastChangeTime = activityTime;
        }
        displayObserved = true;
        return !autoHide || (!changesOnly || activityObserved) && activityTime - lastChangeTime < IDLE_MILLIS;
    }
    /** Draw from the supplied popup origin, rising at most 18 GUI pixels. */
    public void render(DrawContext context, int x, int y) {
        render(context, x, y, 18);
    }
    /** Restrict drift to the preset's available space while retaining pooling and animation timing. */
    public void render(DrawContext context, int x, int y, int maxRise) {
        if (maxRise < 0) throw new IllegalArgumentException("Negative popup rise limit");
        var renderer = MinecraftClient.getInstance().textRenderer;
        float previousY = Float.POSITIVE_INFINITY;
        // Newest feedback gets priority; opposite directions and changing rise speeds must not collide.
        // Only draw readable lines that fit in the preset's drift area.
        for (var iterator = popups.descendingIterator(); iterator.hasNext();) {
            var popup = iterator.next();
            float age = (now - popup.born) * popup.speed;
            int alpha = Math.round(255 * Math.min(1, (LIFETIME - age) / 10));
            if (alpha < 5) continue;
            float offsetY = Math.min(-age * .75f, previousY - 8);
            if (offsetY < -maxRise) continue;
            previousY = offsetY;
            Text text = popup.text;
            float scale = Math.min(.75f, 25f / Math.max(1, renderer.getWidth(text)));
            context.getMatrices().push();
            context.getMatrices().translate(x + popup.lane, y + offsetY, 0);
            context.getMatrices().scale(scale, scale, 1);
            context.drawTextWithShadow(renderer, text, 0, 0, alpha << 24 | popup.color);
            context.getMatrices().pop();
        }
    }
    private static float spacing(long pending) { return pending <= 8 ? 8 : Math.max(.5f, 8f / (1 + pending / 8f)); }
    private void spawn(boolean gain, float time, long pending) {
        float speed = 8 / spacing(pending);
        if ((now - time) * speed >= LIFETIME) return;
        if (popups.size() == MAX_VISIBLE) popups.removeFirst();
        popups.addLast(new Popup(gain ? this.gain.copy() : loss.copy(), gain ? gainColor : lossColor, time, speed, sequence++ % 3));
    }
}
