package sscextras;

import java.util.*;

/** Local presentation settings only; safe to load on a dedicated server. */
public final class HudGaugeConfig {
    public static final List<String> BODY_ROWS = List.of("head", "neck", "arms", "hands", "nails", "pads", "legs", "feet", "quad");
    public record Palette(int full, int empty, int label, int gain, int loss) { }
    public record Options(boolean enabled, boolean autoHide, String gainText, String lossText,
                          double popupThreshold, int poolTicks, boolean rateOutline, double rateFullScale,
                          Palette palette) { }
    public record ListOptions(boolean enabled, List<String> rows, int right, int bottom, double scale, int spacing) {
        public ListOptions { rows = List.copyOf(rows); }
    }
    private static final Palette DEFAULT_COLORS = new Palette(0xffffff, 0xffffff, 0xdfb5eb, 0x91edb5, 0xffa698);
    private static Map<String, Options> gauges = defaults();
    private static ListOptions list = new ListOptions(true, BODY_ROWS, 8, 8, 1, 5);
    private HudGaugeConfig() { }
    public static Options gauge(String id) { var value = gauges.get(id); return value == null ? defaultOptions(id) : value; }
    public static ListOptions list() { return list; }
    private static Map<String, Options> defaults() {
        var result = new LinkedHashMap<String, Options>();
        result.put("int", defaultOptions("int")); BODY_ROWS.forEach(id -> result.put(id, defaultOptions(id)));
        return Map.copyOf(result);
    }
    private static Options defaultOptions(String id) {
        return new Options(true, true, "", "", id.equals("int") ? 5 : id.equals("quad") ? 0 : 1,
                200, false, 5, id.equals("int") ? new Palette(0xffffff, 0xffffff, 0xf0dce8, 0x91edb5, 0xffa698) : DEFAULT_COLORS);
    }
    static boolean load(Properties properties) {
        var values = new LinkedHashMap<String, String>();
        values.put("bodyHudEnabled", "true"); values.put("bodyHudRows", String.join(",", BODY_ROWS));
        values.put("bodyHudRight", "8"); values.put("bodyHudBottom", "8");
        values.put("bodyHudScale", "1"); values.put("bodyHudSpacing", "5");
        values.put("bodyHudAutoHide", "true");
        for (var entry : defaults().entrySet()) {
            String prefix = "gauge." + entry.getKey() + "."; var option = entry.getValue();
            values.put(prefix + "enabled", "true");
            values.put(prefix + "gainText", ""); values.put(prefix + "lossText", "");
            values.put(prefix + "popupThreshold", Double.toString(option.popupThreshold()));
            values.put(prefix + "poolSeconds", "10"); values.put(prefix + "rateOutline", "false");
            values.put(prefix + "rateFullScale", "5");
            values.put(prefix + "fillColor", "FFFFFF"); values.put(prefix + "emptyColor", "FFFFFF");
            values.put(prefix + "labelColor", String.format("%06X", option.palette().label()));
            values.put(prefix + "gainColor", "91EDB5"); values.put(prefix + "lossColor", "FFA698");
        }
        boolean changed = false;
        for (var entry : values.entrySet()) changed |= properties.putIfAbsent(entry.getKey(), entry.getValue()) == null;
        var rows = new LinkedHashSet<String>();
        for (String raw : properties.getProperty("bodyHudRows").split(",")) {
            String id = raw.trim().toLowerCase(Locale.ROOT);
            if (BODY_ROWS.contains(id)) rows.add(id);
            else if (!id.isEmpty()) org.slf4j.LoggerFactory.getLogger("ssc-extras").warn("Unknown bodyHudRows entry: {}", raw);
        }
        list = new ListOptions(SscExtrasConfig.readBoolean(properties, "bodyHudEnabled", true), List.copyOf(rows),
                (int)SscExtrasConfig.readRange(properties, "bodyHudRight", 8, 0, 8192),
                (int)SscExtrasConfig.readRange(properties, "bodyHudBottom", 8, 0, 8192),
                SscExtrasConfig.readRange(properties, "bodyHudScale", 1, .25, 4),
                (int)SscExtrasConfig.readRange(properties, "bodyHudSpacing", 5, 2, 80));
        var loaded = new LinkedHashMap<String, Options>();
        for (var entry : defaults().entrySet()) {
            String id = entry.getKey(), prefix = "gauge." + id + "."; var option = entry.getValue();
            String autoHide = id.equals("int") ? "intHudAutoHide" : id.equals("quad") ? "quadHudAutoHide" : "bodyHudAutoHide";
            loaded.put(id, new Options(SscExtrasConfig.readBoolean(properties, prefix + "enabled", true),
                    SscExtrasConfig.readBoolean(properties, autoHide, true), properties.getProperty(prefix + "gainText"),
                    properties.getProperty(prefix + "lossText"),
                    SscExtrasConfig.readRange(properties, prefix + "popupThreshold", option.popupThreshold(), 0, 1000000),
                    (int)Math.round(20 * SscExtrasConfig.readRange(properties, prefix + "poolSeconds", 10, .05, 86400)),
                    SscExtrasConfig.readBoolean(properties, prefix + "rateOutline", false),
                    SscExtrasConfig.readRange(properties, prefix + "rateFullScale", 5, .001, 1000000),
                    new Palette(color(properties, prefix + "fillColor", option.palette().full()),
                            color(properties, prefix + "emptyColor", option.palette().empty()),
                            color(properties, prefix + "labelColor", option.palette().label()),
                            color(properties, prefix + "gainColor", option.palette().gain()),
                            color(properties, prefix + "lossColor", option.palette().loss()))));
        }
        gauges = Map.copyOf(loaded);
        return changed;
    }
    private static int color(Properties properties, String key, int fallback) {
        String raw = properties.getProperty(key).trim().replaceFirst("^#", "");
        if (raw.matches("[0-9a-fA-F]{6}")) return Integer.parseInt(raw, 16);
        org.slf4j.LoggerFactory.getLogger("ssc-extras").warn("Invalid {}: expected six RGB hex digits; using default", key);
        return fallback;
    }
}
