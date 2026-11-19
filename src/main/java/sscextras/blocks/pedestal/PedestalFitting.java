package sscextras.blocks.pedestal;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import sscextras.events.NpcEvent;
import sscextras.events.farm.FarmPresentation;
import sscextras.entities.player.*;
import sscextras.events.rituals.RitualView;
import sscextras.items.trainer.*;

/** Shared physical pedestal hold and seven fitting actions; callers own admission, timing and saved progress. */
public final class PedestalFitting implements AutoCloseable {
    private final ServerPlayerEntity player;
    private final Identifier source;
    private final NpcEvent owner;
    private PlayerControl.Handle control;
    private PlayerStance.Request stance;
    private int extension;
    private boolean presented;

    public PedestalFitting(ServerPlayerEntity player, Identifier source, NpcEvent owner) {
        this.player = player; this.source = source; this.owner = owner;
    }
    public boolean active() { return control != null && control.active(); }
    public boolean extended() { return extension >= 40; }
    public boolean hold(BlockPos home, int action, int actionTicks, boolean cursed) {
        var world = player.getServerWorld();
        if (!DrakePedestal.intact(world, home)) return false;
        var center = DrakePedestal.position(home, world.getBlockState(home));
        float yaw = world.getBlockState(home).get(DrakePedestal.FACING).asRotation();
        if (!active()) {
            close();
            if (RitualView.active(player)) return false;
            stance = PlayerStance.request(player, source, PlayerStance.Stance.QUADRUPEDAL);
            control = PlayerControl.tryStart(player, source, () -> new PlayerBrain() {
                public net.minecraft.world.World world() { return world; }
                public Vec3d movement() { return Vec3d.ZERO; }
                public void think() { position(center, yaw); }
                public void stop() { }
                public boolean retainOnFormChange() {
                    return sscextras.items.morph.Stretchers.originalBody(player) || sscextras.entities.drakes.EarthenDrake.stage(player) >= 0;
                }
            }, 0);
            if (control == null) { close(); return false; }
            position(center, yaw); PlayerControl.syncPosition(player);
        }
        position(center, yaw);
        FarmPresentation.fitting(player, Math.min(40, ++extension), action, actionTicks, cursed);
        presented = true;
        RitualView.begin(player, owner);
        return true;
    }
    private void position(Vec3d center, float yaw) {
        player.setPosition(center); player.setVelocity(Vec3d.ZERO); player.setOnGround(true); player.fallDistance = 0;
        player.setYaw(yaw); player.prevYaw = yaw; player.setPitch(0); player.prevPitch = 0;
        player.bodyYaw = player.prevBodyYaw = player.headYaw = player.prevHeadYaw = yaw;
    }
    public static int pieceIndex(int action) { return action < 2 ? 0 : action < 4 ? 1 : action - 2; }
    public static boolean present(PlayerEntity player, int action) {
        return action >= 0 && action < 7 && present(player, TrainingSetKind.DRAKE.pieces().get(pieceIndex(action)));
    }
    public static boolean present(PlayerEntity player, TrainingSetKind.Piece piece) {
        return piece.item().complete(player, piece.location()) || piece.item().equipped(player).stream()
                .anyMatch(worn -> worn.location().equals(piece.location()));
    }
    public static List<ItemStack> missing(ServerPlayerEntity player) {
        var supply = TrainingSetKind.DRAKE.createStacks();
        for (int i = 0; i < supply.size(); i++) if (present(player, TrainingSetKind.DRAKE.pieces().get(i))) supply.set(i, ItemStack.EMPTY);
        return supply;
    }
    /** Paired accessories commit after both physical limb actions; all writes reuse native TrainerLoot fitting. */
    public static boolean fit(ServerPlayerEntity player, int action, Consumer<ItemStack> displaced) {
        if (action < 0 || action >= 7) return false;
        if (action == 0 || action == 2) return true;
        int index = pieceIndex(action);
        var piece = TrainingSetKind.DRAKE.pieces().get(index);
        if (present(player, piece)) return true;
        var supply = TrainingSetKind.DRAKE.createStacks();
        for (int i = 0; i < supply.size(); i++) if (i != index) supply.set(i, ItemStack.EMPTY);
        return TrainerLoot.equipFromMob(player, TrainingSetKind.DRAKE, supply, displaced) && present(player, piece);
    }
    @Override public void close() {
        if (control != null && control.active()) control.close(); control = null;
        if (stance != null) stance.close(); stance = null;
        if (presented) ((FarmPresentation)player).sscExtras$fitting(0);
        presented = false; extension = 0;
        RitualView.end(player, owner);
    }
}
