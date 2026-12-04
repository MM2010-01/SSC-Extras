package sscextras.events.farm;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import sscextras.structures.farm.FarmSite;
import sscextras.items.farm.FarmEquipment;

/** Durable work checkpoints and accounts. The cart, farmer and player keep their physical inventories. */
public final class FarmLaborData {
    public enum Phase { READY, HITCH, WORK, RETURN, UNLOAD, STORE, PARK, REST }
    public FarmEquipment.Binding binding;
    public int stall, field, waypoint, goodDays, remainder, nativeEmeralds, nativeOffences;
    int drivingStep;
    boolean rejoinRow;
    public UUID cart;
    UUID reportedCart;
    public Phase phase = Phase.READY;
    long enrollmentDay = Long.MIN_VALUE;
    public long shiftDay = Long.MIN_VALUE, feeDay = Long.MIN_VALUE, paidDay = Long.MIN_VALUE;
    public long deliveryDay = Long.MIN_VALUE, delivered, returnedDay = Long.MIN_VALUE, goodDay = Long.MIN_VALUE;
    public boolean commandRequested, blindingRequested, freedomPaid, nativeCommand, departed, starterSeedsGiven;
    boolean legacyNativeEyeless;
    int unproductiveFields;
    public int unclaimedWages;
    boolean workedThisPass;
    public final Map<Identifier, Integer> harvest = new LinkedHashMap<>();
    FarmRoutine run;
    long nextAttempt;

    public boolean upkeepStarted(long today) {
        return !freedomPaid && today > enrollmentDay;
    }

    /** Retire only the recorded output that actually left the assigned cart. */
    int takeHarvest(ItemStack moved) {
        var id = Registries.ITEM.getId(moved.getItem());
        int earned = Math.min(harvest.getOrDefault(id, 0), moved.getCount());
        if (earned > 0) harvest.computeIfPresent(id, (item, count) -> count <= earned ? null : count - earned);
        return earned;
    }

    public NbtCompound write(UUID worker) {
        var tag = new NbtCompound(); tag.putUuid("Worker", worker);
        tag.putString("World", binding.world().getValue().toString()); tag.putLong("Origin", binding.farm().origin().asLong());
        tag.putInt("Stall", stall); tag.putInt("Field", field); tag.putInt("Waypoint", waypoint);
        tag.putInt("DrivingStep", drivingStep); tag.putBoolean("RejoinRow", rejoinRow);
        tag.putInt("GoodDays", goodDays); tag.putInt("Remainder", remainder); tag.putInt("NativeEmeralds", nativeEmeralds);
        tag.putInt("NativeOffences", nativeOffences); tag.putBoolean("NativeCommand", nativeCommand);
        if (legacyNativeEyeless) tag.putBoolean("NativeEyeless", true);
        if (cart != null) tag.putUuid("Cart", cart);
        if (reportedCart != null) tag.putUuid("ReportedCart", reportedCart);
        tag.putString("Phase", phase.name()); tag.putLong("ShiftDay", shiftDay); tag.putLong("FeeDay", feeDay); tag.putLong("PaidDay", paidDay);
        tag.putLong("EnrollmentDay", enrollmentDay);
        tag.putBoolean("Departed", departed);
        tag.putInt("UnproductiveFields", unproductiveFields); tag.putBoolean("WorkedThisPass", workedThisPass);
        tag.putBoolean("StarterSeedsGiven", starterSeedsGiven);
        tag.putInt("UnclaimedWages", unclaimedWages);
        tag.putLong("DeliveryDay", deliveryDay); tag.putLong("Delivered", delivered); tag.putLong("ReturnedDay", returnedDay); tag.putLong("GoodDay", goodDay);
        tag.putBoolean("CommandRequested", commandRequested); tag.putBoolean("BlindingRequested", blindingRequested); tag.putBoolean("FreedomPaid", freedomPaid);
        var output = new NbtCompound(); harvest.forEach((item, count) -> output.putInt(item.toString(), count)); tag.put("Harvest", output);
        return tag;
    }
    public static FarmLaborData read(NbtCompound tag) {
        var dimension = Identifier.tryParse(tag.getString("World"));
        if (dimension == null || !tag.contains("Origin") || !tag.containsUuid("Worker")) return null;
        var data = new FarmLaborData();
        data.binding = new FarmEquipment.Binding(RegistryKey.of(RegistryKeys.WORLD, dimension), new FarmSite(BlockPos.fromLong(tag.getLong("Origin"))));
        data.stall = Math.max(0, Math.min(6, tag.getInt("Stall"))); data.field = Math.max(0, Math.min(FarmPlots.TOTAL - 1, tag.getInt("Field")));
        data.waypoint = Math.max(0, tag.getInt("Waypoint")); data.goodDays = Math.max(0, tag.getInt("GoodDays"));
        data.drivingStep = Math.max(0, tag.getInt("DrivingStep")); data.rejoinRow = tag.getBoolean("RejoinRow");
        data.remainder = Math.max(0, tag.getInt("Remainder")); data.nativeEmeralds = Math.max(0, tag.getInt("NativeEmeralds"));
        data.nativeOffences = Math.max(0, tag.getInt("NativeOffences")); data.nativeCommand = tag.getBoolean("NativeCommand");
        data.legacyNativeEyeless = tag.getBoolean("NativeEyeless");
        if (tag.containsUuid("Cart")) data.cart = tag.getUuid("Cart");
        if (tag.containsUuid("ReportedCart")) data.reportedCart = tag.getUuid("ReportedCart");
        try { data.phase = Phase.valueOf(tag.getString("Phase")); } catch (IllegalArgumentException ignored) { data.phase = Phase.READY; }
        data.shiftDay = day(tag, "ShiftDay"); data.feeDay = day(tag, "FeeDay"); data.paidDay = day(tag, "PaidDay");
        data.enrollmentDay = day(tag, "EnrollmentDay");
        data.departed = tag.getBoolean("Departed");
        data.unproductiveFields = tag.getInt("UnproductiveFields"); data.workedThisPass = tag.getBoolean("WorkedThisPass");
        data.starterSeedsGiven = tag.getBoolean("StarterSeedsGiven");
        data.unclaimedWages = Math.max(0, tag.getInt("UnclaimedWages"));
        data.deliveryDay = day(tag, "DeliveryDay"); data.delivered = Math.max(0, tag.getLong("Delivered"));
        data.returnedDay = day(tag, "ReturnedDay"); data.goodDay = day(tag, "GoodDay");
        data.commandRequested = tag.getBoolean("CommandRequested"); data.blindingRequested = tag.getBoolean("BlindingRequested"); data.freedomPaid = tag.getBoolean("FreedomPaid");
        var output = tag.getCompound("Harvest");
        for (var key : output.getKeys()) {
            var item = Identifier.tryParse(key); int count = output.getInt(key);
            if (item != null && Registries.ITEM.containsId(item) && count > 0) data.harvest.put(item, Math.min(1000000, count));
        }
        return data;
    }
    private static long day(NbtCompound tag, String key) { return tag.contains(key) ? tag.getLong(key) : Long.MIN_VALUE; }
}
