package sscextras.events.farm;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.registry.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.*;
import sscextras.events.NpcEvent;
import sscextras.events.rituals.RitualProgress;
import sscextras.structures.farm.FarmSite;
import sscextras.structures.farm.FarmStalls;

/** Saved admissions/checkpoints only. Villagers, chests, body parts and cores retain their native owners. */
public final class FarmConversionState extends PersistentState {
    public final Map<UUID, Admission> admissions = new LinkedHashMap<>();
    public final Set<UUID> visitors = new HashSet<>();
    public final Map<UUID, FarmStalls.Claim> stalls = new LinkedHashMap<>();
    public final Map<UUID, FarmLaborData> labor = new LinkedHashMap<>();
    public final Map<net.minecraft.util.math.GlobalPos, UUID> brokenGuards = new HashMap<>();
    public final Map<net.minecraft.util.math.GlobalPos, Integer> farmCarts = new LinkedHashMap<>();
    public final Map<net.minecraft.util.math.GlobalPos, FarmPlots.Progress> plots = new LinkedHashMap<>();
    final Map<net.minecraft.util.math.GlobalPos, FarmCommunity> communities = new LinkedHashMap<>();
    public enum Housing { NONE, STRAY, VOLUNTEER, POWER_THEFT }
    public static final class Admission {
        public RegistryKey<World> world = World.OVERWORLD;
        public FarmSite farm;
        public UUID caretaker, body;
        public UUID drakeModel;
        public boolean confiscated, activated, blinding, service;
        public boolean permanentDrake;
        public boolean collecting, escaped;
        public Housing housing = Housing.NONE;
        public BlockPos intakePedestal;
        public boolean pedestalTrial;
        public long nextCatalyst;
        public int trainingStep=-1, fittingAction, fittingTicks, petrificationHint;
        public RitualProgress ritual;
        final FarmBackupBucket bucket = new FarmBackupBucket();
        public final List<UUID> attendants = new ArrayList<>();
        NpcEvent run;
        public boolean switchingCore() { return drakeModel != null && body != null && !activated; }
    }
    public static FarmConversionState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(FarmConversionState::read,
                FarmConversionState::new, "ssc_extras_farm_conversions");
    }
    public static FarmConversionState read(NbtCompound tag) {
        var result = new FarmConversionState();
        for (var value : tag.getList("Communities", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value;
            net.minecraft.util.math.GlobalPos.CODEC.parse(NbtOps.INSTANCE, entry.getCompound("Site")).result()
                    .ifPresent(site -> result.communities.put(site, FarmCommunity.read(entry)));
        }
        for (var value : tag.getList("Admissions", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value;
            var world = Identifier.tryParse(entry.getString("World"));
            if (!entry.containsUuid("Player") || !entry.contains("Origin") || world == null) continue;
            var data = new Admission(); data.world = RegistryKey.of(RegistryKeys.WORLD, world);
            data.farm = new FarmSite(BlockPos.fromLong(entry.getLong("Origin")));
            if (entry.containsUuid("Caretaker")) data.caretaker = entry.getUuid("Caretaker");
            if (entry.containsUuid("DrakeModel")) data.drakeModel = entry.getUuid("DrakeModel");
            if (entry.containsUuid("Body")) data.body = entry.getUuid("Body");
            data.confiscated = entry.getBoolean("Confiscated"); data.activated = entry.getBoolean("Activated");
            data.blinding = entry.getBoolean("Blinding");
            data.service = entry.getBoolean("Service");
            data.permanentDrake = entry.getBoolean("PermanentDrake");
            data.collecting = entry.getBoolean("Collecting");
            data.housing = switch (entry.getString("Housing")) {
                case "volunteer" -> Housing.VOLUNTEER;
                case "power_theft" -> Housing.POWER_THEFT;
                default -> entry.getBoolean("HousingGolem") ? Housing.STRAY : Housing.NONE;
            };
            data.escaped = entry.getBoolean("Escaped");
            if (entry.contains("IntakePedestal", NbtElement.LONG_TYPE))
                data.intakePedestal = BlockPos.fromLong(entry.getLong("IntakePedestal"));
            data.pedestalTrial = entry.getBoolean("PedestalTrial");
            data.nextCatalyst = entry.getLong("NextCatalyst");
            data.trainingStep=entry.contains("TrainingStep")?entry.getInt("TrainingStep"):-1;
            data.fittingAction=Math.max(0,Math.min(FarmFittingEvent.GOGGLES,entry.getInt("FittingAction")));
            data.fittingTicks=Math.max(0,Math.min(data.fittingAction==8?400:60,entry.getInt("FittingTicks")));
            data.petrificationHint = entry.getInt("PetrificationHint");
            data.bucket.read(entry.getCompound("BackupBucket"));
            if (entry.contains("Ritual")) data.ritual = RitualProgress.read(entry.getCompound("Ritual"));
            for (var id : entry.getList("Attendants", NbtElement.INT_ARRAY_TYPE))
                data.attendants.add(NbtHelper.toUuid(id));
            result.admissions.put(entry.getUuid("Player"), data);
        }
        for (var value : tag.getList("Stalls", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value; var claim = FarmStalls.Claim.read(entry);
            if (entry.containsUuid("Player") && claim != null) result.stalls.put(entry.getUuid("Player"), claim);
        }
        for (var value : tag.getList("Labor", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value; var data = FarmLaborData.read(entry);
            if (data != null) result.labor.put(entry.getUuid("Worker"), data);
        }
        for (var value : tag.getList("FarmCarts", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value; var world = Identifier.tryParse(entry.getString("World"));
            if (world != null && entry.contains("Origin")) result.farmCarts.put(net.minecraft.util.math.GlobalPos.create(
                    RegistryKey.of(RegistryKeys.WORLD, world), BlockPos.fromLong(entry.getLong("Origin"))), entry.getInt("Spawned") & 127);
        }
        for (var value : tag.getList("BrokenGuards", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value; var world = Identifier.tryParse(entry.getString("World"));
            if (world != null && entry.contains("Post") && entry.containsUuid("Body")) result.brokenGuards.put(
                    net.minecraft.util.math.GlobalPos.create(RegistryKey.of(RegistryKeys.WORLD, world), BlockPos.fromLong(entry.getLong("Post"))), entry.getUuid("Body"));
        }
        for (var value : tag.getList("FarmPlots", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound)value; var world = Identifier.tryParse(entry.getString("World"));
            if (world != null && entry.contains("Origin")) result.plots.put(net.minecraft.util.math.GlobalPos.create(
                    RegistryKey.of(RegistryKeys.WORLD, world), BlockPos.fromLong(entry.getLong("Origin"))), FarmPlots.Progress.read(entry));
        }
        for (var id : tag.getList("FarmVisitors", NbtElement.INT_ARRAY_TYPE)) result.visitors.add(NbtHelper.toUuid(id));
        return result;
    }
    @Override public NbtCompound writeNbt(NbtCompound tag) {
        var sites = new NbtList();
        communities.forEach((site, community) -> {
            var record = community.write();
            net.minecraft.util.math.GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, site).result().ifPresent(key -> {
                record.put("Site", key); sites.add(record);
            });
        });
        tag.put("Communities", sites);
        var visitorsTag = new NbtList();
        visitors.forEach(id -> visitorsTag.add(NbtHelper.fromUuid(id)));
        tag.put("FarmVisitors", visitorsTag);
        var entries = new NbtList();
        admissions.forEach((id, data) -> {
            var entry = new NbtCompound(); entry.putUuid("Player", id);
            entry.putString("World", data.world.getValue().toString()); entry.putLong("Origin", data.farm.origin().asLong());
            if (data.caretaker != null) entry.putUuid("Caretaker", data.caretaker);
            if (data.drakeModel != null) entry.putUuid("DrakeModel", data.drakeModel);
            if (data.body != null) entry.putUuid("Body", data.body);
            entry.putBoolean("Confiscated", data.confiscated); entry.putBoolean("Activated", data.activated);
            entry.putBoolean("Blinding", data.blinding);
            entry.putBoolean("Service", data.service);
            if (data.permanentDrake) entry.putBoolean("PermanentDrake", true);
            if (data.collecting) entry.putBoolean("Collecting", true);
            if (data.housing != Housing.NONE) {
                entry.putBoolean("HousingGolem", true);
                entry.putString("Housing", data.housing.name().toLowerCase(Locale.ROOT));
            }
            if (data.escaped) entry.putBoolean("Escaped", true);
            if (data.intakePedestal != null) entry.putLong("IntakePedestal", data.intakePedestal.asLong());
            if (data.pedestalTrial) entry.putBoolean("PedestalTrial", true);
            entry.putLong("NextCatalyst", data.nextCatalyst);
            entry.putInt("TrainingStep",data.trainingStep);entry.putInt("FittingAction",data.fittingAction);entry.putInt("FittingTicks",data.fittingTicks);
            if (data.petrificationHint > 0) entry.putInt("PetrificationHint", data.petrificationHint);
            data.bucket.save(entry);
            if (data.ritual != null) entry.put("Ritual", data.ritual.write());
            var actors = new NbtList(); data.attendants.stream().filter(java.util.Objects::nonNull).forEach(actor -> actors.add(NbtHelper.fromUuid(actor)));
            entry.put("Attendants", actors); entries.add(entry);
        });
        tag.put("Admissions", entries);
        var stallsTag = new NbtList(); stalls.forEach((id, claim) -> stallsTag.add(claim.write(id)));
        tag.put("Stalls", stallsTag);
        var work = new NbtList(); labor.forEach((id, data) -> work.add(data.write(id))); tag.put("Labor", work);
        var carts = new NbtList(); farmCarts.forEach((site, flags) -> {
            var entry = new NbtCompound(); entry.putString("World", site.getDimension().getValue().toString());
            entry.putLong("Origin", site.getPos().asLong()); entry.putInt("Spawned", flags); carts.add(entry);
        }); tag.put("FarmCarts", carts);
        var guards = new NbtList(); brokenGuards.forEach((post, body) -> {
            var entry = new NbtCompound(); entry.putString("World", post.getDimension().getValue().toString());
            entry.putLong("Post", post.getPos().asLong()); entry.putUuid("Body", body); guards.add(entry);
        }); tag.put("BrokenGuards", guards);
        var land = new NbtList(); plots.forEach((site, progress) -> {
            var entry = progress.write(); entry.putString("World", site.getDimension().getValue().toString());
            entry.putLong("Origin", site.getPos().asLong()); land.add(entry);
        }); tag.put("FarmPlots", land); return tag;
    }
}
