package sscextras.config;

/** Farm economy and progression policy, loaded with the existing server properties. */
public final class FarmWorkConfig {
    private static int producePerEmerald = 32, electricity = 10, offences = 3, workDays = 10;
    private static int freedom = 500, blinding = 200, command = 200;
    private FarmWorkConfig() { }
    static void load(CommentedProperties config) {
        producePerEmerald = value(config, "farmProducePerEmerald", 32, 1, "Wheat or beetroot per emerald. Three carrots or potatoes have the value of one wheat. Mixed deliveries count.");
        electricity = value(config, "farmElectricityEmeralds", 10, 0, "Daily electricity charge for a loaded farm worker. An unpaid bill adds one offence; charging continues.");
        offences = value(config, "farmCommandCollarOffences", 3, 1, "Total farm offences that require a Collar of Command, including unpaid daily bills.");
        workDays = value(config, "farmBlindingPaidDays", 10, 1, "Days with a paid electricity bill before the eye-sealing ritual; harvesting and pedestal return are not required.");
        freedom = value(config, "farmFreedomEmeralds", 500, 0, "Emerald cost to remove farm restraints and obligations. Body and sealed eyes remain unchanged.");
        blinding = value(config, "farmEarlyBlindingEmeralds", 200, 0, "Emerald cost to request eye sealing before completing the paid-day requirement.");
        command = value(config, "farmCommandCollarEmeralds", 200, 0, "Emerald cost to request a Collar of Command voluntarily.");
    }
    private static int value(CommentedProperties config, String key, int fallback, int minimum, String description) {
        config.define(key, Integer.toString(fallback), description + " (" + minimum + " to 1000000; default " + fallback + ").");
        return (int)Math.round(SscExtrasConfig.readRange(config, key, fallback, minimum, 1000000));
    }
    public static int producePerEmerald() { return producePerEmerald; }
    public static int electricity() { return electricity; }
    public static int offences() { return offences; }
    public static int workDays() { return workDays; }
    public static int freedom() { return freedom; }
    public static int blinding() { return blinding; }
    public static int command() { return command; }
}
