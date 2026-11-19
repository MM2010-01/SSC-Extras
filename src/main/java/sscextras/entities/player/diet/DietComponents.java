package sscextras.entities.player.diet;

import dev.onyxstudios.cca.api.v3.component.*;
import dev.onyxstudios.cca.api.v3.entity.*;

/** Native player component: saved, initially synchronized and copied across respawns by CCA. */
public final class DietComponents implements EntityComponentInitializer {
    public static final ComponentKey<DietState> KEY = ComponentRegistry.getOrCreate(DietConditioning.id("diet"), DietState.class);
    @Override public void registerEntityComponentFactories(EntityComponentFactoryRegistry registry) {
        registry.registerForPlayers(KEY, DietState::new, RespawnCopyStrategy.ALWAYS_COPY);
    }
}
