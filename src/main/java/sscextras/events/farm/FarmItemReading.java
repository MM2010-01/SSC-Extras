package sscextras.events.farm;

import sscextras.entities.player.Announce;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import sscextras.blocks.pedestal.CursedDrakePedestal;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.entities.cart.CartFarming;
import sscextras.entities.cart.CartKind;
import sscextras.entities.cart.Carts;
import sscextras.entities.guardian.GuardianCombat;
import sscextras.entities.guardian.GuardianCores;
import sscextras.items.farm.FarmEquipment;
import sscextras.items.golem.GolemCoreItem;
import sscextras.items.golem.RuneBatteryItem;
import sscextras.items.guardian.GuardianEquipment;

/** A perceived item name and its optional inspection line. The stack keeps its native identity and NBT. */
public enum FarmItemReading {
    GOODIES("item.ssc-extras.farm_goodies", null),
    CREDIT("item.ssc-extras.farm_goodies.drone", "credit"),
    IRRELEVANT("item.ssc-extras.drone.irrelevant", null),
    FARM_COLLAR("farm_collar"), COMMAND_COLLAR("command_collar"), GUARDIAN_COLLAR("guardian_collar"),
    FARM_CUFFS("farm_cuffs"), GUARDIAN_CUFFS("guardian_cuffs"),
    CORE("core"), EMPTY_CORE("empty_core"), ABANDONED_CORE("abandoned_core"), CHISEL("chisel"),
    SMALL_BATTERY("item.ssc-extras.drone.small_battery", "battery"),
    LARGE_BATTERY("item.ssc-extras.drone.large_battery", "battery"),
    WHEAT("wheat"), WHEAT_SEEDS("item.minecraft.wheat_seeds.ssc_extras_drone", "wheat_seeds"),
    CARROT("item.minecraft.carrot.ssc_extras_drone", "carrot"), POTATO("item.minecraft.potato.ssc_extras_drone", "potato"),
    OTHER_SEED("seed"), BEETROOT("beetroot"), SPOILED_POTATO("spoiled_potato"),
    SEEDER("seeder"), HARVESTER("harvester"), HARVESTER_SEEDER("harvester_seeder"), LEAD("lead"),
    PEDESTAL("pedestal"), CURSED_PEDESTAL("cursed_pedestal"), STONE("stone");

    private final String nameKey, detailKey;

    FarmItemReading(String id) { this("item.ssc-extras.drone." + id, id); }
    FarmItemReading(String nameKey, String detail) {
        this.nameKey = nameKey;
        this.detailKey = detail == null ? null : "tooltip.ssc-extras.drone." + detail;
    }

    public Text nameText(ItemStack stack) {
        return Announce.readable(this == CORE || this == EMPTY_CORE || this == ABANDONED_CORE
                ? stack.getItem().getName(stack).copy() : Text.translatable(nameKey));
    }

    public List<Text> tooltip(ItemStack stack) {
        var lines = new ArrayList<Text>(2);
        lines.add(nameText(stack));
        if (detailKey != null) {
            var detail = stack.getItem() instanceof RuneBatteryItem battery
                    ? Text.translatable(detailKey, battery.energy()) : Text.translatable(detailKey);
            lines.add(Announce.readable(detail.formatted(Formatting.GRAY)));
        }
        return lines;
    }

    static FarmItemReading drone(PlayerEntity player, ItemStack stack) {
        if (stack.isOf(Items.EMERALD)) return CREDIT;
        if (stack.isOf(GuardianEquipment.COLLAR)) {
            if (FarmEquipment.binding(stack) == null) return GUARDIAN_COLLAR;
            return FarmEquipment.command(stack) ? COMMAND_COLLAR : FARM_COLLAR;
        }
        if (stack.isOf(GuardianEquipment.CUFFS)) return FarmEquipment.binding(stack) == null ? GUARDIAN_CUFFS : FARM_CUFFS;
        if (stack.isOf(GuardianCores.CORE)) return GolemCoreItem.abandoned(stack) ? ABANDONED_CORE : CORE;
        if (stack.isOf(GuardianCores.INACTIVE_CORE)) return EMPTY_CORE;
        if (stack.isOf(GuardianCores.CHISEL)) return CHISEL;
        if (stack.isOf(RuneBatteryItem.SMALL)) return SMALL_BATTERY;
        if (stack.isOf(RuneBatteryItem.LARGE)) return LARGE_BATTERY;
        if (stack.isOf(Items.WHEAT)) return WHEAT;
        if (stack.isOf(Items.WHEAT_SEEDS)) return WHEAT_SEEDS;
        if (stack.isOf(Items.CARROT)) return CARROT;
        if (stack.isOf(Items.POTATO)) return POTATO;
        if (stack.isOf(Items.POISONOUS_POTATO)) return SPOILED_POTATO;
        if (stack.isOf(Items.BEETROOT)) return BEETROOT;
        if (CartFarming.seed(stack)) return OTHER_SEED;
        if (stack.isOf(Carts.ITEMS.get(CartKind.HARVESTER_SEEDER))) return HARVESTER_SEEDER;
        if (stack.isOf(Carts.ITEMS.get(CartKind.HARVESTER))) return HARVESTER;
        if (stack.isOf(Carts.ITEMS.get(CartKind.SEEDER))) return SEEDER;
        if (stack.isOf(Items.LEAD)) return LEAD;
        if (stack.isOf(DrakePedestal.ITEM)) return PEDESTAL;
        if (stack.isOf(CursedDrakePedestal.ITEM)) return CURSED_PEDESTAL;
        return GuardianCombat.stone(player, stack) ? STONE : IRRELEVANT;
    }
}
