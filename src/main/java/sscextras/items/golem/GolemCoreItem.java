package sscextras.items.golem;

import sscextras.entities.golem.Golem;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.world.World;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import sscextras.structures.farm.FarmSite;
import java.util.UUID;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import sscextras.items.collar.CollarSlots;
import java.util.List;
import sscextras.entities.guardian.GuardianCombat;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.RuneboundGuardian;

public final class GolemCoreItem extends AccessoryItem {
    // Keep the original resident designation field. An optional type identifies other NPC sockets.
    private static final String RESIDENT_NAME = "FarmGuardianName";
    public GolemCoreItem() { super(new Settings().maxCount(1)); }
    @Override public boolean canEquip(ItemStack stack, LivingEntity entity, SlotData slot) {
        var id = GuardianCores.id(stack);
        return entity instanceof PlayerEntity player && id != null && CollarSlots.isActive(slot)
                && (slot.slot().getPath().equals("core") || slot.slot().getPath().equals("chest/core"))
                && (id.equals(RuneboundGuardian.state(player).loadingCoreId)
                    || Golem.hasCoreSocket(player) && !GuardianCombat.locked(player)
                        && (player.getWorld().isClient || GuardianCores.valid(player.getServer(), stack)));
    }
    @Override public boolean canUnequip(ItemStack stack, LivingEntity entity, SlotData slot) { return true; }
    public static boolean abandoned(ItemStack stack) { return stack.hasNbt() && stack.getNbt().getBoolean("Abandoned"); }
    public static ItemStack resident(EntityType<?> type, Text designation) {
        var stack = new ItemStack(GuardianCores.CORE);
        var tag = stack.getOrCreateNbt();
        if (type != GuardianCores.SHELL) tag.putString("ResidentType", Registries.ENTITY_TYPE.getId(type).toString());
        tag.putString(RESIDENT_NAME, Text.Serializer.toJson(designation));
        return stack;
    }
    public record Post(FarmSite farm, BlockPos home, UUID body) { }
    public static void markPost(ItemStack stack, FarmSite farm, net.minecraft.util.math.GlobalPos post, UUID body) {
        var tag = stack.getOrCreateSubNbt("FarmPost");
        tag.putString("World", post.getDimension().getValue().toString());
        tag.putLong("Farm", farm.origin().asLong()); tag.putLong("Home", post.getPos().asLong()); tag.putUuid("Body", body);
    }
    public static Post post(ItemStack stack, ServerWorld world) {
        var tag = stack.getSubNbt("FarmPost");
        if (tag == null || !tag.containsUuid("Body") || !tag.contains("Farm") || !tag.contains("Home")
                || !world.getRegistryKey().getValue().toString().equals(tag.getString("World")) || residentName(stack, GuardianCores.SHELL) == null) return null;
        return new Post(new FarmSite(BlockPos.fromLong(tag.getLong("Farm"))), BlockPos.fromLong(tag.getLong("Home")), tag.getUuid("Body"));
    }
    public static Text residentName(ItemStack stack, EntityType<?> type) {
        var tag = stack.getNbt();
        if (!stack.isOf(GuardianCores.CORE) || tag == null || !tag.contains(RESIDENT_NAME)
                || GuardianCores.id(stack) != null || abandoned(stack)) return null;
        if (type != null) {
            var socket = tag.contains("ResidentType") ? tag.getString("ResidentType") : Registries.ENTITY_TYPE.getId(GuardianCores.SHELL).toString();
            if (!socket.equals(Registries.ENTITY_TYPE.getId(type).toString())) return null;
        }
        try { return Text.Serializer.fromJson(tag.getString(RESIDENT_NAME)); }
        catch (com.google.gson.JsonParseException invalidName) { return null; }
    }
    @Override public Text getName(ItemStack stack) {
        if (abandoned(stack)) return Text.translatable("item.ssc-extras.abandoned_golem_core");
        var resident = residentName(stack, null);
        if (resident != null) return Text.translatable("item.ssc-extras.farm_guardian_core", resident);
        return stack.hasNbt() && stack.getNbt().contains("GuardianName")
                ? Text.translatable("item.ssc-extras.named_golem_core", stack.getNbt().getString("GuardianName")) : super.getName(stack);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable(abandoned(stack)
                ? "tooltip.ssc-extras.abandoned_golem_core" : "tooltip.ssc-extras.golem_core"));
    }
    @Override public boolean hasGlint(ItemStack stack) { return GuardianCores.id(stack) != null && !abandoned(stack); }
}
