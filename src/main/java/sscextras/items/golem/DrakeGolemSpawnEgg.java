package sscextras.items.golem;

import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import sscextras.blocks.pedestal.DrakePedestal;
import sscextras.entities.golem.DrakeGolem;
import sscextras.entities.golem.DrakeGolemResidents;
import sscextras.structures.farm.DrakeFarms;

public final class DrakeGolemSpawnEgg extends PedestalSpawnEgg {
    public static final DrakeGolemSpawnEgg NORMAL = new DrakeGolemSpawnEgg(false, false);
    public static final DrakeGolemSpawnEgg WEATHERED = new DrakeGolemSpawnEgg(false, true);
    public static final DrakeGolemSpawnEgg CORELESS = new DrakeGolemSpawnEgg(true, false);
    public static final DrakeGolemSpawnEgg WEATHERED_CORELESS = new DrakeGolemSpawnEgg(true, true);
    public static final List<DrakeGolemSpawnEgg> ALL = List.of(NORMAL, WEATHERED, CORELESS, WEATHERED_CORELESS);
    private final boolean coreless, weathered;

    private DrakeGolemSpawnEgg(boolean coreless, boolean weathered) {
        super(DrakeFarms.WORKER, weathered ? 0x67755b : 0x595b62, coreless ? 0x303439 : 0x63dccc,
                DrakePedestal.BLOCK, DrakePedestal.FOOTPRINT, "message.ssc-extras.drake_golem.egg_space");
        this.coreless = coreless;
        this.weathered = weathered;
    }
    public static DrakeGolemSpawnEgg variant(boolean coreless, boolean weathered) {
        return coreless ? (weathered ? WEATHERED_CORELESS : CORELESS) : (weathered ? WEATHERED : NORMAL);
    }
    public static void register() {
        for (var egg : ALL) egg.register(DrakeGolem.id((egg.weathered ? "weathered_" : "")
                + (egg.coreless ? "coreless_" : "") + "drake_golem_spawn_egg"));
    }
    @Override protected MobEntity spawn(ServerWorld world, BlockPos corner, BlockState state, float playerYaw) {
        return DrakeGolemResidents.spawn(world, corner, coreless, weathered);
    }
}
