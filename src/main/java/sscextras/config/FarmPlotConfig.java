package sscextras.config;

/** Prices for the community farm's optional land and seed purchases. */
public final class FarmPlotConfig {
    private static int firstPlot = 32, plotStep = 16, seeds = 1;
    private FarmPlotConfig() { }
    static void load(CommentedProperties config) {
        firstPlot = price(config, "farmFirstPlotEmeralds", 32, "Price of the first additional farm plot.");
        plotStep = price(config, "farmPlotPriceStep", 16, "Extra emeralds for each subsequent plot purchase.");
        seeds = price(config, "farmSeedBundleEmeralds", 1, "Emerald price for 32 wheat seeds, carrots or potatoes.");
    }
    private static int price(CommentedProperties config, String key, int fallback, String description) {
        config.define(key, Integer.toString(fallback), description + " (0 to 1000000; default " + fallback + ").");
        return (int)Math.round(SscExtrasConfig.readRange(config, key, fallback, 0, 1000000));
    }
    public static int plot(int purchased) { return (int)Math.min(Integer.MAX_VALUE, (long)firstPlot + (long)plotStep * Math.max(0, purchased)); }
    public static int seeds() { return seeds; }
}
