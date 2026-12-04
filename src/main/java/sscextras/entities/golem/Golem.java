package sscextras.entities.golem;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import org.jetbrains.annotations.Nullable;
import sscextras.entities.guardian.RuneboundGuardian;

/** The live body of an SSCExtras golem. Form definitions supply player policy, never per-player state. */
public interface Golem {
    @Nullable
    static Golem of(@Nullable Entity entity) {
        if (entity instanceof Golem golem) return golem;
        if (entity instanceof PlayerEntity player && AbstractGolemForm.stage(player) >= 0)
            return RuneboundGuardian.state(player);
        return null;
    }

    static boolean usesEnergy(Entity entity) {
        var golem = of(entity);
        return golem != null && golem.energyCapacity() > 0;
    }

    static boolean hasCoreSocket(Entity entity) {
        var golem = of(entity);
        return golem != null && golem.hasCoreSocket();
    }

    boolean drake();
    boolean eyeless();
    void eyeless(boolean value);
    boolean hasCoreSocket();
    boolean corePresent();
    /** Whether an empty socket is accessible for a physical core right now. */
    default boolean canFillSocket() { return hasCoreSocket() && !corePresent(); }
    /** The actual installed stack on the server. Treat the returned reference as read-only. */
    ItemStack installedCore();
    boolean canChiselCore();
    boolean chiselCore(ServerPlayerEntity actor);
    /** Offer one physical core. Only an accepting body consumes it. */
    boolean insertCore(ItemStack offered);

    /** A physical statue that can be frozen or crated. The body's own rest and power rules decide. */
    default boolean statue() { return false; }
    double energy();
    double energyCapacity();
    default double energyFraction() {
        double capacity = energyCapacity();
        return capacity > 0 ? net.minecraft.util.math.MathHelper.clamp(energy() / capacity, 0, 1) : 0;
    }
    /** Server-side reserve operations. The body retains its capacity, costs and synchronization policy. */
    boolean chargeEnergy(double amount);
    void spendEnergy(double amount);
}
