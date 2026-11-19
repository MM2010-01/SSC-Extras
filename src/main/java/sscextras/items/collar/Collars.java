package sscextras.items.collar;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialRecipeSerializer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.screen.slot.Slot;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.random.Random;
import net.minecraft.text.Text;
import net.onixary.shapeShifterCurseFabric.player_form.RegPlayerForms;
import net.onixary.shapeShifterCurseFabric.player_form.IForm;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.InstinctUtils;
import net.onixary.shapeShifterCurseFabric.player_form.utils.PlayerFormComponent;
import net.onixary.shapeShifterCurseFabric.player_form.utils.TransformManager;
import net.onixary.shapeShifterCurseFabric.status_effects.BaseTransformativeStatusEffect;
import net.onixary.shapeShifterCurseFabric.status_effects.RegTStatusEffect;
import net.onixary.shapeShifterCurseFabric.status_effects.CTPUtils;
import net.onixary.shapeShifterCurseFabric.status_effects.transformative_effects.CustomTransformativeStatue;
import net.onixary.shapeShifterCurseFabric.status_effects.attachment.EffectManager;
import sscextras.entities.player.instinct.CreatureInstinct;
import java.util.List;
import sscextras.entities.player.instinct.InstinctTarget;
import sscextras.config.SscExtrasGameRules;
import sscextras.items.drakes.DrakeEquipment;

public final class Collars {
    private static final ThreadLocal<Float> VOICE_VOLUME = ThreadLocal.withInitial(() -> 1f);
    public static final String INFUSION = "SscExtrasInfusion";
    public static final String INFUSION_FORM = "SscExtrasInfusionForm";
    public static final String AWAKENING = "SscExtrasAwakening";
    public static final CollarItem FERALIZING = new CollarItem(false);
    public static final CollarItem CURSED = new CollarItem(true);
    public static final CollarItem TAMING = new CollarItem(true, true);
    public static final CleansingKeyItem CLEANSING_KEY = new CleansingKeyItem();
    public static final StatusEffect CURSE_CLEANSED = new StatusEffect(StatusEffectCategory.BENEFICIAL, 0x52bdc2) { };
    public static final RecipeSerializer<CollarInfusionRecipe> INFUSION_RECIPE = new SpecialRecipeSerializer<>(CollarInfusionRecipe::new);

    private Collars() { }

    public static void register() {
        CleansedEquipment.register();
        Registry.register(Registries.STATUS_EFFECT, new Identifier("ssc-extras", "curse_cleansed"), CURSE_CLEANSED);
        Registry.register(Registries.ITEM, new Identifier("ssc-extras", "feralizing_collar"), FERALIZING);
        Registry.register(Registries.ITEM, new Identifier("ssc-extras", "cursed_feralizing_collar"), CURSED);
        Registry.register(Registries.ITEM, new Identifier("ssc-extras", "cursed_taming_collar"), TAMING);
        Registry.register(Registries.ITEM, new Identifier("ssc-extras", "cleansing_key"), CLEANSING_KEY);
        Registry.register(Registries.RECIPE_SERIALIZER, new Identifier("ssc-extras", "collar_infusion"), INFUSION_RECIPE);
        AccessoryEquipment.register(FERALIZING, CURSED, TAMING);
        TamingCollar.register();
        if (AccessoryEquipment.backend() != null) {
            ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> CollarSlots.recoverLegacy(handler.player));
            // SSC 1.10 skips its TrinketImpl when Curios wins; retain only legacy recovery callbacks.
            if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("trinkets")) {
                LegacyCollarTrinket.register(FERALIZING, CURSED, TAMING);
            }
        }
        Registry.register(Registries.ITEM_GROUP, new Identifier("ssc-extras", "main"), FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.ssc-extras"))
                .icon(FERALIZING::getDefaultStack).entries((context, entries) -> {
            Registries.ITEM.stream().filter(item -> Registries.ITEM.getId(item).getNamespace().equals("ssc-extras"))
                    .filter(item -> item != sscextras.events.guardian.GuardianRitual.CHISEL
                            && item != sscextras.events.guardian.GuardianRitual.LIQUID_STONE)
                    .forEach(item -> entries.add(item.getDefaultStack()));
            entries.add(sscextras.entities.drakes.EarthenDrake.potion(net.minecraft.item.Items.POTION));
            entries.add(sscextras.entities.drakes.EarthenDrake.potion(net.minecraft.item.Items.SPLASH_POTION));
            entries.add(sscextras.entities.drakes.EarthenDrake.potion(net.minecraft.item.Items.LINGERING_POTION));
            entries.add(sscextras.entities.petrification.Petrification.potion(net.minecraft.item.Items.POTION));
            entries.add(sscextras.entities.petrification.Petrification.potion(net.minecraft.item.Items.SPLASH_POTION));
            entries.add(sscextras.entities.petrification.Petrification.potion(net.minecraft.item.Items.LINGERING_POTION));
        }).build());
        CollarLoot.register();
    }

    public static int strength(PlayerEntity player) {
        if (!DrakeEquipment.equipped(player, DrakeEquipment.REINS).isEmpty()
                || !DrakeEquipment.equipped(player, DrakeEquipment.SADDLE).isEmpty()
                || sscextras.items.drakes.DrakeShoes.hands(player) || sscextras.items.drakes.DrakeShoes.feet(player)) return CURSED.strength();
        int strength = 0;
        for (var slot : CollarSlots.get(player)) {
            if (slot.stack().getItem() instanceof CollarItem collar) strength = Math.max(strength, collar.strength());
        }
        return strength;
    }

    public static float gain(PlayerEntity player, float amount) {
        return amount > 0 ? sscextras.entities.drakes.DrakeInstinct.stallGain(player, amount * Math.max(1, strength(player) * 2)) : amount;
    }

    public static boolean isCursed(PlayerEntity player) {
        return sscextras.entities.player.SscForms.stage(FormUtils.getPlayerForm(player)) >= 0 || EffectManager.hasTransformativeEffect(player)
                || CreatureInstinct.getTarget(player) != null;
    }

    public static boolean tryEquip(PlayerEntity player, ItemStack source) {
        if (!(player instanceof ServerPlayerEntity) || source.isEmpty() || !source.isOf(CURSED)
                || CleansedEquipment.isCleansed(source)
                || sscextras.entities.player.SscForms.stage(FormUtils.getPlayerForm(player)) == 3 || !canAutoEquip(player)) return false;
        CollarSlots.Slot destination = null;
        for (var slot : CollarSlots.get(player)) {
            if (!slot.stack().isEmpty()) return false;
            if (destination == null) destination = slot;
        }
        if (destination == null) return false;
        ensureNaturalCurse(source, player.getRandom());
        ItemStack equipped = source.copyWithCount(1);
        CURSED.ensureBinding(equipped);
        destination.set(player, equipped);
        ItemStack actual = destination.get(player);
        if (actual == null || !ItemStack.areEqual(actual, equipped)) return false;
        source.decrement(1);
        player.currentScreenHandler.sendContentUpdates();
        player.sendMessage(Text.translatable("message.ssc-extras.collar.auto_equipped").formatted(Formatting.YELLOW), false);
        return true;
    }

    public static void equipCarried(PlayerEntity player) {
        if (!canAutoEquip(player)) return;
        sscextras.items.trainer.TrainerLoot.equipCarried(player);
        for (int i = 0; i < player.getInventory().size(); i++) {
            if (tryEquip(player, player.getInventory().getStack(i))) {
                player.getInventory().markDirty();
                return;
            }
        }
    }

    public static boolean equipOwnedDrake(PlayerEntity player, String name) {
        return !player.isCreative() && equipNamedDrake(player, name);
    }

    public static boolean equipNamedDrake(PlayerEntity player, String name) {
        if (player.getWorld().isClient || player.isSpectator()) return false;
        if (TamingCollar.worn(player)) return true;
        var slots = CollarSlots.get(player);
        if (slots.isEmpty()) return false;
        if (sscextras.entities.player.bodymorph.MoldedDrake.active(player)
                && slots.stream().anyMatch(slot -> slot.stack().getItem() instanceof sscextras.items.morph.AbstractMoldItem)) return false;
        if (slots.stream().noneMatch(slot -> slot.get(player).isOf(CURSED))) {
            for (var slot : CollarSlots.includingLegacy(player)) {
                if (!slot.clear(player, player.getInventory()::offerOrDrop)) return false;
            }
        }
        var fit = AccessoryEquipment.forceEquip(player, slots.get(0).group(), "necklace", new ItemStack(CURSED));
        if (fit == null) return false;
        var stack = fit.stack();
        stack.getOrCreateNbt().remove(INFUSION_FORM);
        stack.getOrCreateNbt().putString(INFUSION, Registries.STATUS_EFFECT.getId(sscextras.entities.drakes.EarthenDrake.CURSE).toString());
        stack.setCustomName(Text.translatable("item.ssc-extras.named_cursed_feralizing_collar", name));
        CURSED.onEquip(stack, player, new net.onixary.shapeShifterCurseFabric.items.accessory.AccessoryItem.SlotData(
                new Identifier(AccessoryEquipment.slotNamespace(),
                        AccessoryEquipment.backend() == null ? "chest/necklace" : "necklace"), fit.index()));
        player.getInventory().markDirty(); player.currentScreenHandler.sendContentUpdates();
        return true;
    }

    public static String mountName(ItemStack stack) {
        if ((!stack.isOf(CURSED) && !stack.isOf(TAMING)) || !stack.hasCustomName()
                || !(stack.getName().getContent() instanceof net.minecraft.text.TranslatableTextContent text)) return "";
        if (!text.getKey().equals("item.ssc-extras.named_cursed_feralizing_collar")
                && !text.getKey().equals("item.ssc-extras.named_cursed_taming_collar")) return "";
        var args = text.getArgs();
        return args.length == 1 && args[0] instanceof String name ? name : "";
    }

    public static String mountName(PlayerEntity player) {
        return CollarSlots.get(player).stream().map(slot -> mountName(slot.stack()))
                .filter(name -> !name.isEmpty()).findFirst().orElse("");
    }

    public static void openedContainer(ServerPlayerEntity player) {
        if (!canAutoEquip(player)) return;
        for (Slot slot : player.currentScreenHandler.slots) {
            if (slot.inventory == player.getInventory() || !slot.canTakeItems(player)) continue;
            var source = slot.getStack();
            if (source.getItem() instanceof sscextras.items.goggles.HypnoGoggles goggles
                    && goggles.equip(player, source, true)) slot.markDirty();
            if (source.getItem() instanceof sscextras.items.morph.AbstractMoldItem mold
                    && mold.equipAutomatically(player, source)) slot.markDirty();
        }
        if (sscextras.items.trainer.TrainerLoot.openedContainer(player)) return;
        for (Slot slot : player.currentScreenHandler.slots) {
            if (slot.inventory == player.getInventory() || !slot.canTakeItems(player)) continue;
            if (tryEquip(player, slot.getStack())) {
                slot.markDirty();
                player.currentScreenHandler.sendContentUpdates();
                return;
            }
        }
    }

    public static boolean canAutoEquip(PlayerEntity player) {
        return player.isAlive() && !player.isSpectator() && !player.hasStatusEffect(CURSE_CLEANSED)
                && player.getWorld().getGameRules().getBoolean(isCursed(player)
                ? SscExtrasGameRules.CURSED_LOOT_AUTO_EQUIP_CURSED : SscExtrasGameRules.CURSED_LOOT_AUTO_EQUIP_UNCURSED);
    }

    public static BaseTransformativeStatusEffect infusion(ItemStack stack) {
        if (!stack.hasNbt()) return null;
        Identifier id = Identifier.tryParse(stack.getNbt().getString(INFUSION));
        return id != null && Registries.STATUS_EFFECT.get(id) instanceof BaseTransformativeStatusEffect effect ? effect : null;
    }

    public static IForm infusionForm(ItemStack stack) {
        if (!stack.hasNbt()) return null;
        Identifier id = Identifier.tryParse(stack.getNbt().getString(INFUSION_FORM));
        return id == null ? null : RegPlayerForms.getPlayerForm(id);
    }

    public static boolean validForm(IForm form) {
        return form != null && sscextras.entities.player.SscForms.stage(form) >= 0
                && RegPlayerForms.playerForms.containsKey(form.getFormID());
    }

    private static boolean availableForm(PlayerEntity player, IForm form) {
        return validForm(form) && FormUtils.isFormCanUse(player, form);
    }

    public static List<BaseTransformativeStatusEffect> naturalCurses() {
        return List.of(RegTStatusEffect.TO_BAT_0_EFFECT, RegTStatusEffect.TO_AXOLOTL_0_EFFECT,
                RegTStatusEffect.TO_OCELOT_0_EFFECT, RegTStatusEffect.TO_ANUBIS_WOLF_0_EFFECT,
                RegTStatusEffect.TO_SPIDER_0_EFFECT, RegTStatusEffect.TO_FAMILIAR_FOX_0_EFFECT,
                sscextras.entities.drakes.EarthenDrake.CURSE);
    }

    public static void ensureNaturalCurse(ItemStack stack, Random random) {
        if (stack.isOf(TAMING)) {
            if (!stack.hasNbt() || !stack.getNbt().contains(INFUSION)) stack.getOrCreateNbt().putString(INFUSION, Registries.STATUS_EFFECT.getId(sscextras.entities.drakes.EarthenDrake.CURSE).toString());
            return;
        }
        if (!stack.isOf(CURSED) || (stack.hasNbt()
                && (stack.getNbt().contains(INFUSION) || stack.getNbt().contains(INFUSION_FORM)))) return;
        var choices = naturalCurses();
        var effect = choices.get(random.nextInt(choices.size()));
        stack.getOrCreateNbt().putString(INFUSION, Registries.STATUS_EFFECT.getId(effect).toString());
    }

    public static void applyCurse(PlayerEntity player, ItemStack stack) {
        if (!(player instanceof ServerPlayerEntity) || !player.isAlive() || player.isSpectator()) return;
        ensureNaturalCurse(stack, player.getRandom());
        if (sscextras.entities.player.SscTransforms.transforming(player)
                || sscextras.entities.player.SscForms.stage(FormUtils.getPlayerForm(player)) >= 0 || EffectManager.hasTransformativeEffect(player)) return;
        BaseTransformativeStatusEffect effect = infusion(stack);
        IForm target = effect instanceof CustomTransformativeStatue ? infusionForm(stack)
                : effect == null ? null : effect.getToForm(player);
        if (effect == null || !availableForm(player, target)) return;
        var pending = CreatureInstinct.getTarget(player);
        if (pending != null && pending != target) return;
        if (FormUtils.getPlayerForm(player) == RegPlayerForms.ORIGINAL_BEFORE_ENABLE) {
            stack.getOrCreateNbt().putBoolean(AWAKENING, true);
            TransformManager.startTransform(player, RegPlayerForms.ORIGINAL_SHIFTER, null);
            return;
        }
        stack.getOrCreateNbt().remove(AWAKENING);
        if (effect instanceof CustomTransformativeStatue) CTPUtils.setTransformativePotionForm(player, target.getFormID());
        EffectManager.overrideEffect(player, effect);
        ((InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$setTarget(target.getFormID());
        PlayerFormComponent.COMPONENT.sync(player);
    }

    public static float instinctRate(PlayerEntity player) {
        if (!player.isAlive() || player.isSpectator()
                || InstinctUtils.playerInstinctLock.getOrDefault(player.getUuid(), false) || sscextras.entities.player.SscTransforms.transforming(player)) return 0;
        int strength = strength(player);
        if (strength == 0) return 0;
        var form = FormUtils.getPlayerForm(player);
        if (form == RegPlayerForms.ORIGINAL_SHIFTER) {
            var effect = EffectManager.getTransformativeEffect(player);
            if (CreatureInstinct.getTarget(player) == null && effect != null) {
                var target = effect.getTransformativeEffectType().getToForm(player);
                if (target != null) ((InstinctTarget) PlayerFormComponent.COMPONENT.get(player)).sscExtras$setTarget(target.getFormID());
            }
            if (CreatureInstinct.getTarget(player) == null) return 0;
        } else if (sscextras.entities.player.SscForms.stage(form) < 0 || (sscextras.entities.player.SscForms.stage(form) >= 2 && CreatureInstinct.permanentTarget(player) == null)) return 0;
        return sscextras.entities.drakes.DrakeInstinct.stallGain(player, strength * 0.05f) / CreatureInstinct.costMultiplier(player);
    }

    public static java.util.function.Consumer<net.minecraft.entity.Entity> ambientVoice(PlayerEntity player, IForm form) {
        var finalForm = form == null ? null : sscextras.entities.player.SscForms.firstAtStage(form.getFormGroup(), 3, player);
        if (finalForm == null) return null;
        var originId = finalForm.getFormLayer().getRight();
        if (!net.onixary.shapeShifterCurseFabric.integration.origins.origin.OriginRegistry.contains(originId)) return null;
        for (var power : net.onixary.shapeShifterCurseFabric.integration.origins.origin.OriginRegistry.get(originId).getPowerTypes()) {
            var id = power.getIdentifier();
            int sound = id.getPath().lastIndexOf("_sound");
            if (sound >= 0) {
                var ambient = new Identifier(id.getNamespace(), id.getPath().substring(0, sound + 6));
                if (io.github.apace100.apoli.power.PowerTypeRegistry.contains(ambient))
                    power = io.github.apace100.apoli.power.PowerTypeRegistry.get(ambient);
            }
            var factory = power.getFactory();
            if (factory != null && power.getIdentifier().getPath().endsWith("sound")
                    && factory.getFactory().getSerializerId().getPath().equals("action_over_time"))
                return factory.getDataInstance().get("entity_action");
        }
        return null;
    }

    public static void voice(PlayerEntity player, ItemStack collar) {
        if (player.age % 200 != 0 || !player.isAlive() || player.isSleeping() || player.isSilent() || player.isSpectator()
                || player.getRandom().nextFloat() >= .3f) return;
        var form = FormUtils.getPlayerForm(player);
        float volume = Math.min(4, Math.max(1, sscextras.entities.player.SscForms.stage(form) + 1)) * .25f;
        if (sscextras.entities.player.SscForms.stage(form) < 0) {
            form = CreatureInstinct.getTarget(player);
            if (form == null) {
                form = infusionForm(collar);
                var curse = infusion(collar);
                if (form == null && curse != null) form = curse.getToForm(player);
            }
        }
        var action = ambientVoice(player, form);
        if (action == null) return;
        float previous = VOICE_VOLUME.get();
        VOICE_VOLUME.set(volume);
        try { action.accept(player); }
        finally { VOICE_VOLUME.set(previous); }
    }

    public static float voiceVolume(float volume) { return volume * VOICE_VOLUME.get(); }

}
