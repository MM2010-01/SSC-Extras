package sscextras;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.PlayerFormBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sscextras.rituals.RitualService;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.HashSet;
import java.util.Set;

public final class SscExtrasConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("ssc-extras");
    private static final Map<String, Float> LOOT_DEFAULTS = new LinkedHashMap<>();
    private static final Map<String, Float> lootChances = new LinkedHashMap<>();
    private static float instinctPerHit = 10.0f;
    private static float instinctPerPotion = 200.0f / 3.0f;
    private static float petrificationIIIMovementBreakChance = .01f;
    private static double instinctPerIntLoss = 10, permanentFormIntLoss = 0.05;
    private static Map<Identifier, Double> instinctPerIntLossOverrides = Map.of(
            new Identifier("ssc-extras", "earthen_drake"), 2.5);
    private static int permanentFormIntIntervalTicks = 200;
    private static boolean intHudAutoHide = true, quadHudAutoHide = true;
    private static Set<Identifier> permanentFormProgressionExceptions = Set.of();
    private static Set<String> clawGrowthWhitelist = Set.of(), pawpadGrowthWhitelist = Set.of();
    private static RitualService soulbindingService = new RitualService(RitualService.DEFAULT_TICKS);
    private static RitualService guardianAwakeningService = new RitualService(RitualService.DEFAULT_TICKS);

    static {
        LOOT_DEFAULTS.put("cursedCollarLootChance", 1.0f / 15.0f);
        LOOT_DEFAULTS.put("cursedTrainerLootChance", 1.0f / 30.0f);
        LOOT_DEFAULTS.put("drakeCursePotionLootChance", 0.25f);
        LOOT_DEFAULTS.put("stableReinsLootChance", 1.0f);
        LOOT_DEFAULTS.put("stableSaddleLootChance", 1.0f);
        LOOT_DEFAULTS.put("stableBeastizationCatalystLootChance", 0.25f);
        LOOT_DEFAULTS.put("stableDrakeReinsDropChance", 0.085f);
        LOOT_DEFAULTS.put("stableDrakeSaddleDropChance", 0.085f);
        lootChances.putAll(LOOT_DEFAULTS);
    }

    private SscExtrasConfig() { }

    public static void load() {
        load(FabricLoader.getInstance().getConfigDir().resolve("ssc-extras.properties"));
    }

    static void load(Path file) {
        var config = new CommentedProperties();
        boolean readable = true;
        try {
            if (Files.exists(file)) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    config.load(reader);
                }
            }
        } catch (IOException | IllegalArgumentException exception) {
            LOGGER.warn("Could not load SSC Extras config; using defaults", exception);
            config.clear();
            readable = false;
        }
        config.define("instinctPerHit", "10.0", "Instinct gained per successful hit (greater than 0, at most 100; default 10).");
        config.define("instinctPerPotion", Float.toString(200.0f / 3.0f), "Instinct gained per matching potion before stage cost multipliers (greater than 0, at most 100).");
        config.define("permanentFormProgressionExceptions", "", "Extra stage 2 form IDs allowed without Echo Catalyst when UnlockedPermanentFormProgressionForOtherForms is false; comma-separated, empty by default.");
        config.define("clawGrowthWhitelist", "", "Additional claw-growth form IDs, comma-separated (namespace:form_id). Built-in defaults always apply and are not listed here. Empty adds none; no compatibility or registry check.");
        config.define("pawpadGrowthWhitelist", "", "Additional pawpad-growth form IDs, comma-separated (namespace:form_id). Built-in defaults always apply and are not listed here. Empty adds none; no compatibility or registry check.");
        clawGrowthWhitelist = readAdditionalForms(config, "clawGrowthWhitelist");
        pawpadGrowthWhitelist = readAdditionalForms(config, "pawpadGrowthWhitelist");
        config.define("PetrificationIIIMovementBreakChance", "0.01", "Chance per fresh movement input to escape Petrification III into I (0 to 1; default 0.01 = 1%).");
        petrificationIIIMovementBreakChance = readValue(config, "PetrificationIIIMovementBreakChance", .01f, true);
        config.define("instinctPerIntLoss", "10", "Actual instinct gained per 1 INT lost (0.01 to 1000000); requires InstinctGainINTDrain and EnableINTSystem.");
        config.define("instinctPerIntLossOverrides", "ssc-extras:earthen_drake=2.5", "Comma-separated namespace:form_or_group_id=ratio (0.01 to 1000000). Exact form overrides group, then instinctPerIntLoss. Empty disables overrides.");
        config.define("permanentFormIntLoss", "0.05", "INT lost each permanent-form interval (0 to 400); requires PermanentFormINTDrain and EnableINTSystem.");
        config.define("permanentFormIntIntervalSeconds", "10", "Seconds between permanent-form INT losses (0.05 to 86400; default 10).");
        config.define("soulbindingServiceDays", "10", "Minecraft service days required for Soulbinding (0.01 to " + RitualService.MAX_DAYS + "; decimals allowed). Server setting; reminders at 50% and 80%.");
        config.define("guardianAwakeningServiceDays", "10", "Minecraft service days required for Guardian's Awakening (0.01 to " + RitualService.MAX_DAYS + "; decimals allowed). Server setting; reminders at 50% and 80%.");
        config.define("intHudAutoHide", "true", "Hide the client INT gauge after 60 seconds without changes (true/false; default true).");
        config.define("quadHudAutoHide", "true", "Hide the client QUAD gauge after 60 seconds without changes (true/false; default true).");
        soulbindingService = readService(config, "soulbindingServiceDays");
        guardianAwakeningService = readService(config, "guardianAwakeningServiceDays");
        intHudAutoHide = readBoolean(config, "intHudAutoHide", true);
        quadHudAutoHide = readBoolean(config, "quadHudAutoHide", true);
        instinctPerIntLoss = readRange(config, "instinctPerIntLoss", 10, 0.01, 1000000);
        var ratios = new LinkedHashMap<Identifier, Double>();
        for (String entry : config.getProperty("instinctPerIntLossOverrides").split(",")) {
            if (entry.isBlank()) continue;
            String[] parts = entry.split("=", -1);
            String key = parts[0].trim();
            Identifier id = Identifier.tryParse(key);
            if (parts.length != 2 || id == null || !key.contains(":")) {
                LOGGER.warn("Invalid instinctPerIntLossOverrides entry: {}; expected namespace:form_or_group_id=ratio", entry);
                continue;
            }
            ratios.put(id, readRange("instinctPerIntLossOverrides " + key, parts[1].trim(),
                    instinctPerIntLoss, 0.01, 1000000));
        }
        instinctPerIntLossOverrides = Map.copyOf(ratios);
        permanentFormIntLoss = readRange(config, "permanentFormIntLoss", 0.05, 0, 400);
        permanentFormIntIntervalTicks = (int)Math.round(20 * readRange(config, "permanentFormIntIntervalSeconds", 10, 0.05, 86400));
        for (var entry : LOOT_DEFAULTS.entrySet()) {
            config.define(entry.getKey(), Float.toString(entry.getValue()), lootDescription(entry.getKey())
                    + " Chance from 0 to 1 (0 disables, 1 guarantees; 0.25 = 25%).");
            lootChances.put(entry.getKey(), readValue(config, entry.getKey(), entry.getValue(), true));
        }
        HudGaugeConfig.load(config);
        instinctPerHit = readValue(config, "instinctPerHit", 10.0f, false);
        instinctPerPotion = readValue(config, "instinctPerPotion", 200.0f / 3.0f, false);
        var exceptions = new HashSet<Identifier>();
        for (String entry : config.getProperty("permanentFormProgressionExceptions").split(",")) {
            String value = entry.trim();
            if (value.isEmpty()) continue;
            Identifier id = Identifier.tryParse(value);
            if (id != null && value.contains(":")) exceptions.add(id);
            else LOGGER.warn("Invalid permanentFormProgressionExceptions entry: {}; expected namespace:stage_2_form_id", value);
        }
        permanentFormProgressionExceptions = Set.copyOf(exceptions);
        if (readable) {
            try { config.saveIfChanged(file); }
            catch (IOException exception) { LOGGER.warn("Could not save SSC Extras config", exception); }
        }
    }

    private static Set<String> readAdditionalForms(Properties config, String key) {
        var forms = new HashSet<String>();
        for (String entry : config.getProperty(key).split(",")) {
            String value = entry.trim();
            if (!value.isEmpty()) forms.add(value);
        }
        return Set.copyOf(forms);
    }

    private static String lootDescription(String key) {
        return switch (key) {
            case "cursedCollarLootChance" -> "Cursed collar in an eligible dungeon chest.";
            case "cursedTrainerLootChance" -> "Cursed trainer set in an eligible dungeon chest.";
            case "drakeCursePotionLootChance" -> "Drake Curse potion in a pillager outpost chest.";
            case "stableReinsLootChance" -> "Reins in a stable chest; rolled independently of saddles.";
            case "stableSaddleLootChance" -> "Saddle in a stable chest; rolled independently of reins.";
            case "stableBeastizationCatalystLootChance" -> "Beastization Catalyst in a stable chest.";
            case "stableDrakeReinsDropChance" -> "Natural drake reins drop; +0.01 per Looting level unless disabled. Player-supplied gear always drops.";
            case "stableDrakeSaddleDropChance" -> "Natural drake saddle drop; +0.01 per Looting level unless disabled. Player-supplied gear always drops.";
            default -> throw new IllegalArgumentException("Missing loot setting description: " + key);
        };
    }

    private static float readValue(Properties config, String key, float fallback, boolean chance) {
        try {
            float value = Float.parseFloat(config.getProperty(key));
            if (Float.isFinite(value) && (chance ? value >= 0 && value <= 1 : value > 0 && value <= 100)) return value;
        } catch (NumberFormatException ignored) { }
        LOGGER.warn("Invalid {}: expected {}; using {}", key,
                chance ? "a number from 0 to 1" : "a number greater than 0 and at most 100", fallback);
        return fallback;
    }
    private static RitualService readService(Properties config, String key) {
        return new RitualService((int)Math.round(RitualService.DAY_TICKS * readRange(config, key, 10, 0.01, RitualService.MAX_DAYS)));
    }
    static double readRange(Properties config, String key, double fallback, double min, double max) {
        return readRange(key, config.getProperty(key), fallback, min, max);
    }

    private static double readRange(String key, String raw, double fallback, double min, double max) {
        try {
            double value = Double.parseDouble(raw);
            if (Double.isFinite(value) && value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) { }
        LOGGER.warn("Invalid {}: expected {} to {}; using {}", key, min, max, fallback);
        return fallback;
    }

    static boolean readBoolean(Properties config, String key, boolean fallback) {
        String value = config.getProperty(key).trim();
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        LOGGER.warn("Invalid {}: expected true or false; using {}", key, fallback);
        return fallback;
    }

    public static float lootChance(String key) {
        Float chance = lootChances.get(key);
        if (chance == null) throw new IllegalArgumentException("Unknown SSC Extras loot chance: " + key);
        return chance;
    }

    public static float instinctPerHit() { return instinctPerHit; }
    public static RitualService soulbindingService() { return soulbindingService; }
    public static RitualService guardianAwakeningService() { return guardianAwakeningService; }
    public static float instinctPerPotion() { return instinctPerPotion; }
    public static float petrificationIIIMovementBreakChance() { return petrificationIIIMovementBreakChance; }
    public static double instinctPerIntLoss() { return instinctPerIntLoss; }
    /** Exact stage override, then native form group override, then the global ratio. */
    public static double instinctPerIntLoss(PlayerFormBase form) {
        if (form == null) return instinctPerIntLoss;
        Double exact = instinctPerIntLossOverrides.get(form.FormID);
        if (exact != null) return exact;
        return form.getGroup() == null ? instinctPerIntLoss
                : instinctPerIntLossOverrides.getOrDefault(form.getGroup().GroupID, instinctPerIntLoss);
    }
    public static double permanentFormIntLoss() { return permanentFormIntLoss; }
    public static int permanentFormIntIntervalTicks() { return permanentFormIntIntervalTicks; }
    public static boolean intHudAutoHide() { return intHudAutoHide; }
    public static boolean quadHudAutoHide() { return quadHudAutoHide; }
    public static Set<String> clawGrowthWhitelist() { return clawGrowthWhitelist; }
    public static Set<String> pawpadGrowthWhitelist() { return pawpadGrowthWhitelist; }
    public static Set<Identifier> permanentFormProgressionExceptions() { return permanentFormProgressionExceptions; }
}
