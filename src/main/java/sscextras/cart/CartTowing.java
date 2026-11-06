package sscextras.cart;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.MathHelper;
import sscextras.drake.DrakeRiding;
import sscextras.golem.AbstractGolemForm;
import sscextras.guardian.*;

/** One transient cart reference per hauler. The cart owns the saved hitch UUID. */
public final class CartTowing {
    public static final UUID DRAG=UUID.fromString("7223465b-00de-45ee-ae94-b5a1593dde09");
    public interface State {
        CartEntity sscExtras$towedCart();
        void sscExtras$towedCart(CartEntity cart);
    }
    private CartTowing() { }
    public static boolean eligible(LivingEntity entity) {
        if (!entity.isAlive() || entity.hasVehicle() || entity.isBaby()) return false;
        if (entity instanceof PlayerEntity player)
            return !player.isSpectator() && !RuneboundGuardian.state(player).detached
                    && (DrakeRiding.mountForm(player) || DrakeRiding.quadruped(player) || sscextras.golem.DrakeGolem.is(player));
        if (entity instanceof GuardianShellEntity shell) return shell.drake() && shell.awake();
        return entity.getType().isIn(Carts.HAULERS);
    }
    public static LivingEntity candidate(PlayerEntity player,CartEntity cart) {
        if (player.getRootVehicle() instanceof LivingEntity ridden && ridden!=player && eligible(ridden)) return ridden;
        var led=player.getWorld().getEntitiesByClass(MobEntity.class,cart.getBoundingBox().expand(7),
                mob->mob.getHoldingEntity()==player && eligible(mob));
        var mount=led.stream().min(Comparator.comparingDouble(cart::squaredDistanceTo));
        return mount.isPresent()?mount.get():eligible(player)?player:null;
    }
    /** Live physical bounds include native form and Pehkui size changes. */
    public static double size(LivingEntity entity) {
        return Math.cbrt(Math.max(.1,entity.getWidth()*entity.getWidth()*entity.getHeight())/.648);
    }
    public static double slowdown(CartKind kind,LivingEntity entity) {
        double size=size(entity); return MathHelper.clamp(kind.drag/(size*size),.025,.25);
    }
    public static double towLength(LivingEntity entity) { return 4.15+Math.max(0,entity.getWidth()-1.5)*1.2; }
    public static boolean overstretched(CartEntity cart,LivingEntity entity) {
        var difference=entity.getPos().subtract(cart.getPos());
        return difference.horizontalLength()>towLength(entity)+6 || Math.abs(difference.y)>5;
    }
    public static void apply(CartEntity cart,LivingEntity entity) {
        ((State)entity).sscExtras$towedCart(cart);
        var speed=entity.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (speed==null) return;
        double amount=-slowdown(cart.kind(),entity);var current=speed.getModifier(DRAG);
        if (current==null || Math.abs(current.getValue()-amount)>.0001) {
            speed.removeModifier(DRAG);
            speed.addTemporaryModifier(new EntityAttributeModifier(DRAG,"Cart drag",amount,EntityAttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }
    public static void release(CartEntity cart,LivingEntity entity) {
        if (((State)entity).sscExtras$towedCart()!=cart) return;
        ((State)entity).sscExtras$towedCart(null);
        var speed=entity.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (speed!=null) speed.removeModifier(DRAG);
    }
    /** Distance-based cost, with no idle charge and no charge for teleports. */
    public static void exert(LivingEntity entity,double distance) {
        if (!Double.isFinite(distance) || distance<=0 || distance>4) return;
        if (entity instanceof ServerPlayerEntity player) {
            if (player.isCreative() || player.isSpectator()) return;
            if (AbstractGolemForm.usesEnergy(player)) RuneboundGuardian.state(player).spend(distance*.008);
            else player.addExhaustion((float)(distance*.1));
        } else if (entity instanceof GuardianShellEntity shell && shell.drake()) {
            shell.energy=Math.max(0,shell.energy-distance*.008);
        }
    }
}
