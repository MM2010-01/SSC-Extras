package sscextras.config;

import java.util.*;

/** Local presentation settings only; safe to load on a dedicated server. */
public final class HudGaugeConfig {
    public static final List<String> BODY_ROWS = List.of("diet", "head", "neck", "arms", "hands", "nails", "pads", "legs", "feet", "tail", "quad");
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
        return Collections.unmodifiableMap(result);
    }
    private static Options defaultOptions(String id) {
        return new Options(true, true, "", "", id.equals("int") ? 5 : id.equals("quad") ? 0 : 1,
                200, false, 5, id.equals("int") ? new Palette(0xffffff, 0xffffff, 0xf0dce8, 0x91edb5, 0xffa698) : DEFAULT_COLORS);
    }
    static void load(CommentedProperties properties) {
        properties.define("bodyHudEnabled", "true", "Show the client body-morph gauge list (default true).");
        properties.define("bodyHudRows", String.join(",", BODY_ROWS), "Client body rows in top-to-bottom order, default: diet,head,neck,arms,hands,nails,pads,legs,feet,tail,quad.");
        // Upgrade only the two historical defaults. Explicit custom row lists remain user-owned.
        if (Set.of("head,neck,arms,hands,nails,pads,legs,feet,quad", "diet,head,neck,arms,hands,nails,pads,legs,feet,quad")
                .contains(properties.getProperty("bodyHudRows")))
            properties.setProperty("bodyHudRows", String.join(",", BODY_ROWS));
        properties.define("bodyHudRight", "8", "Client body list right margin in GUI pixels (0 to 8192; default 8).");
        properties.define("bodyHudBottom", "8", "Client body list bottom margin in GUI pixels (0 to 8192; default 8).");
        properties.define("bodyHudScale", "1", "Client body list scale (0.25 to 4; default 1).");
        properties.define("bodyHudSpacing", "5", "Client body list gap between rows in GUI pixels (2 to 80; default 5).");
        properties.define("bodyHudAutoHide", "true", "Hide client anatomy gauges after 60 seconds without changes (default true).");
        for (var entry : defaults().entrySet()) {
            String prefix = "gauge." + entry.getKey() + "."; var option = entry.getValue();
            String label = "Client " + entry.getKey() + " gauge: ";
            // English examples only; empty settings still use the client's selected language.
            String popupLabel = switch (entry.getKey()) {
                case "diet" -> "DIET";
                case "int" -> " INT";
                case "head" -> "MUZZLE";
                case "neck" -> "ANIMAL";
                case "arms", "legs" -> "DIGI";
                case "hands", "feet" -> "PAW";
                case "nails" -> "Claws";
                case "pads" -> "PAD";
                case "tail" -> "TAIL";
                case "quad" -> "QUAD";
                default -> throw new IllegalArgumentException("Missing gauge popup description: " + entry.getKey());
            };
            String labelColor = String.format("%06X", option.palette().label());
            properties.define(prefix + "enabled", "true", label + "show this row when eligible (default true).");
            properties.define(prefix + "gainText", "", label + "custom gain popup text; empty uses the localized default \"+" + popupLabel + "\".");
            properties.define(prefix + "lossText", "", label + "custom loss popup text; empty uses the localized default \"-" + popupLabel + "\".");
            properties.define(prefix + "popupThreshold", Double.toString(option.popupThreshold()), label + "points pooled per popup text (0 to 1000000).");
            properties.define(prefix + "poolSeconds", "10", label + "popup pooling window in seconds (0.05 to 86400; default 10).");
            properties.define(prefix + "rateOutline", "false", label + "show gain/depletion rate on the edges (default false).");
            properties.define(prefix + "rateFullScale", "5", label + "points per second for a full-length rate line (0.001 to 1000000; default 5).");
            properties.define(prefix + "fillColor", "FFFFFF", label + "filled bar RGB tint (default FFFFFF).");
            properties.define(prefix + "emptyColor", "FFFFFF", label + "empty bar RGB tint (default FFFFFF).");
            properties.define(prefix + "labelColor", labelColor, label + "label RGB color (default " + labelColor + ").");
            properties.define(prefix + "gainColor", "91EDB5", label + "gain popup/rate RGB color (default 91EDB5).");
            properties.define(prefix + "lossColor", "FFA698", label + "loss popup/rate RGB color (default FFA698).");
        }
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
    }
    private static int color(Properties properties, String key, int fallback) {
        String raw = properties.getProperty(key).trim().replaceFirst("^#", "");
        if (raw.matches("[0-9a-fA-F]{6}")) return Integer.parseInt(raw, 16);
        org.slf4j.LoggerFactory.getLogger("ssc-extras").warn("Invalid {}: expected six RGB hex digits; using default", key);
        return fallback;
    }
}
