package sscextras.entities.guardian;

import io.github.apace100.apoli.registry.ApoliRegistries;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.potion.Potion;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import net.onixary.shapeShifterCurseFabric.player_form.*;
import net.onixary.shapeShifterCurseFabric.player_form.utils.FormUtils;
import net.onixary.shapeShifterCurseFabric.status_effects.BaseTransformativeStatusEffect;
import net.onixary.shapeShifterCurseFabric.status_effects.RegTStatusEffect;
import net.onixary.shapeShifterCurseFabric.status_effects.transformative_effects.TransformativeStatus;
import net.onixary.shapeShifterCurseFabric.status_effects.transformative_effects.TransformativeStatusPotion;
import sscextras.blocks.pedestal.GuardianPedestal;
import sscextras.items.guardian.GuardianSpawnEgg;
import sscextras.events.guardian.GuardianRitual;
import sscextras.events.guardian.GuardianVillages;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.entities.player.instinct.CreatureInstinct;

public final class RuneboundGuardian {
    public static final Identifier STATUE_TOGGLE = id("guardian_statue_toggle");
    public static final IForm[] FORMS = new IForm[4];
    public static final IFormGroup GROUP;
    public static final BaseTransformativeStatusEffect CURSE;
    public static final Potion POTION;
    public static final TagKey<Item> TOOLS = TagKey.of(RegistryKeys.ITEM, id("guardian_tools"));
    public static final TagKey<Item> STONES = TagKey.of(RegistryKeys.ITEM, id("guardian_stones"));

    static {
        var group = new NormalGroup(id("runebound_guardian"));
        for (int stage = 0; stage < 4; stage++) {
            var form = new GuardianForm(stage);
            FORMS[stage] = RegPlayerForms.registerPlayerForm(form);
            group.registerForm(stage + 1, 1, form);
        }
        GROUP = RegPlayerForms.registerPlayerFormGroup(group);
        CURSE = RegTStatusEffect.register(id("to_runebound_guardian_0_effect"), new TransformativeStatus(FORMS[0]));
        var effect = Registry.register(Registries.STATUS_EFFECT, id("to_runebound_guardian_0_potion"),
                new TransformativeStatusPotion(CURSE));
        POTION = Registry.register(Registries.POTION, id("runebound_guardian"),
                new Potion("ssc_extras_runebound_guardian", new StatusEffectInstance(effect)));
    }

    private RuneboundGuardian() { }
    public static Identifier id(String path) { return new Identifier("ssc-extras", path); }
    public static int stage(PlayerEntity player) {
        var form = FormUtils.getPlayerForm(player);
        return form.getFormGroup() == GROUP ? sscextras.entities.player.SscForms.stage(form) : -1;
    }
    public static GuardianState state(PlayerEntity player) { return GuardianComponents.KEY.get(player); }
    public static boolean construct(PlayerEntity player) { return stage(player) >= 2; }

    public static float curseInstinctRate(PlayerEntity player) {
        return player.hasStatusEffect(CURSE) && CreatureInstinct.canGain(player, CURSE)
                && CreatureInstinct.progressionForm(player).getFormGroup() == GROUP ? .05f : 0;
    }

    public static void register() {
        sscextras.entities.player.PlayerStance.registerGroup(GROUP.getGroupID(), new sscextras.entities.player.PlayerStance.Profile() {
            public boolean supports(PlayerEntity player, sscextras.entities.player.PlayerStance.Stance stance) { return true; }
            public sscextras.entities.player.PlayerStance.Stance current(PlayerEntity player) {
                return sscextras.entities.player.PlayerStance.requested(player) ? sscextras.entities.player.PlayerStance.Stance.QUADRUPEDAL : sscextras.entities.player.PlayerStance.Stance.UPRIGHT;
            }
            public void refresh(net.minecraft.server.network.ServerPlayerEntity player) {
                io.github.apace100.apoli.component.PowerHolderComponent.getPowers(player, GuardianBodyPower.class).forEach(GuardianBodyPower::resize);
            }
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(STATUE_TOGGLE,
                (server, player, handler, buffer, sender) -> server.execute(() -> state(player).toggleStatueMode()));
        var body = GuardianBodyPower.factory();
        Registry.register(ApoliRegistries.POWER_FACTORY, body.getSerializerId(), body);
        var ability = GuardianAbilityPower.factory();
        Registry.register(ApoliRegistries.POWER_FACTORY, ability.getSerializerId(), ability);
        var flight = new io.github.apace100.apoli.power.factory.condition.ConditionFactory<net.minecraft.entity.Entity>(id("guardian_can_fly"),
                new io.github.apace100.calio.data.SerializableData(), (data, entity) -> entity instanceof PlayerEntity player
                && stage(player) >= 2 && state(player).energy > 0 && !GuardianCombat.locked(player) && !player.isSleeping());
        Registry.register(ApoliRegistries.ENTITY_CONDITION, flight.getSerializerId(), flight);
        GuardianEquipment.register();
        Registry.register(Registries.ITEM,id("guardian_chisel"),GuardianRitual.CHISEL);
        Registry.register(Registries.ITEM,id("liquid_stone_bucket"),GuardianRitual.LIQUID_STONE);
        net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.ALLOW_SLEEP_TIME.register((player,pos,vanilla)->
                stage(player)<1?net.minecraft.util.ActionResult.PASS:GuardianSleep.canSleepNow(player)?net.minecraft.util.ActionResult.SUCCESS:net.minecraft.util.ActionResult.FAIL);
        net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.ALLOW_RESETTING_TIME.register(GuardianSleep::allowsSleepVote);
        net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
            if (entity instanceof net.minecraft.server.network.ServerPlayerEntity player) GuardianSleep.wokeUp(player, pos);
        });
        GuardianPedestal.register();
        GuardianCombat.register();
        GuardianVillages.register();
        GuardianCores.register();
        GuardianSpawnEgg.register();
        GuardianVillageMobs.register();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(GuardianPedestal.ITEM));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> {
            entries.add(GuardianEquipment.CUFFS); entries.add(GuardianEquipment.COLLAR);
            entries.add(GuardianCores.INACTIVE_CORE);
        });
    }
}
