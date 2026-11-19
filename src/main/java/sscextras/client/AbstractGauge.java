package sscextras.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Arrays;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import sscextras.config.HudGaugeConfig;

/** Read-only gauge lifecycle, tier calculation, native textures, presets and feedback. */
public abstract class AbstractGauge {
    public static final int WIDTH = 80, DOUBLE_WIDTH = 120, HEIGHT = 37, BAR_Y = 32;
    public static final int DOUBLE_HEIGHT = 28, DOUBLE_BAR_Y = 23;
    private static final int DOUBLE_ICON_SIZE = 10;
    public enum Mode { FILLING, DEPLETING }
    public enum Preset { LEFT_ICON_RIGHT_TEXT, DOUBLE_ICON_CENTER_TEXT }
    public record Level(int index, double capacity, double fraction) { }
    /** Capacities are consecutive level sizes, not cumulative thresholds. */
    public static final class Levels {
        private final double[] capacities;
        public Levels(double... capacities) {
            if (capacities.length == 0 || Arrays.stream(capacities).anyMatch(v -> !Double.isFinite(v) || v <= 0)
                    || !Double.isFinite(Arrays.stream(capacities).sum())) throw new IllegalArgumentException("Invalid gauge capacities");
            this.capacities = capacities.clone();
        }
        public Level at(double value, Mode mode) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite gauge value");
            double remaining = Math.max(0, value);
            for (int i = 0; i < capacities.length; i++) {
                double capacity = capacities[i];
                // A depleting tier stays full at its exact boundary; a filling tier advances.
                if (remaining < capacity || mode == Mode.DEPLETING && remaining == capacity || i == capacities.length - 1)
                    return new Level(i, capacity, Math.min(1, remaining / capacity));
                remaining -= capacity;
            }
            throw new AssertionError();
        }
    }
    @FunctionalInterface public interface Icon {
        void draw(DrawContext context, int x, int y, int size);
        static Icon texture(Identifier texture, int u, int v, int size, int width, int height) {
            return texture(texture, u, v, size, size, width, height);
        }
        /** Fit a rectangular atlas region inside the requested square without stretching the artwork. */
        static Icon texture(Identifier texture, int u, int v, int sourceWidth, int sourceHeight, int width, int height) {
            if (u < 0 || v < 0 || sourceWidth <= 0 || sourceHeight <= 0
                    || (long)u + sourceWidth > width || (long)v + sourceHeight > height)
                throw new IllegalArgumentException("Invalid gauge atlas region");
            return (context, x, y, rendered) -> {
                if (rendered <= 0) return;
                float scale = rendered / (float)Math.max(sourceWidth, sourceHeight);
                int drawnWidth = Math.max(1, Math.round(sourceWidth * scale));
                int drawnHeight = Math.max(1, Math.round(sourceHeight * scale));
                context.drawTexture(texture, x + (rendered - drawnWidth) / 2, y + (rendered - drawnHeight) / 2,
                        drawnWidth, drawnHeight, u, v, sourceWidth, sourceHeight, width, height);
            };
        }
    }
    /** display is in points; raw units drive feedback independently of effective caps. */
    public record Sample(double display, int rawUnits, int unitsPerPoint, Object context, boolean locked,
                         Icon leftIcon, Icon rightIcon, Text label, Text leftLabel, Text rightLabel) { }
    private record BarRegion(int u,int v) { }
    private static final Identifier BAR = texture("instinct_bar");
    private static final BarRegion FULL = new BarRegion(80,5), EMPTY = new BarRegion(0,5), LOCK = new BarRegion(0,35);
    private final String id, textPrefix, insertion;
    private final Mode mode;
    private final Preset preset;
    private final Levels levels;
    private GaugeFeedback feedback;
    private HudGaugeConfig.Options options;
    private Sample sample;
    protected AbstractGauge(String id, String textPrefix, String insertion, Mode mode, Preset preset, double... capacities) {
        this.id = id; this.textPrefix = textPrefix; this.insertion = insertion;
        this.mode = mode; this.preset = preset; this.levels = new Levels(capacities);
    }
    public final String id() { return id; }
    /** Return null when this feature cannot be displayed for the current body/rules. Never mutate gameplay. */
    protected abstract Sample sample(PlayerEntity player);
    /** Override to supply an integration's own immutable colors and feedback policy. */
    protected HudGaugeConfig.Options settings() { return HudGaugeConfig.gauge(id); }
    /** Called after sampling and before delta tracking for state-dependent semantic labels/colors. */
    protected void prepareFeedback(GaugeFeedback feedback, HudGaugeConfig.Options options) { }
    protected boolean autoHide() { return options.autoHide(); }
    /** Keep the initial sample silent when auto-hide is enabled. */
    protected boolean changesOnly() { return false; }
    /** Idle clock in milliseconds; consumers may use elapsed time independently of player ticks. */
    protected long activityTime(PlayerEntity player) { return player.age * 50L; }
    /** Optional fixed positions/selector for an ordered continuum; no gameplay state belongs here. */
    protected void drawBarMarkers(DrawContext context, int x, int y, int width, double fraction) { }
    /** Normalized start of the filled interval: 0 for ordinary gauges, .5 for a centered continuum. */
    protected double fillOrigin() { return 0; }
    protected int centerLabelWidth() { return 26; }
    /** Override only the filled pixels for a semantic palette; the base owns geometry and empty/lock art. */
    protected void drawFill(DrawContext context, int x, int y, int offset, int width, int totalWidth, int tint) {
        tinted(context, FULL, x, y, offset, width, totalWidth, tint);
    }
    public final void reset() { if (feedback != null) feedback.reset(); sample = null; }
    public static boolean allowed(MinecraftClient client) {
        return client.player != null && !client.options.hudHidden && client.interactionManager != null
                && client.interactionManager.hasStatusBars()
                && !FormUtils.getPlayerForm(client.player).equals(RegPlayerForms.ORIGINAL_BEFORE_ENABLE);
    }
    /** Call even while idle-hidden. A disabled or unsupported gauge establishes a new baseline. */
    public final boolean update(PlayerEntity player, float delta) {
        var nextOptions = settings();
        if (feedback == null || !sameFeedback(options, nextOptions)) {
            options = nextOptions;
            feedback = new GaugeFeedback(text(options.lossText(), "loss"), text(options.gainText(), "gain"),
                    options.popupThreshold(), options.poolTicks(), options.palette().gain(), options.palette().loss());
        }
        options = nextOptions;
        if (!options.enabled()) { reset(); return false; }
        sample = sample(player);
        if (sample == null) { reset(); return false; }
        prepareFeedback(feedback, options);
        feedback.update(player, sample.rawUnits(), sample.unitsPerPoint(), delta, activityTime(player));
        return feedback.visible(autoHide(), sample.context(), sample.display(), changesOnly());
    }
    private static boolean sameFeedback(HudGaugeConfig.Options first, HudGaugeConfig.Options second) {
        return first.gainText().equals(second.gainText()) && first.lossText().equals(second.lossText())
                && first.popupThreshold() == second.popupThreshold() && first.poolTicks() == second.poolTicks()
                && first.palette().gain() == second.palette().gain() && first.palette().loss() == second.palette().loss();
    }
    private Text text(String override, String suffix) {
        return (override.isEmpty() ? Text.translatable(textPrefix + suffix) : Text.literal(override))
                .styled(style -> style.withInsertion(insertion));
    }
    /** x/y is the gauge's top-left; callers may scale the whole preset as one unit. */
    public final void draw(DrawContext context, int x, int y) {
        if (sample == null) return;
        int barY = y + (preset == Preset.DOUBLE_ICON_CENTER_TEXT ? DOUBLE_BAR_Y : BAR_Y);
        int width = preset == Preset.DOUBLE_ICON_CENTER_TEXT ? DOUBLE_WIDTH : WIDTH;
        var palette = options.palette();
        double fraction = levels.at(sample.display(), mode).fraction();
        int filled = Math.max(0, Math.min(width, mode == Mode.DEPLETING
                ? (int)Math.ceil(width * fraction) : (int)(width * fraction)));
        int origin = Math.max(0, Math.min(width, (int)Math.round(width * fillOrigin())));
        int fillStart = Math.min(origin, filled), fillWidth = Math.abs(filled - origin);
        tinted(context, EMPTY, x, barY, width, width, palette.empty());
        if (fillWidth > 0) drawFill(context, x, barY, fillStart, fillWidth, width, palette.full());
        if (options.rateOutline() && feedback.rate() != 0) {
            int length = Math.max(1, (int)Math.round(width * Math.min(1, Math.abs(feedback.rate()) / options.rateFullScale())));
            int color = 0xff000000 | (feedback.rate() > 0 ? palette.gain() : palette.loss());
            int start = feedback.rate() > 0 ? x : x + width - length;
            context.fill(start, barY - 1, start + length, barY, color);
            context.fill(start, barY + 5, start + length, barY + 6, color);
        }
        if (sample.locked()) tinted(context, LOCK, x, barY, width, width, 0xffffff);
        drawBarMarkers(context, x, barY, width, fraction);
        RenderSystem.enableBlend();
        int iconSize = preset == Preset.LEFT_ICON_RIGHT_TEXT ? 24 : DOUBLE_ICON_SIZE;
        int iconY = barY - (preset == Preset.LEFT_ICON_RIGHT_TEXT ? 27 : iconSize + 11);
        if (sample.leftIcon() != null) sample.leftIcon().draw(context, x, iconY, iconSize);
        if (sample.rightIcon() != null) sample.rightIcon().draw(context, x + width - iconSize, iconY, iconSize);
        RenderSystem.disableBlend();
        if (preset == Preset.LEFT_ICON_RIGHT_TEXT) {
            label(context, sample.label(), x + 25, barY - 19, 26, .75f, false, palette.label());
            feedback.render(context, x + 53, barY - 9);
        } else {
            label(context, sample.leftLabel(), x, barY - 9, 44, .65f, false, palette.label());
            label(context, sample.rightLabel(), x + width, barY - 9, 44, .65f, true, palette.label());
            int centerWidth = centerLabelWidth();
            int centerDrawn = sample.label() == null ? 0 : Math.min(centerWidth,
                    Math.round(MinecraftClient.getInstance().textRenderer.getWidth(sample.label()) * .65f));
            label(context, sample.label(), x + (width - centerDrawn) / 2, y + 1, centerWidth, .65f, false, palette.label());
            feedback.render(context, x + (width - 27) / 2, barY - 7, sample.label() == null ? 16 : 8);
        }
    }
    private static void tinted(DrawContext context, BarRegion region, int x, int y, int width, int totalWidth, int color) {
        tinted(context, region, x, y, 0, width, totalWidth, color);
    }
    private static void tinted(DrawContext context, BarRegion region, int x, int y, int offset, int width, int totalWidth, int color) {
        context.setShaderColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        int from = Math.round(WIDTH * offset / (float)totalWidth);
        int to = Math.round(WIDTH * (offset + width) / (float)totalWidth);
        context.drawTexture(BAR, x + offset, y, width, 5, region.u() + from, region.v(), to - from, 5, 160, 40);
        context.setShaderColor(1, 1, 1, 1);
    }
    private void label(DrawContext context, Text text, int x, int y, int width, float maxScale, boolean right, int color) {
        if (text == null) return;
        text = text.copy().styled(style -> style.withInsertion(insertion));
        var renderer = MinecraftClient.getInstance().textRenderer;
        float scale = Math.min(maxScale, width / (float)Math.max(1, renderer.getWidth(text)));
        var matrices = context.getMatrices(); matrices.push(); matrices.translate(x, y, 0); matrices.scale(scale, scale, 1);
        context.drawTextWithShadow(renderer, text, right ? -renderer.getWidth(text) : 0, 0, 0xff000000 | color); matrices.pop();
    }
    private static Identifier texture(String name) { return new Identifier("shape-shifter-curse", "textures/gui/" + name + ".png"); }
}
