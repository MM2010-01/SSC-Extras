package sscextras.items.inventory;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import sscextras.entities.guardian.GuardianCores;
import sscextras.items.statue.StatueCrates;

/** One content scan for physical cores and statues, without caching their world records. */
public final class TrackedItemLocations {
    private TrackedItemLocations() { }
    /** A confirmed destructive operation (including /clear). Ordinary item transfers must not call this. */
    public static void destroyed(ItemStack stack, net.minecraft.server.MinecraftServer server) {
        GuardianCores.destroyed(stack, server);
        StatueCrates.destroyed(stack, server);
    }
    private static final class Scans {
        static final NestedItemStacks.Identity CORE = new NestedItemStacks.Identity(GuardianCores.CORE, "GuardianCore");
        static final NestedItemStacks.Identity STATUE = new NestedItemStacks.Identity(StatueCrates.ITEM, "StatueCrate");
        static final NestedItemStacks.IdentityScanner SCANNER = new NestedItemStacks.IdentityScanner(CORE, STATUE);
    }
    /** Each client needs its own snapshot cache, separate from an integrated server's inventory scans. */
    public static NestedItemStacks.IdentityScanner coreScanner() {
        return new NestedItemStacks.IdentityScanner(Scans.CORE);
    }
    /** Server-side identity lookup with the same nested inventory rules as carried item tracking. */
    public static boolean containsCore(ItemStack stack, java.util.UUID id) {
        for (var found : Scans.SCANNER.scan(stack))
            if (found.type() == Scans.CORE && found.id().equals(id)) return true;
        return false;
    }
    public static void observe(ItemStack stack, Entity holder, String location, boolean cores, boolean statues) {
        if (holder.getWorld().isClient || !cores && !statues) return;
        for (var found : Scans.SCANNER.scan(stack)) {
            if (cores && found.type() == Scans.CORE) {
                if (holder instanceof ItemEntity item) item.setNeverDespawn();
                GuardianCores.observeIdentity(found.id(), holder, location, stack);
            } else if (statues && found.type() == Scans.STATUE) StatueCrates.observeIdentity(found.id(), holder);
        }
    }
    public static void observe(ItemStack stack, Entity holder) {
        if (!(holder.getWorld() instanceof net.minecraft.server.world.ServerWorld world)) return;
        observe(stack, holder, holder instanceof ItemEntity ? "item" : "entity",
                holder instanceof ItemEntity || !sscextras.events.guardian.GuardianWorldState.get(world.getServer()).cores.isEmpty(),
                !sscextras.items.statue.StatueWorldState.get(world.getServer()).isEmpty());
    }
}
