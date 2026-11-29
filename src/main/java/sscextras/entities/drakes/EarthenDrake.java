package sscextras.entities.drakes;

import sscextras.entities.golem.Golem;
import io.github.apace100.apoli.component.PowerHolderComponent;
import io.github.apace100.apoli.power.factory.condition.ConditionFactory;
import io.github.apace100.apoli.registry.ApoliRegistries;
import io.github.apace100.calio.data.SerializableData;
import net.fabricmc.fabric.api.loot.v2.LootTableEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.loot.LootPool;
import net.minecraft.loot.entry.ItemEntry;
import net.minecraft.loot.function.SetPotionLootFunction;
import net.minecraft.loot.provider.number.ConstantLootNumberProvider;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionUtil;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.*;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.status_effects.BaseTransformativeStatusEffect;
import net.onixary.shapeShifterCurseFabric.status_effects.RegTStatusEffect;
import net.onixary.shapeShifterCurseFabric.status_effects.transformative_effects.TransformativeStatus;
import net.onixary.shapeShifterCurseFabric.status_effects.transformative_effects.TransformativeStatusPotion;
import sscextras.items.infusion.Infusions;
import sscextras.items.loot.ConfiguredLootChance;
import sscextras.items.drakes.BeastizationCatalyst;
import sscextras.items.drakes.DrakeEquipment;
import sscextras.items.drakes.DrakeShoes;
import sscextras.events.drakes.DrakeAttention;
import sscextras.events.drakes.DrakeFeralization;

public final class EarthenDrake {
    public static final IForm[] FORMS = new IForm[4];
    public static final IFormGroup GROUP;
    public static final BaseTransformativeStatusEffect CURSE;
    public static final TransformativeStatusPotion POTION_EFFECT;
    public static final Potion POTION;

    static {
        var group = new NormalGroup(id("earthen_drake"));
        for (int stage = 0; stage < FORMS.length; stage++) {
            FORMS[stage] = RegPlayerForms.registerPlayerForm(new EarthenDrakeForm(stage));
            group.registerForm(stage + 1, 1, FORMS[stage]);
        }
        GROUP = RegPlayerForms.registerPlayerFormGroup(group);
        CURSE = RegTStatusEffect.register(id("to_earthen_drake_0_effect"), new TransformativeStatus(FORMS[0]));
        POTION_EFFECT = Registry.register(Registries.STATUS_EFFECT, id("to_earthen_drake_0_potion"),
                new TransformativeStatusPotion(CURSE));
        POTION = Registry.register(Registries.POTION, id("earthen_drake"),
                new Potion("ssc_extras_earthen_drake", new StatusEffectInstance(POTION_EFFECT)));
    }

    private EarthenDrake() { }
    public static Identifier id(String path) { return new Identifier("ssc-extras", path); }

    public static void register() {
        sscextras.entities.player.PlayerStance.registerGroup(GROUP.getGroupID(), new sscextras.entities.player.PlayerStance.Profile() {
            public boolean supports(PlayerEntity player, sscextras.entities.player.PlayerStance.Stance stance) {
                return stance != sscextras.entities.player.PlayerStance.Stance.UPRIGHT || stage(player) < 3;
            }
            public sscextras.entities.player.PlayerStance.Stance current(PlayerEntity player) {
                boolean down = PowerHolderComponent.getPowers(player, DrakeBodyPower.class).stream().anyMatch(DrakeBodyPower::onAllFours);
                return down ? sscextras.entities.player.PlayerStance.Stance.QUADRUPEDAL : sscextras.entities.player.PlayerStance.Stance.UPRIGHT;
            }
            public void refresh(net.minecraft.server.network.ServerPlayerEntity player) {
                PowerHolderComponent.getPowers(player, DrakeBodyPower.class).forEach(DrakeBodyPower::refreshSize);
            }
            public java.util.Set<Identifier> sources(PlayerEntity player) {
                return current(player) == sscextras.entities.player.PlayerStance.Stance.QUADRUPEDAL ? java.util.Set.of(id("drake_body")) : java.util.Set.of();
            }
        });
        DrakeFeralization.register();
        DrakeShoes.register();
        DrakeInstinct.register();
        DrakeAttention.register();
        var body = DrakeBodyPower.factory();
        Registry.register(ApoliRegistries.POWER_FACTORY, body.getSerializerId(), body);
        var bodySlam = DrakeBodySlamPower.factory();
        Registry.register(ApoliRegistries.POWER_FACTORY, bodySlam.getSerializerId(), bodySlam);
        var bareClaws = new ConditionFactory<Entity>(id("bare_claws"), new SerializableData(),
                (data, entity) -> entity instanceof PlayerEntity player
                        && sscextras.items.inventory.EmptySlot.bareMainHand(player)
                        && Infusions.weapon(player).isEmpty());
        Registry.register(ApoliRegistries.ENTITY_CONDITION, bareClaws.getSerializerId(), bareClaws);
        var clawTips = new ConditionFactory<Entity>(id("netherite_claws"), new SerializableData(),
                (data, entity) -> entity instanceof PlayerEntity player
                        && !DrakeEquipment.equipped(player, DrakeEquipment.CLAW_TIPS).isEmpty());
        Registry.register(ApoliRegistries.ENTITY_CONDITION, clawTips.getSerializerId(), clawTips);
        var pawTips = new ConditionFactory<Entity>(id("netherite_paws"), new SerializableData(),
                (data, entity) -> entity instanceof PlayerEntity player && !DrakeEquipment.footClaws(player).isEmpty());
        Registry.register(ApoliRegistries.ENTITY_CONDITION, pawTips.getSerializerId(), pawTips);
        LootTableEvents.MODIFY.register((resources, manager, id, builder, source) -> {
            if (id.equals(new Identifier("minecraft", "chests/pillager_outpost"))) {
                builder.pool(LootPool.builder().rolls(ConstantLootNumberProvider.create(1))
                        .conditionally(() -> new ConfiguredLootChance("drakeCursePotionLootChance"))
                        .with(ItemEntry.builder(Items.POTION).apply(SetPotionLootFunction.builder(POTION))));
            }
        });
    }

    public static ItemStack potion(Item item) { return PotionUtil.setPotion(new ItemStack(item), POTION); }

    public static int stage(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        return form.getFormGroup() == GROUP ? sscextras.entities.player.SscForms.stage(form) : -1;
    }

    /** Shared physical abilities/equipment only; curse, soul and ritual identity still use stage(). */
    public static int traitStage(PlayerEntity player) {
        return sscextras.entities.golem.DrakeGolem.is(player) ? 3 : stage(player);
    }

    public static boolean onAllFours(PlayerEntity player) {
        return stage(player) >= 0 && sscextras.entities.player.PlayerStance.quadrupedal(player);
    }

    public static int eatingDuration(PlayerEntity player, ItemStack stack, int original) {
        if (!stack.isFood() || stack.isOf(BeastizationCatalyst.ITEM)) return original;
        int stage = traitStage(player);
        return stage < 1 ? original : Math.max(1, (int)Math.ceil(original / (stage == 1 ? 1.5 : 2.0)));
    }

    public static void eatHeldMeat(PlayerEntity player) {
        if (!player.getWorld().isClient && !player.isUsingItem() && wantsMouthMeat(player))
            player.setCurrentHand(net.minecraft.util.Hand.MAIN_HAND);
    }

    public static boolean wantsMouthMeat(PlayerEntity player) {
        if (!player.isAlive() || player.isSpectator() || player.isCreative() || player.isSleeping() || !player.canConsume(false)
                || Golem.usesEnergy(player)) return false;
        var food = player.getMainHandStack().getItem().getFoodComponent();
        if (DrakeFeralization.restricted(player)) return DrakeFeralization.rawFood(player.getMainHandStack());
        return food != null && food.isMeat() && traitStage(player) >= 2
                && !sscextras.entities.petrification.StatueBodies.locked(player);
    }

    /** A temporary native tool lets normal mining speed, harvest levels and loot rules apply. */
    public static ItemStack clawTool(PlayerEntity player, BlockState block) {
        if (player.isSpectator() || !sscextras.items.inventory.EmptySlot.bareMainHand(player)) return ItemStack.EMPTY;
        boolean tipped = !DrakeEquipment.equipped(player, DrakeEquipment.CLAW_TIPS).isEmpty();
        int stage = tipped ? 3 : traitStage(player);
        if (stage < 0 || DrakeShoes.restricted(player)) return ItemStack.EMPTY;
        Item tool;
        if (block.isIn(BlockTags.PICKAXE_MINEABLE)) {
            tool = stage == 0 ? Items.WOODEN_PICKAXE : stage == 1 ? Items.STONE_PICKAXE : stage == 2 ? Items.IRON_PICKAXE : Items.DIAMOND_PICKAXE;
        } else if (block.isIn(BlockTags.SHOVEL_MINEABLE)) {
            tool = stage == 0 ? Items.WOODEN_SHOVEL : stage == 1 ? Items.STONE_SHOVEL : stage == 2 ? Items.IRON_SHOVEL : Items.DIAMOND_SHOVEL;
        } else if (block.isIn(BlockTags.AXE_MINEABLE)) {
            tool = stage == 0 ? Items.WOODEN_AXE : stage == 1 ? Items.STONE_AXE : stage == 2 ? Items.IRON_AXE : Items.DIAMOND_AXE;
        } else if (block.isIn(BlockTags.HOE_MINEABLE)) {
            tool = stage == 0 ? Items.WOODEN_HOE : stage == 1 ? Items.STONE_HOE : stage == 2 ? Items.IRON_HOE : Items.DIAMOND_HOE;
        } else if (block.isOf(Blocks.COBWEB) && stage >= 2) {
            tool = stage == 2 ? Items.IRON_SWORD : Items.DIAMOND_SWORD;
        } else return ItemStack.EMPTY;
        if (tipped) {
            Item upgraded = tool == Items.DIAMOND_PICKAXE ? Items.NETHERITE_PICKAXE
                    : tool == Items.DIAMOND_SHOVEL ? Items.NETHERITE_SHOVEL
                    : tool == Items.DIAMOND_AXE ? Items.NETHERITE_AXE
                    : tool == Items.DIAMOND_HOE ? Items.NETHERITE_HOE : Items.NETHERITE_SWORD;
            return DrakeEquipment.claws(player, upgraded);
        }
        var stack = new ItemStack(tool);
        stack.getOrCreateNbt().putBoolean("Unbreakable", true);
        return stack;
    }
}
