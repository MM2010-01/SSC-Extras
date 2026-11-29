package sscextras.entities.golem;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.random.Random;
import sscextras.events.farm.FarmConversionState;
import sscextras.events.guardian.GuardianWorldState;

/** One serial per identity across all dimensions of a save. A resident's identity travels in its core. */
public final class GolemDesignations {
    private static final Pattern SERIAL = Pattern.compile("(?:^|[ #])([0-9]{2,}[A-Z])$");
    private final Set<String> used = new HashSet<>();
    private final Map<UUID, String> byOwner = new HashMap<>();
    private int nextFree;
    private boolean indexed;

    public static String serial(String designation) {
        var matcher = SERIAL.matcher(designation);
        return matcher.find() ? matcher.group(1) : "";
    }

    public static String reserve(MinecraftServer server, UUID owner, String previous, Random random) {
        var state = GuardianWorldState.get(server);
        var names = state.designations;
        int issued = names.byOwner.size();
        if (!names.indexed) {
            for (var core : state.cores.values()) if (!core.destroyed) names.remember(core.owner, serial(core.name));
            FarmConversionState.get(server).stalls.forEach((player, claim) -> names.remember(player, serial(claim.designation())));
            for (var core : state.cores.values()) {
                String saved = serial(core.name);
                if (!saved.isEmpty()) names.used.add(saved);
            }
            names.indexed = true;
        }
        String result = names.allocate(owner, previous, random);
        if (names.byOwner.size() != issued) state.markDirty();
        return result;
    }

    String allocate(UUID owner, String previous, Random random) {
        String current = byOwner.get(owner);
        if (current != null) return current;
        if (!remember(owner, serial(previous))) {
            String candidate = format(random.nextInt(2600));
            while (!used.add(candidate)) candidate = format(nextFree++);
            byOwner.put(owner, candidate);
        }
        return byOwner.get(owner);
    }

    private boolean remember(UUID owner, String serial) {
        if (serial.isEmpty()) return false;
        boolean fresh = used.add(serial);
        if (fresh) byOwner.putIfAbsent(owner, serial);
        return fresh;
    }

    private static String format(int index) {
        return String.format(Locale.ROOT, "%02d%c", index / 26, 'A' + index % 26);
    }

    public void read(NbtList entries) {
        for (int i = 0; i < entries.size(); i++) {
            var tag = entries.getCompound(i);
            if (tag.containsUuid("Owner")) remember(tag.getUuid("Owner"), serial(tag.getString("Serial")));
        }
    }

    public NbtList write() {
        var entries = new NbtList();
        byOwner.forEach((owner, serial) -> {
            var tag = new NbtCompound();
            tag.putUuid("Owner", owner); tag.putString("Serial", serial); entries.add(tag);
        });
        return entries;
    }
}
