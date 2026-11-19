package sscextras.client;

import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.player.PlayerEntity;
import sscextras.config.HudGaugeConfig;

/** Ordered bottom-right stack. Independent hidden rows collapse without stopping their sampling. */
public final class BodyGaugeList {
    public record Layout(float x, float y, float scale, int stride) { }
    private final Map<String, AbstractGauge> gauges = new LinkedHashMap<>();
    private final BodyMorphGauge.Source source = new BodyMorphGauge.Source();
    public BodyGaugeList() {
        for (String id : HudGaugeConfig.BODY_ROWS) gauges.put(id, switch (id) {
            case "diet" -> new DietGauge();
            case "quad" -> new QuadBarRenderer();
            default -> new BodyMorphGauge(id, source);
        });
    }
    public void reset() { gauges.values().forEach(AbstractGauge::reset); source.reset(); }
    /** Suppressed HUDs still observe anatomy changes without restarting its inactivity timer. */
    public void updateHidden(PlayerEntity player, float delta) {
        var config = HudGaugeConfig.list();
        if (!config.enabled()) { reset(); return; }
        for (var gauge : gauges.values()) {
            if (gauge instanceof BodyMorphGauge && config.rows().contains(gauge.id())) gauge.update(player, delta);
            else gauge.reset();
        }
    }
    public static Layout layout(int width, int height, int rows, HudGaugeConfig.ListOptions config) {
        int stride = AbstractGauge.DOUBLE_HEIGHT + config.spacing();
        int contentHeight = Math.max(1, rows * stride - config.spacing());
        // Clamp offsets as well as scale: a previous large-window setting cannot push the list off-screen.
        float scale = (float)Math.min(config.scale(), Math.min(Math.max(1, width - 4) / (double)AbstractGauge.DOUBLE_WIDTH,
                Math.max(1, height - 4) / (double)contentHeight));
        float right = Math.min(config.right(), Math.max(2, width - AbstractGauge.DOUBLE_WIDTH * scale - 2));
        float bottom = Math.min(config.bottom(), Math.max(2, height - contentHeight * scale - 2));
        return new Layout(width - right - AbstractGauge.DOUBLE_WIDTH * scale, height - bottom - contentHeight * scale, scale, stride);
    }
    /** Use the same native anchor as INT, reserving its cluster only when the two columns overlap. */
    public static Layout layoutForHud(int width, int height, int rows, HudGaugeConfig.ListOptions config) {
        var result = layout(width, height, rows, config);
        var nativeBar = IntelligenceBarRenderer.position(width, height);
        int nativeTop = nativeBar.barY() - AbstractGauge.BAR_Y - 2;
        if (result.x() < nativeBar.x() + AbstractGauge.WIDTH
                && result.x() + AbstractGauge.DOUBLE_WIDTH * result.scale() > nativeBar.x()
                && result.y() + (rows * result.stride() - config.spacing()) * result.scale() > nativeTop)
            return layout(width, Math.max(8, nativeTop), rows, config);
        return result;
    }
    public void render(DrawContext context, float delta) {
        var client = MinecraftClient.getInstance(); var config = HudGaugeConfig.list();
        if (client.player == null || !config.enabled()) { reset(); return; }
        if (!AbstractGauge.allowed(client)) { updateHidden(client.player, delta); return; }
        var visible = new ArrayList<AbstractGauge>();
        for (var entry : gauges.entrySet()) if (!config.rows().contains(entry.getKey())) entry.getValue().reset();
        for (String id : config.rows()) {
            var gauge = gauges.get(id);
            if (gauge != null && gauge.update(client.player, delta)) visible.add(gauge);
        }
        if (visible.isEmpty()) return;
        var layout = layoutForHud(context.getScaledWindowWidth(), context.getScaledWindowHeight(), visible.size(), config);
        var matrices = context.getMatrices(); matrices.push(); matrices.translate(layout.x(), layout.y(), 0);
        matrices.scale(layout.scale(), layout.scale(), 1);
        for (int i = 0; i < visible.size(); i++) visible.get(i).draw(context, 0, i * layout.stride());
        matrices.pop();
    }
}
