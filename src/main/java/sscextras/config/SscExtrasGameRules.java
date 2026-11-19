package sscextras.config;

import java.util.Set;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.world.GameRules;

public final class SscExtrasGameRules {
    public static final Identifier CONDITIONER_RULES_SYNC = new Identifier("ssc-extras", "conditioner_rules");
    private static boolean clientOnlyUncursedCraftConditioner = true, clientOnlyUncursedUseConditioner;
    public static final GameRules.Key<GameRules.BooleanRule> ONLY_UNCURSED_CRAFT_CONDITIONER = GameRuleRegistry.register(
            "OnlyUncursedCanCraftDietConditioner", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true,
                    (server, rule) -> refreshConditionerRules(server)));
    public static final GameRules.Key<GameRules.BooleanRule> ONLY_UNCURSED_USE_CONDITIONER = GameRuleRegistry.register(
            "OnlyUncursedCanUseDietConditioner", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(false,
                    (server, rule) -> refreshConditionerRules(server)));
    public static final Identifier TRANSFORMATION_BLACKOUT_SYNC = new Identifier("ssc-extras", "transformation_blackout");
    public static final Identifier PERMANENT_PROGRESSION_SYNC = new Identifier("ssc-extras", "permanent_progression");
    public static final Identifier INT_SYSTEM_SYNC = new Identifier("ssc-extras", "int_system");
    public static final Identifier ANATOMY_GROWTH_SYNC = new Identifier("ssc-extras", "anatomy_growth");
    private static Set<String> clientClawGrowthWhitelist = Set.of(), clientPawpadGrowthWhitelist = Set.of();
    private static boolean clientIntSystemEnabled = true;
    private static boolean clientPermanentProgressionUnlocked = true;
    private static Set<Identifier> clientPermanentProgressionExceptions = Set.of();
    public static final GameRules.Key<GameRules.BooleanRule> CURSED_LOOT_AUTO_EQUIP_CURSED = GameRuleRegistry.register(
            "CursedLootAutoEquipForCursedPlayers", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanRule> CURSED_LOOT_AUTO_EQUIP_UNCURSED = GameRuleRegistry.register(
            "CursedLootAutoEquipForUncursedPlayers", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanRule> PILLAGER_RECRUIT_DRAKE = GameRuleRegistry.register(
            "PillagerMountRecruitingForDrake", GameRules.Category.MOBS, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanRule> PILLAGER_RECRUIT_UNCURSED = GameRuleRegistry.register(
            "PillagerMountRecruitingForUncursed", GameRules.Category.MOBS, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanRule> REMOVE_BLACKOUT_DURING_TRANSFORMATION = GameRuleRegistry.register(
            "RemoveBlackoutDuringTransformation", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true,
                    (server, rule) -> server.getPlayerManager().getPlayerList().forEach(player -> syncBlackoutRule(player, rule.get()))));
    public static final GameRules.Key<GameRules.BooleanRule> UNLOCKED_PERMANENT_FORM_PROGRESSION_FOR_OTHER_FORMS = GameRuleRegistry.register(
            "UnlockedPermanentFormProgressionForOtherForms", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true,
                    (server, rule) -> server.getPlayerManager().getPlayerList().forEach(player -> syncPermanentProgression(player, rule.get()))));
    public static final GameRules.Key<GameRules.BooleanRule> UNLOCKED_PERMANENT_FORM_REVERSION = GameRuleRegistry.register(
            "UnlockedPermanentFormReversion", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanRule> ENABLE_INT_SYSTEM = GameRuleRegistry.register(
            "EnableINTSystem", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true,
                    (server, rule) -> server.getPlayerManager().getPlayerList().forEach(player -> {
                        syncIntSystem(player, rule.get());
                        player.clearActiveItem(); player.closeHandledScreen();
                        sscextras.entities.player.PlayerMind.refresh(player);
                        player.playerScreenHandler.onContentChanged(player.getInventory());
                    })));
    public static final GameRules.Key<GameRules.BooleanRule> INSTINCT_GAIN_INT_DRAIN = GameRuleRegistry.register(
            "InstinctGainINTDrain", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(true));
    public static final GameRules.Key<GameRules.BooleanRule> PERMANENT_FORM_INT_DRAIN = GameRuleRegistry.register(
            "PermanentFormINTDrain", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(false));
    // These requested rule names use true for inheritance and false for reset.
    public static final GameRules.Key<GameRules.BooleanRule> RESPAWN_RESET_INT = GameRuleRegistry.register(
            "RespawnResetINT", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(false));
    public static final GameRules.Key<GameRules.BooleanRule> RESPAWN_RESET_QUAD = GameRuleRegistry.register(
            "RespawnResetQUAD", GameRules.Category.PLAYER, GameRuleFactory.createBooleanRule(false));

    private SscExtrasGameRules() { }

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            var rules = handler.player.getWorld().getGameRules();
            syncBlackoutRule(handler.player, rules.getBoolean(REMOVE_BLACKOUT_DURING_TRANSFORMATION));
            syncPermanentProgression(handler.player, rules.getBoolean(UNLOCKED_PERMANENT_FORM_PROGRESSION_FOR_OTHER_FORMS));
            syncIntSystem(handler.player, rules.getBoolean(ENABLE_INT_SYSTEM));
            syncGrowthWhitelists(handler.player);
            syncConditionerRules(handler.player);
        });
    }

    public static boolean onlyUncursedCraftConditioner(PlayerEntity player) {
        return player.getWorld().isClient ? clientOnlyUncursedCraftConditioner : player.getWorld().getGameRules().getBoolean(ONLY_UNCURSED_CRAFT_CONDITIONER);
    }
    public static boolean onlyUncursedUseConditioner(PlayerEntity player) {
        return player.getWorld().isClient ? clientOnlyUncursedUseConditioner : player.getWorld().getGameRules().getBoolean(ONLY_UNCURSED_USE_CONDITIONER);
    }
    public static void setClientConditionerRules(boolean craft, boolean use) {
        clientOnlyUncursedCraftConditioner = craft; clientOnlyUncursedUseConditioner = use;
    }
    private static void syncConditionerRules(ServerPlayerEntity player) {
        var packet = PacketByteBufs.create();
        packet.writeBoolean(onlyUncursedCraftConditioner(player)); packet.writeBoolean(onlyUncursedUseConditioner(player));
        ServerPlayNetworking.send(player, CONDITIONER_RULES_SYNC, packet);
    }
    private static void refreshConditionerRules(net.minecraft.server.MinecraftServer server) {
        for (var player : server.getPlayerManager().getPlayerList()) {
            syncConditionerRules(player); sscextras.items.diet.ConditionerItem.refreshAccess(player);
        }
    }

    public static boolean intSystemEnabled(PlayerEntity player) {
        return player.getWorld().isClient ? clientIntSystemEnabled : player.getWorld().getGameRules().getBoolean(ENABLE_INT_SYSTEM);
    }

    public static void setClientIntSystem(boolean enabled) { clientIntSystemEnabled = enabled; }

    public static boolean clawGrowthWhitelisted(PlayerEntity player) {
        return (player.getWorld().isClient ? clientClawGrowthWhitelist : SscExtrasConfig.clawGrowthWhitelist())
                .contains(net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player).getFormID().toString());
    }

    public static boolean pawpadGrowthWhitelisted(PlayerEntity player) {
        return (player.getWorld().isClient ? clientPawpadGrowthWhitelist : SscExtrasConfig.pawpadGrowthWhitelist())
                .contains(net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils.getPlayerForm(player).getFormID().toString());
    }

    public static void setClientGrowthWhitelists(Set<String> claws, Set<String> pads) {
        clientClawGrowthWhitelist = Set.copyOf(claws);
        clientPawpadGrowthWhitelist = Set.copyOf(pads);
    }

    private static void syncGrowthWhitelists(ServerPlayerEntity player) {
        var packet = PacketByteBufs.create();
        packet.writeCollection(SscExtrasConfig.clawGrowthWhitelist(), (buf, id) -> buf.writeString(id));
        packet.writeCollection(SscExtrasConfig.pawpadGrowthWhitelist(), (buf, id) -> buf.writeString(id));
        ServerPlayNetworking.send(player, ANATOMY_GROWTH_SYNC, packet);
    }

    private static void syncIntSystem(ServerPlayerEntity player, boolean enabled) {
        var packet = PacketByteBufs.create(); packet.writeBoolean(enabled);
        ServerPlayNetworking.send(player, INT_SYSTEM_SYNC, packet);
    }

    public static boolean permanentProgressionUnlocked(PlayerEntity player, Identifier form) {
        return player.getWorld().isClient
                ? clientPermanentProgressionUnlocked || clientPermanentProgressionExceptions.contains(form)
                : player.getWorld().getGameRules().getBoolean(UNLOCKED_PERMANENT_FORM_PROGRESSION_FOR_OTHER_FORMS)
                        || SscExtrasConfig.permanentFormProgressionExceptions().contains(form);
    }

    public static void setClientPermanentProgression(boolean unlocked, Set<Identifier> exceptions) {
        clientPermanentProgressionUnlocked = unlocked;
        clientPermanentProgressionExceptions = Set.copyOf(exceptions);
    }

    private static void syncPermanentProgression(ServerPlayerEntity player, boolean unlocked) {
        var packet = PacketByteBufs.create();
        packet.writeBoolean(unlocked);
        packet.writeCollection(SscExtrasConfig.permanentFormProgressionExceptions(), (buf, id) -> buf.writeIdentifier(id));
        ServerPlayNetworking.send(player, PERMANENT_PROGRESSION_SYNC, packet);
    }

    private static void syncBlackoutRule(ServerPlayerEntity player, boolean removeBlackout) {
        var packet = PacketByteBufs.create();
        packet.writeBoolean(removeBlackout);
        ServerPlayNetworking.send(player, TRANSFORMATION_BLACKOUT_SYNC, packet);
    }
}
