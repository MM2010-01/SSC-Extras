package sscextras.entities.petrification;

import net.minecraft.entity.LivingEntity;
import sscextras.entities.golem.Golem;
import sscextras.items.statue.StatueCrates;

/** Shared physical statue queries; material, potion tier and golem power remain separate. */
public final class StatueBodies {
    private StatueBodies() { }
    public static boolean golem(LivingEntity entity) {
        var body = Golem.of(entity);
        return body != null && body.statue();
    }
    public static boolean locked(LivingEntity entity) {
        return StatueCrates.packed(entity) || Petrification.frozen(entity)
                || entity.isAlive() && !entity.isSpectator() && golem(entity);
    }
    public static boolean falls(LivingEntity entity) {
        return !StatueCrates.packed(entity) && (Petrification.stone(entity) || entity.isAlive() && !entity.isSpectator() && golem(entity));
    }
    public static boolean packable(LivingEntity entity) {
        return entity.isAlive() && !entity.isSpectator() && !StatueCrates.packed(entity)
                && !entity.hasVehicle() && !entity.hasPassengers() && (Petrification.stone(entity) || golem(entity));
    }
}
