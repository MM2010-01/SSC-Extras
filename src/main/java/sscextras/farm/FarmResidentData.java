package sscextras.farm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;

/** The villager's native entity NBT owns its assigned room and undelivered possessions. */
public final class FarmResidentData {
    public interface Owner { FarmResidentData sscExtras$farmResident(); }
    public FarmSite farm;
    public int room = -1;
    public final List<ItemStack> cargo = new ArrayList<>();
    public final FarmMaintenance.Work maintenance = new FarmMaintenance.Work();
    public void take(ItemStack stack) { if (!stack.isEmpty()) cargo.add(stack); }
    public void read(NbtCompound tag) {
        farm = tag.contains("Origin") ? new FarmSite(BlockPos.fromLong(tag.getLong("Origin"))) : null;
        room = tag.contains("Room") ? tag.getInt("Room") : -1;
        cargo.clear();
        for (var entry : tag.getList("Cargo", NbtElement.COMPOUND_TYPE)) take(ItemStack.fromNbt((NbtCompound)entry));
    }
    public NbtCompound write() {
        var tag = new NbtCompound();
        if (farm != null) tag.putLong("Origin", farm.origin().asLong());
        tag.putInt("Room", room);
        var items = new NbtList();
        for (var stack : cargo) if (!stack.isEmpty()) items.add(stack.writeNbt(new NbtCompound()));
        tag.put("Cargo", items); return tag;
    }
}
