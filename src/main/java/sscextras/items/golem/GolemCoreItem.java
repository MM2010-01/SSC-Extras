package sscextras.items.golem;

import java.util.List;
import java.util.UUID;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem;
import org.jetbrains.annotations.Nullable;
import sscextras.entities.golem.Golem;
import sscextras.entities.golem.GolemDesignations;
import sscextras.entities.guardian.GuardianCombat;
import sscextras.entities.guardian.GuardianCores;
import sscextras.entities.guardian.RuneboundGuardian;
import sscextras.items.collar.CollarSlots;
import sscextras.structures.farm.FarmSite;

public final class GolemCoreItem extends AccessoryItem {
    private static final String RESIDENT_NAME = "FarmGuardianName";
    private static final String AI = "GolemAI";
    public static final Identifier GUARDIAN_AI = new Identifier("ssc-extras", "guardian");
    public static final String VILLAGE_NAME = "entity.ssc-extras.guardian.designation";
    public static final String FARM_NAME = "entity.ssc-extras.farm_guardian";
    public static final String WORKER_NAME = "entity.ssc-extras.drake_worker.designation";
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
    @Override public ItemStack getDefaultStack() { return aiCore(GUARDIAN_AI, null, new NbtCompound()); }

    /** The namespaced controller and its private saved data travel with this physical cube. */
    public static ItemStack aiCore(Identifier controller, @Nullable Text name, NbtCompound data) {
        var stack = new ItemStack(GuardianCores.CORE);
        var ai = stack.getOrCreateSubNbt(AI);
        ai.putString("Type", controller.toString());
        if (name != null) ai.putString("Designation", Text.Serializer.toJson(name));
        if (!data.isEmpty()) ai.put("Data", data.copy());
        return stack;
    }
    private static Identifier nativeAi(EntityType<?> type) {
        return type == GuardianCores.SHELL ? GUARDIAN_AI : Registries.ENTITY_TYPE.getId(type);
    }
    @Nullable public static Identifier aiType(ItemStack stack) {
        if (!stack.isOf(GuardianCores.CORE) || GuardianCores.id(stack) != null || abandoned(stack)) return null;
        var tag = stack.getNbt();
        if (tag != null && (tag.contains("GuardianCore") || tag.contains("SoulOwner"))) return null;
        if (tag != null && tag.contains(AI)) {
            var ai = tag.getCompound(AI);
            String type = ai.getString("Type");
            return type.isBlank() ? null : Identifier.tryParse(type);
        }
        if (tag != null && tag.contains("ResidentType")) {
            var old = Identifier.tryParse(tag.getString("ResidentType"));
            return Registries.ENTITY_TYPE.getId(GuardianCores.SHELL).equals(old) ? GUARDIAN_AI : old;
        }
        // Older resident cubes and the untagged active item both contain the default Guardian controller.
        return GUARDIAN_AI;
    }
    public static boolean controls(ItemStack stack, EntityType<?> type) {
        return nativeAi(type).equals(aiType(stack));
    }
    public static NbtCompound aiData(ItemStack stack) {
        var ai = stack.getSubNbt(AI);
        return ai == null ? new NbtCompound() : ai.getCompound("Data").copy();
    }
    public static void setAiData(ItemStack stack, NbtCompound data) {
        stack.getOrCreateSubNbt(AI).put("Data", data.copy());
    }
    public static ItemStack resident(EntityType<?> type, Text designation) {
        return aiCore(nativeAi(type), designation, new NbtCompound());
    }
    @Nullable private static Text designation(ItemStack stack) {
        var ai = stack.getSubNbt(AI);
        String json = ai != null ? ai.getString("Designation") : stack.hasNbt() ? stack.getNbt().getString(RESIDENT_NAME) : "";
        if (json.isEmpty()) return null;
        try { return Text.Serializer.fromJson(json); }
        catch (com.google.gson.JsonParseException invalidName) { return null; }
    }
    /** Commission a resident on the server. Identity and designation follow the core to the next body. */
    public static Text numberResident(ItemStack stack, ServerWorld world, Random random, String role, boolean changeRole) {
        var controller = java.util.Objects.requireNonNull(aiType(stack));
        var previous = designation(stack);
        var ai = stack.getOrCreateSubNbt(AI);
        ai.putString("Type", controller.toString());
        if (!ai.containsUuid("Identity")) ai.putUuid("Identity", UUID.randomUUID());
        String preferred = ai.getString("Serial");
        if (preferred.isEmpty() && previous != null) {
            preferred = previous.getContent() instanceof TranslatableTextContent text && text.getArgs().length == 1
                    ? text.getArgs()[0].toString() : previous.getString();
        }
        String serial = GolemDesignations.reserve(world.getServer(), ai.getUuid("Identity"), preferred, random);
        Text name = previous;
        String key = previous != null && previous.getContent() instanceof TranslatableTextContent text ? text.getKey() : "";
        boolean numbered = key.equals(FARM_NAME) || key.equals(WORKER_NAME) || key.equals(VILLAGE_NAME);
        if (changeRole || previous == null || numbered || key.equals("entity.ssc-extras.village_guardian")
                || key.equals("entity.ssc-extras.drake_worker") || key.equals("entity.ssc-extras.guardian_sentry")) {
            if (!changeRole && numbered) role = key;
            name = Text.translatable(role, serial);
        }
        ai.putString("Serial", serial);
        ai.putString("Designation", Text.Serializer.toJson(name));
        stack.removeSubNbt(RESIDENT_NAME);
        stack.removeSubNbt("ResidentType");
        return name;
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
                || !world.getRegistryKey().getValue().toString().equals(tag.getString("World")) || !controls(stack, GuardianCores.SHELL)) return null;
        return new Post(new FarmSite(BlockPos.fromLong(tag.getLong("Farm"))), BlockPos.fromLong(tag.getLong("Home")), tag.getUuid("Body"));
    }
    public static Text residentName(ItemStack stack, EntityType<?> type) {
        var controller = aiType(stack);
        if (controller == null || type != null && !controller.equals(nativeAi(type))) return null;
        var name = designation(stack);
        if (name != null) return name;
        return GUARDIAN_AI.equals(controller) ? Text.translatable("entity.ssc-extras.village_guardian") :
                Text.translatableWithFallback(controller.toTranslationKey("entity"), controller.toString());
    }
    @Override public Text getName(ItemStack stack) {
        if (abandoned(stack)) return super.getName(stack);
        Text occupant = residentName(stack, null);
        if (GuardianCores.id(stack) != null) {
            String name = stack.getNbt().getString("GuardianName");
            String serial = GolemDesignations.serial(name);
            if (!serial.isEmpty() && name.equals("Guardian #" + serial)) occupant = Text.translatable(VILLAGE_NAME, serial);
            else if (!serial.isEmpty() && name.equals("Drake #" + serial)) occupant = Text.translatable("entity.ssc-extras.drake.designation", serial);
            else occupant = name.isEmpty() ? Text.translatable("entity.minecraft.player") : Text.literal(name);
        }
        return occupant == null ? super.getName(stack) : Text.translatable("item.ssc-extras.named_golem_core", occupant);
    }
    @Override public void appendTooltip(ItemStack stack, World world, List<Text> lines, TooltipContext context) {
        lines.add(Text.translatable(abandoned(stack)
                ? "tooltip.ssc-extras.abandoned_golem_core" : "tooltip.ssc-extras.golem_core"));
    }
    @Override public boolean hasGlint(ItemStack stack) {
        return !abandoned(stack) && (GuardianCores.id(stack) != null || aiType(stack) != null);
    }
}
