package sscextras.events.drakes;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.block.SignBlock;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.entity.decoration.LeashKnotEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.packet.s2c.play.PlayerListS2CPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import sscextras.entities.drakes.DrakeVisitorEntity;
import sscextras.entities.drakes.MountMarket;
import sscextras.entities.drakes.MountMerchants;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.structures.drakes.DrakeStableLayout;
import sscextras.structures.drakes.DrakeStableMaintenance;
import sscextras.structures.drakes.DrakeStablePiece;
import sscextras.compat.BondOfTheBeastCompat;
import sscextras.entities.drakes.DrakeDialogue;
import sscextras.entities.drakes.DrakeFaction;
import sscextras.entities.drakes.DrakeMountNames;
import sscextras.entities.drakes.DrakeMounts;
import sscextras.entities.drakes.DrakeStableNavigation;
import sscextras.items.drakes.BlindingRein;

public final class DrakeOutpostOwnership extends PersistentState {
    public static final int RECRUIT_ESCAPE_TICKS = 5 * 60 * 20;
    public interface Display {
        String sscExtras$mountName();
        void sscExtras$mountName(String name);
    }

    public static final class Claim {
        public final RegistryKey<World> world;
        public final BlockBox stable;
        public final String name;
        public long nextMeal, nextCatalyst;
        public boolean escapeCatalystDue;
        long recruitOutsideSince = -1;
        public int escapes;
        public boolean tryingToEscape;
        public boolean collarIssued;
        public DrakeConfiscation.State confiscation = new DrakeConfiscation.State();
        public int stallIndex, goodTicks, ritualHint;
        public boolean soulbound, awaitingRespawn, feral;
        public boolean shoeingDue;
        public int shoeingViolations;
        boolean shoeingRitual;
        DrakeRituals.Type commandRitual;
        int shoeingStage;
        public DrakeRitualCheckpoint ritualCheckpoint;
        AbstractDrakeRitual ritualRun;
        boolean ritualUnavailable;
        long nextRitualAttempt;
        public int soulboundStage = 3;
        public NbtCompound previousSpawn = new NbtCompound();
        long lastServiceTime = Long.MIN_VALUE;
        long lastAttendanceNight = Long.MIN_VALUE;
        public int ritualTicks() { return ritualRun == null ? 0 : ritualRun.ticks(); }
        public int catalystsFed() { return ritualCheckpoint == null ? 0 : ritualCheckpoint.catalystsFed; }
        boolean returning;
        long returnOutsideSince = -1;
        final DrakeBoundReturn.Progress returnProgress = new DrakeBoundReturn.Progress();
        final java.util.List<UUID> attendants = new java.util.ArrayList<>();
        boolean outside, warnedEdge, spotted;
        boolean escapeHinted;
        long escapeOutsideSince = -1;
        long nextOutsideHint, seenSince = -1, recallUntil, nextEscortSearch;
        DrakeEscapePursuit pursuit;
        int witness, escort;
        Claim(RegistryKey<World> world, BlockBox stable, String name) {
            this.world = world; this.stable = stable; this.name = name;
            stallIndex = DrakeStableLayout.stallCount(stable) - 1;
        }
        public BlockPos sign() { return DrakeStableLayout.sign(stable, stallIndex); }
        public BlockPos tie() { return DrakeStableLayout.tie(stable, stallIndex); }
        public BlockPos bed() { return DrakeStableLayout.bed(stable, stallIndex); }
        public BlockPos gate() { return DrakeStableLayout.gate(stable, stallIndex); }
        public Box stall() { return DrakeStableLayout.stall(stable, stallIndex); }
        public boolean matches(World other, DrakeStablePiece piece) {
            return world.equals(other.getRegistryKey()) && stable.equals(piece.getBoundingBox());
        }
    }

    private final Map<UUID, Claim> mounts = new LinkedHashMap<>();
    private final Map<GlobalPos, DrakeConfiscationStorage> confiscationDepots = new LinkedHashMap<>();

    DrakeConfiscationStorage confiscationStorage(ServerWorld world, BlockBox stable) {
        var key = GlobalPos.create(world.getRegistryKey(), new BlockPos(stable.getMinX(), stable.getMinY(), stable.getMinZ()));
        var storage = confiscationDepots.get(key);
        if (storage == null) {
            storage = new DrakeConfiscationStorage(stable); confiscationDepots.put(key, storage); markDirty();
        }
        return storage;
    }
    private final sscextras.events.EventAssignments assignments = new sscextras.events.EventAssignments();
    public sscextras.events.EventAssignments assignments() { return assignments; }
    private final Map<GlobalPos, String> pendingSigns = new LinkedHashMap<>();
    private final java.util.Set<GlobalPos> vacantResidents = new java.util.LinkedHashSet<>();
    private final Map<UUID, java.util.Set<GlobalPos>> introductions = new LinkedHashMap<>();

    public static DrakeOutpostOwnership get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager().getOrCreate(DrakeOutpostOwnership::read,
                DrakeOutpostOwnership::new, "ssc_extras_drake_outposts");
    }

    public static Claim claim(PlayerEntity player) {
        return player.getWorld().isClient ? null : get(player.getServer()).mounts.get(player.getUuid());
    }

    public static boolean owns(PlayerEntity player, DrakeStablePiece stable) {
        var claim = claim(player);
        return claim != null && claim.matches(player.getWorld(), stable);
    }

    public static boolean reservedForAnother(ServerWorld world, DrakeStablePiece stable, PlayerEntity player) {
        return availableStall(world, stable, player) < 0;
    }

    public static int availableStall(ServerWorld world, DrakeStablePiece stable, PlayerEntity player) {
        var owned = claim(player);
        if (owned != null && owned.matches(world, stable)) return owned.stallIndex;
        if (owned != null && owned.soulbound) return -1;
        for (int i = stable.stallCount() - 1; i >= 0; i--)
            if (available(world, stable, i, player) && world.getEntitiesByClass(net.minecraft.entity.LivingEntity.class,
                    stable.stall(i), entity -> entity.isAlive() && entity != player && !entity.isSpectator()
                            && !(entity instanceof net.minecraft.entity.mob.PillagerEntity)).isEmpty()) return i;
        return -1;
    }

    public static boolean available(ServerWorld world, DrakeStablePiece stable, int stall, PlayerEntity player) {
        return availableFor(world, stable, stall, player.getUuid(), player);
    }

    public static boolean availableFor(ServerWorld world, DrakeStablePiece stable, int stall, UUID mount) {
        return availableFor(world, stable, stall, mount, world.getPlayerByUuid(mount));
    }

    private static boolean availableFor(ServerWorld world, DrakeStablePiece stable, int stall, UUID mount, PlayerEntity player) {
        if (stall < 0 || stall >= stable.stallCount()) return false;
        var data = get(world.getServer());
        var owned = data.mounts.get(mount);
        if (owned != null && owned.soulbound && (!owned.matches(world, stable) || owned.stallIndex != stall)) return false;
        if (MountMarket.get(world.getServer()).reserved(world, stable, stall, mount)) return false;
        if (stall < stable.residentCount() && !data.vacantResidents.contains(GlobalPos.create(world.getRegistryKey(), stable.sign(stall)))) return false;
        if (data.mounts.entrySet().stream().anyMatch(entry -> !entry.getKey().equals(mount)
                && entry.getValue().matches(world, stable) && entry.getValue().stallIndex == stall)) return false;
        return world.getEntitiesByClass(net.minecraft.entity.mob.PillagerEntity.class, Box.from(stable.getBoundingBox()).expand(DrakeCaptureGoal.RANGE), guard -> {
            var capture = ((DrakeCaptureGoal.Captor)guard).sscExtras$captureGoal();
            var battle = DrakeBattleGoal.of(guard);
            return guard.isAlive() && (capture != null && capture.reserves(stable, stall, player)
                    || battle != null && battle.reserves(stable, stall, player));
        }).isEmpty();
    }

    public static void vacateResident(MinecraftServer server, String dimension, BlockBox stable, int stall) {
        var data = get(server);
        var world = RegistryKey.of(RegistryKeys.WORLD, new Identifier(dimension));
        var sign = GlobalPos.create(world, DrakeStableLayout.sign(stable, stall));
        if (!data.vacantResidents.add(sign)) return;
        data.updateSign(server, sign, "", false);
        data.markDirty();
    }

    public static void capture(PlayerEntity player, DrakeStablePiece stable) {
        capture(player, stable, availableStall((ServerWorld)player.getWorld(), stable, player));
    }

    public static void capture(PlayerEntity player, DrakeStablePiece stable, int stall) {
        if (BondOfTheBeastCompat.hasOwner(player) || MountMarket.playerOwned(player)
                || MountMarket.get(player.getServer()).busy(player)) return;
        if (!available((ServerWorld)player.getWorld(), stable, stall, player)) return;
        BlindingRein.setClosed(player, false);
        if (owns(player, stable)) {
            var claim = claim(player);
            if (claim.pursuit != null) claim.pursuit.finish();
            if (claim.tryingToEscape && !DrakeBattleGoal.riding(player)) {
                claim.escapes++;
                claim.confiscation.adjust(5);
                claim.confiscation.misbehaved = true;
                claim.tryingToEscape = false;
                if (!DrakeMounts.ready(player)) {
                    claim.escapeCatalystDue = true;
                    claim.nextMeal = 0;
                }
                if (claim.escapes == 3) player.sendMessage(Text.translatable("message.ssc-extras.drake.last_escape_warning")
                        .formatted(net.minecraft.util.Formatting.DARK_PURPLE), false);
                if (claim.escapes == DrakeFeralization.ESCAPES) player.sendMessage(
                        Text.translatable("message.ssc-extras.drake.punishment_due")
                                .formatted(net.minecraft.util.Formatting.DARK_PURPLE), false);
                get(player.getServer()).markDirty();
            }
            if (claim.escapes > 3) sscextras.items.collar.TamingCollar.equip(player);
            issueCollar(player, claim);
            return;
        }
        release(player);
        var data = get(player.getServer());
        String collarName = sscextras.items.collar.Collars.mountName(player);
        var claim = new Claim(player.getWorld().getRegistryKey(), stable.getBoundingBox(),
                collarName.isEmpty() ? DrakeMountNames.choose(player.getRandom(), stable.residentNames()) : collarName);
        claim.stallIndex = stall;
        claim.nextCatalyst = player.getWorld().getTime() + DrakeFeedGoal.catalystDelay(player);
        claim.lastServiceTime = player.getWorld().getTimeOfDay();
        claim.confiscation.lastDay = Math.floorDiv(player.getWorld().getTimeOfDay(), 24000);
        data.mounts.put(player.getUuid(), claim);
        data.updateSign(player.getServer(), GlobalPos.create(claim.world, claim.sign()), claim.name, true);
        data.markDirty();
        display(player, claim.name);
        issueCollar(player, claim);
    }

    static void registerLeashed(PlayerEntity player) {
        if (!(player.getWorld() instanceof ServerWorld world) || claim(player) != null || player.isCreative()
                || MountMarket.playerOwned(player) || MountMarket.get(player.getServer()).busy(player)
                || !DrakeLeashing.eligible(player) || !DrakeLeashing.attached(player)
                || !DrakeEquipment.hasReins(player)) return;
        var holder = DrakeLeashing.holder(player);
        var stable = holder instanceof PillagerEntity keeper ? ((DrakeStableNavigation)keeper.getNavigation()).stable()
                : DrakeCaptureGoal.findStable(world, player.getBlockPos());
        if (stable == null) return;
        for (int stall = 0; stall < stable.stallCount(); stall++) {
            if (!stable.stall(stall).contains(player.getPos()) || !available(world, stable, stall, player)) continue;
            capture(player, stable, stall);
            return;
        }
    }

    private static void registerCollared(PlayerEntity player) {
        if (!(player.getWorld() instanceof ServerWorld world) || !player.isAlive() || player.isCreative()
                || player.isSpectator() || MountMarket.playerOwned(player) || BondOfTheBeastCompat.hasOwner(player)
                || sscextras.items.collar.Collars.mountName(sscextras.items.collar.CollarSlots.visibleCollar(player)).isEmpty()) return;
        for (var guard : world.getEntitiesByClass(PillagerEntity.class, player.getBoundingBox().expand(64),
                keeper -> !(keeper instanceof DrakeVisitorEntity) && !MountMerchants.trader(keeper) && DrakeRoaming.canSee(keeper, player))) {
            var stable = ((DrakeStableNavigation)guard.getNavigation()).stable();
            if (stable == null || !DrakeCaptureGoal.near(stable, player.getPos())) continue;
            int stall = availableStall(world, stable, player);
            if (stall < 0) continue;
            capture(player, stable, stall);
            if (claim(player) != null) return;
        }
    }

    private static void issueCollar(PlayerEntity player, Claim claim) {
        if (!claim.collarIssued && sscextras.items.collar.Collars.equipOwnedDrake(player, claim.name)) {
            claim.collarIssued = true;
            get(player.getServer()).markDirty();
        }
    }

    public static void release(PlayerEntity player) {
        if (player.getWorld().isClient) return;
        var data = get(player.getServer());
        var old = data.mounts.remove(player.getUuid());
        if (old != null) {
            if (old.pursuit != null) old.pursuit.finish();
            DrakeSoulbinding.clearCurse(player, old);
            data.updateSign(player.getServer(), GlobalPos.create(old.world, old.sign()), "", false);
            if (DrakeLeashing.holder(player) instanceof LeashKnotEntity knot
                    && player.getWorld().getRegistryKey().equals(old.world) && knot.getDecorationBlockPos().equals(old.tie()))
                DrakeLeashing.detach(player, true);
            data.markDirty();
        }
        display(player, "");
        DrakeFeralization.sync(player, null);
    }

    private static void display(PlayerEntity player, String name) {
        if (name.isEmpty() && !BondOfTheBeastCompat.hasOwner(player)) name = sscextras.items.collar.Collars.mountName(player);
        var state = (Display)player;
        if (state.sscExtras$mountName().equals(name)) return;
        state.sscExtras$mountName(name);
        if (player instanceof ServerPlayerEntity serverPlayer)
            sscextras.entities.player.PlayerNames.refresh(serverPlayer);
    }

    public static void tick(PlayerEntity player) {
        if (MountMarket.get(player.getServer()).busy(player) || MountMarket.playerOwned(player)) return;
        var claim = claim(player);
        if (claim == null) { registerLeashed(player); claim = claim(player); }
        if (claim == null) { registerCollared(player); claim = claim(player); }
        if (claim == null) { display(player, ""); DrakeFeralization.sync(player, null); return; }
        if (claim.escapeCatalystDue && DrakeMounts.ready(player)) {
            claim.escapeCatalystDue = false;
            get(player.getServer()).markDirty();
        }
        DrakeFeralization.sync(player, claim);
        if (!claim.soulbound && recruitEscaped(player, claim)) {
            escape(player); return;
        }
        if (!claim.soulbound && BondOfTheBeastCompat.hasOwner(player)) {
            release(player); return;
        }
        display(player, claim.name);
        introduce(player, claim);
        DrakeRoaming.tick(player, claim);
        if (claim(player) != claim) return;
        DrakeSoulbinding.tick((ServerPlayerEntity)player, claim);
        DrakeConfiscation.tick((ServerPlayerEntity)player, claim);
        if (player.getWorld().getRegistryKey().equals(claim.world)
                && DrakeLeashing.holder(player) instanceof LeashKnotEntity ownedKnot
                && ownedKnot.getDecorationBlockPos().equals(claim.tie())) issueCollar(player, claim);
    }

    static void escape(PlayerEntity player) {
        release(player);
        player.sendMessage(Text.translatable("message.ssc-extras.drake.escape_success")
                .formatted(net.minecraft.util.Formatting.YELLOW), false);
    }

    private static boolean recruitEscaped(PlayerEntity player, Claim claim) {
        var form = FormUtils.getPlayerForm(player);
        boolean outside = (form == RegPlayerForms.ORIGINAL_SHIFTER || form == RegPlayerForms.ORIGINAL_BEFORE_ENABLE)
                && (!player.getWorld().getRegistryKey().equals(claim.world)
                    || !DrakeCaptureGoal.near(claim.stable, player.getPos(), 16));
        if (!outside) {
            if (claim.recruitOutsideSince >= 0) {
                claim.recruitOutsideSince = -1;
                get(player.getServer()).markDirty();
            }
            return false;
        }
        long time = player.getServer().getOverworld().getTime();
        if (claim.recruitOutsideSince < 0) {
            claim.recruitOutsideSince = time;
            get(player.getServer()).markDirty();
        }
        if (time - claim.recruitOutsideSince < RECRUIT_ESCAPE_TICKS) return false;
        return !DrakeRoaming.pursued(player);
    }

    private static void introduce(PlayerEntity player, Claim claim) {
        if (!DrakeMounts.drake(player) || player.isSleeping() || !player.isAlive() || player.isSpectator()
                || !claim.world.equals(player.getWorld().getRegistryKey())
                || !DrakeCaptureGoal.near(claim.stable, player.getPos(), 16)
                || sscextras.entities.player.SscTransforms.transforming(player)) return;
        var data = get(player.getServer());
        var site = GlobalPos.create(claim.world, new BlockPos(claim.stable.getMinX(), claim.stable.getMinY(), claim.stable.getMinZ()));
        var seen = data.introductions.computeIfAbsent(player.getUuid(), id -> new java.util.LinkedHashSet<>());
        if (seen.contains(site)) return;
        for (var guard : player.getWorld().getEntitiesByClass(net.minecraft.entity.mob.PillagerEntity.class,
                player.getBoundingBox().expand(16), entity -> entity.isAlive() && !entity.hasActiveRaid()
                        && !DrakeFaction.fighting(entity) && entity.getVisibilityCache().canSee(player))) {
            var home = ((DrakeStableNavigation)guard.getNavigation()).stable();
            if (home == null || !claim.matches(player.getWorld(), home)) continue;
            guard.getLookControl().lookAt(player, 30, 30);
            DrakeDialogue.say(player, "stable_rules");
            seen.add(site); data.markDirty(); return;
        }
    }

    public static void register() {
        DrakeSoulbinding.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            DrakeConfiscationGoal.unloaded(entity);
            DrakeFeedGoal.unloaded(entity);
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof PlayerEntity player)) return;
            var claim = claim(player);
            if (claim == null) return;
            if (!claim.soulbound && !claim.feral) release(player);
            else {
                claim.awaitingRespawn = true;
                get(player.getServer()).markDirty();
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var data = get(server);
            var signs = data.pendingSigns.entrySet().iterator();
            while (signs.hasNext()) {
                var entry = signs.next();
                var world = server.getWorld(entry.getKey().getDimension());
                if (world != null && world.isChunkLoaded(entry.getKey().getPos())) {
                    writeSign(world, entry.getKey().getPos(), entry.getValue(), false);
                    signs.remove(); data.markDirty();
                }
            }
            for (var player : server.getPlayerManager().getPlayerList()) {
                if (server.getTicks() % 20 == 0) tick(player);
                else {
                    var claim = claim(player);
                    if (claim != null) DrakeRoaming.tick(player, claim);
                }
            }
        });
    }

    /** Defer chunk-load callbacks to the existing sign flush, avoiding a reentrant chunk lookup. */
    public void queueSign(GlobalPos pos, String name) { pendingSigns.put(pos, name); markDirty(); }

    private void updateSign(MinecraftServer server, GlobalPos pos, String name, boolean create) {
        var world = server.getWorld(pos.getDimension());
        if (world != null && world.isChunkLoaded(pos.getPos())) {
            writeSign(world, pos.getPos(), name, create);
            pendingSigns.remove(pos);
        } else pendingSigns.put(pos, name);
    }

    public static void writeSign(World world, BlockPos pos, String name, boolean create) {
        if (create && world.isAir(pos) && world.getBlockState(pos.down()).isSolidBlock(world, pos.down()))
            world.setBlockState(pos, Blocks.DARK_OAK_SIGN.getDefaultState().with(SignBlock.ROTATION, 8), 3);
        if (world.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            var text = new SignText().withMessage(1, Text.literal(name));
            sign.setText(text, true); sign.setText(text, false);
            sign.markDirty();
        }
    }

    public static void restoreSign(ServerWorld world, DrakeStablePiece stable, BlockPos pos) {
        var data = get(world.getServer());
        for (var claim : data.mounts.values()) if (claim.matches(world, stable) && claim.sign().equals(pos)) {
            writeSign(world, pos, claim.name, false);
            return;
        }
        for (int stall = 0; stall < stable.stallCount(); stall++) if (stable.sign(stall).equals(pos)) {
            boolean vacant = data.vacantResidents.contains(GlobalPos.create(world.getRegistryKey(), pos));
            String purchased = MountMarket.get(world.getServer()).name(world, stable, stall);
            writeSign(world, pos, !purchased.isEmpty() ? purchased : !vacant && stall < stable.residentCount() ? stable.name(stall) : "", false);
            return;
        }
    }

    public static DrakeOutpostOwnership read(NbtCompound nbt) {
        var data = new DrakeOutpostOwnership();
        for (var element : nbt.getList("ConfiscationDepots", NbtElement.COMPOUND_TYPE)) {
            var tag = (NbtCompound)element;
            var storage = DrakeConfiscationStorage.read(tag);
            if (storage == null) continue;
            var box = storage.stable;
            data.confiscationDepots.put(GlobalPos.create(RegistryKey.of(RegistryKeys.WORLD, new Identifier(tag.getString("World"))),
                    new BlockPos(box.getMinX(), box.getMinY(), box.getMinZ())), storage);
        }
        for (var element : nbt.getList("VacantResidents", NbtElement.COMPOUND_TYPE)) {
            var tag = (NbtCompound)element;
            data.vacantResidents.add(GlobalPos.create(RegistryKey.of(RegistryKeys.WORLD, new Identifier(tag.getString("World"))),
                    BlockPos.fromLong(tag.getLong("Pos"))));
        }
        for (var element : nbt.getList("Introductions", NbtElement.COMPOUND_TYPE)) {
            var tag = (NbtCompound)element;
            if (tag.containsUuid("Player")) data.introductions.computeIfAbsent(tag.getUuid("Player"), id -> new java.util.LinkedHashSet<>())
                    .add(GlobalPos.create(RegistryKey.of(RegistryKeys.WORLD, new Identifier(tag.getString("World"))), BlockPos.fromLong(tag.getLong("Pos"))));
        }
        for (var element : nbt.getList("Mounts", NbtElement.COMPOUND_TYPE)) {
            var tag = (NbtCompound)element;
            int[] box = tag.getIntArray("Stable");
            if (box.length != 6 || !tag.containsUuid("Player")) continue;
            var claim = new Claim(RegistryKey.of(RegistryKeys.WORLD, new Identifier(tag.getString("World"))),
                    new BlockBox(box[0], box[1], box[2], box[3], box[4], box[5]), tag.getString("Name"));
            claim.nextMeal = tag.getLong("NextMeal");
            claim.nextCatalyst = tag.getLong("NextCatalyst");
            claim.escapeCatalystDue = tag.getBoolean("EscapeCatalystDue");
            claim.recruitOutsideSince = tag.contains("RecruitOutsideSince") ? tag.getLong("RecruitOutsideSince") : -1;
            claim.escapes = Math.max(0, tag.getInt("Escapes"));
            claim.tryingToEscape = tag.getBoolean("TryingToEscape");
            claim.collarIssued = tag.getBoolean("CollarIssued");
            if (tag.contains("Confiscation", NbtElement.COMPOUND_TYPE))
                claim.confiscation = DrakeConfiscation.State.read(tag.getCompound("Confiscation"));
            else claim.confiscation.initialDone = true; // Existing mounts do not receive a retroactive full inventory sweep.
            if (tag.contains("Stall")) claim.stallIndex = Math.max(0, Math.min(claim.stallIndex, tag.getInt("Stall")));
            claim.goodTicks = Math.max(0, tag.getInt("GoodTicks"));
            claim.lastAttendanceNight = tag.contains("AttendanceNight") ? tag.getLong("AttendanceNight") : Long.MIN_VALUE;
            claim.ritualHint = tag.getInt("RitualHint");
            if (!tag.contains("ServiceTarget")) {
                // Older saves used 1/2/3 for promise/80%/ready.
                if (claim.ritualHint == 2) claim.ritualHint = 80;
                else if (claim.ritualHint == 3) claim.ritualHint = 100;
            }
            int oldTarget = tag.contains("ServiceTarget") ? tag.getInt("ServiceTarget") : sscextras.events.rituals.RitualService.DEFAULT_TICKS;
            if (oldTarget != sscextras.config.SscExtrasConfig.soulbindingService().ticks()) claim.ritualHint = 0;
            claim.soulbound = tag.getBoolean("Soulbound");
            claim.soulboundStage = tag.contains("SoulboundStage") && tag.getInt("SoulboundStage") == 2 ? 2 : 3;
            claim.feral = tag.getBoolean("Feral");
            claim.shoeingViolations = tag.contains("ShoeingViolations")
                    ? Math.max(0, Math.min(DrakeStableMaintenance.SHOEING_VIOLATIONS, tag.getInt("ShoeingViolations")))
                    : tag.getBoolean("ShoeingDue") ? 1 : 0;
            claim.shoeingDue = tag.contains("ShoeingViolations") && tag.getBoolean("ShoeingDue");
            claim.awaitingRespawn = tag.getBoolean("AwaitingRespawn");
            claim.previousSpawn = tag.getCompound("PreviousSpawn").copy();
            if (tag.contains("Ritual", NbtElement.COMPOUND_TYPE)) {
                var checkpoint = DrakeRitualCheckpoint.read(tag.getCompound("Ritual"));
                claim.ritualCheckpoint = checkpoint;
                claim.ritualUnavailable = true;
                var type = DrakeRituals.get(checkpoint.type);
                if (type != null && checkpoint.supported()) {
                    try {
                        claim.ritualRun = type.create(checkpoint);
                        claim.ritualUnavailable = false;
                        claim.commandRitual = checkpoint.commanded ? type : null;
                    } catch (IllegalArgumentException invalidStage) {
                        org.slf4j.LoggerFactory.getLogger("ssc-extras").warn("Keeping unavailable ritual checkpoint {}: {}",
                                checkpoint.type, invalidStage.getMessage());
                    }
                }
            }
            if (oldTarget != sscextras.config.SscExtrasConfig.soulbindingService().ticks()
                    && claim.goodTicks < sscextras.config.SscExtrasConfig.soulbindingService().ticks()
                    && claim.ritualRun != null && claim.ritualTicks() == 0 && claim.commandRitual == null
                    && claim.ritualCheckpoint.type.equals(DrakeRituals.SOULBINDING.command())
                    && claim.ritualCheckpoint.catalystsFed() == 0) {
                // A queued, unstarted ceremony must meet the new requirement; begun rituals retain their checkpoint.
                claim.ritualCheckpoint = null; claim.ritualRun = null;
            }
            data.mounts.put(tag.getUuid("Player"), claim);
        }
        for (var element : nbt.getList("Signs", NbtElement.COMPOUND_TYPE)) {
            var tag = (NbtCompound)element;
            data.pendingSigns.put(GlobalPos.create(RegistryKey.of(RegistryKeys.WORLD, new Identifier(tag.getString("World"))),
                    BlockPos.fromLong(tag.getLong("Pos"))), tag.getString("Name"));
        }
        return data;
    }

    @Override public NbtCompound writeNbt(NbtCompound nbt) {
        var mounts = new NbtList();
        this.mounts.forEach((id, claim) -> {
            var tag = new NbtCompound(); tag.putUuid("Player", id); tag.putString("World", claim.world.getValue().toString());
            var box = claim.stable;
            tag.putIntArray("Stable", new int[]{box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ()});
            tag.putString("Name", claim.name); tag.putLong("NextMeal", claim.nextMeal);
            tag.putLong("NextCatalyst", claim.nextCatalyst); tag.putLong("RecruitOutsideSince", claim.recruitOutsideSince);
            tag.putBoolean("EscapeCatalystDue", claim.escapeCatalystDue);
            tag.putInt("Escapes", claim.escapes); tag.putBoolean("TryingToEscape", claim.tryingToEscape);
            tag.putBoolean("CollarIssued", claim.collarIssued);
            tag.put("Confiscation", claim.confiscation.write());
            tag.putInt("Stall", claim.stallIndex); tag.putInt("GoodTicks", claim.goodTicks); tag.putInt("RitualHint", claim.ritualHint);
            tag.putInt("ServiceTarget", sscextras.config.SscExtrasConfig.soulbindingService().ticks());
            tag.putLong("AttendanceNight", claim.lastAttendanceNight);
            tag.putBoolean("Soulbound", claim.soulbound); tag.putBoolean("AwaitingRespawn", claim.awaitingRespawn);
            tag.putInt("SoulboundStage", claim.soulboundStage);
            tag.putBoolean("Feral", claim.feral);
            tag.putBoolean("ShoeingDue", claim.shoeingDue);
            tag.putInt("ShoeingViolations", claim.shoeingViolations);
            if (claim.ritualCheckpoint != null) tag.put("Ritual", claim.ritualCheckpoint.write());
            tag.put("PreviousSpawn", claim.previousSpawn.copy()); mounts.add(tag);
        });
        var signs = new NbtList();
        pendingSigns.forEach((pos, name) -> {
            var tag = new NbtCompound(); tag.putString("World", pos.getDimension().getValue().toString());
            tag.putLong("Pos", pos.getPos().asLong()); tag.putString("Name", name); signs.add(tag);
        });
        var introductions = new NbtList();
        this.introductions.forEach((id, sites) -> sites.forEach(site -> {
            var tag = new NbtCompound(); tag.putUuid("Player", id);
            tag.putString("World", site.getDimension().getValue().toString()); tag.putLong("Pos", site.getPos().asLong());
            introductions.add(tag);
        }));
        var vacancies = new NbtList();
        vacantResidents.forEach(pos -> {
            var tag = new NbtCompound(); tag.putString("World", pos.getDimension().getValue().toString());
            tag.putLong("Pos", pos.getPos().asLong()); vacancies.add(tag);
        });
        nbt.put("VacantResidents", vacancies);
        var depots = new NbtList();
        confiscationDepots.forEach((key, depot) -> {
            var tag = depot.write(); tag.putString("World", key.getDimension().getValue().toString()); depots.add(tag);
        });
        nbt.put("ConfiscationDepots", depots);
        nbt.put("Mounts", mounts); nbt.put("Signs", signs); nbt.put("Introductions", introductions); return nbt;
    }
}
