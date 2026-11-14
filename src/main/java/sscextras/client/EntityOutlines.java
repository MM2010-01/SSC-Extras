package sscextras.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.entity.Entity;

/** Client-local native outline providers; a negative color leaves vanilla in charge. */
public final class EntityOutlines {
    private static final List<ToIntFunction<Entity>> PROVIDERS = new ArrayList<>();
    private EntityOutlines() { }
    public static void register(ToIntFunction<Entity> provider) { PROVIDERS.add(provider); }
    public static int color(Entity entity) {
        for (var provider : PROVIDERS) { int color = provider.applyAsInt(entity); if (color >= 0) return color; }
        return -1;
    }
}
