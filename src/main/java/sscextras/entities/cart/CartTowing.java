package sscextras.entities.cart;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.ActionResult;
import net.minecraft.text.Text;
import sscextras.entities.drakes.DrakeRiding;
import sscextras.entities.golem.AbstractGolemForm;
import sscextras.entities.guardian.*;

/** One transient cart reference per hauler. The cart owns the saved hitch UUID. */
public final class CartTowing {
    public static final UUID DRAG=UUID.fromString("7223465b-00de-45ee-ae94-b5a1593dde09");
    public interface State {
        CartEntity sscExtras$towedCart();
        void sscExtras$towedCart(CartEntity cart);
    }
    private CartTowing() { }
    public static boolean canLead(LivingEntity entity) {
        if (entity instanceof net.minecraft.entity.passive.VillagerEntity villager)
            return villager.isAlive() && !villager.isBaby() && !villager.hasVehicle();
        return entity instanceof PlayerEntity player && player.isAlive() && !player.isSpectator()
                && !player.hasVehicle() && !RuneboundGuardian.state(player).detached;
    }
    /** Called on the native sneak rising edge; holding sneak never repeats the action. */
    public static void sneak(ServerPlayerEntity player) {
        if(!canLead(player))return;
        var current=((State)player).sscExtras$towedCart();
        if(current!=null && !current.isRemoved()) {
            current.unhitch(true);player.sendMessage(Text.translatable("message.ssc-extras.cart.unhitched"),true);return;
        }
        if(!eligible(player))return;
        double reach=towLength(player);
        var carts=player.getWorld().getEntitiesByClass(CartEntity.class,player.getBoundingBox().expand(reach+1.5,1.5,reach+1.5),
                cart->!cart.hitched() && atHitch(cart,player));
        carts.stream().min(Comparator.comparingDouble(cart->cart.local(0,0,reach).squaredDistanceTo(player.getPos())))
                .filter(cart->cart.hitch(player,player,false))
                .ifPresent(cart->player.sendMessage(Text.translatable("message.ssc-extras.cart.hitched"),true));
    }
    /** Native use-entity callback, before a mount's own riding/leashing interaction. */
    public static ActionResult useMount(PlayerEntity player,Entity target) {
        if(player.isSpectator() || !(target instanceof LivingEntity mount) || !eligible(mount))return ActionResult.PASS;
        CartEntity cart;
        if(player.getWorld().isClient)cart=player.getWorld().getEntitiesByClass(CartEntity.class,player.getBoundingBox().expand(12),
                c->c.handLed() && c.hauler()==player).stream().findFirst().orElse(null);
        else cart=((State)player).sscExtras$towedCart();
        if(cart==null || !cart.handLed() || cart.isRemoved())return ActionResult.PASS;
        if(player.getWorld().isClient)return ActionResult.SUCCESS;
        if(cart.transfer(player,mount)) {
            player.sendMessage(Text.translatable("message.ssc-extras.cart.hitched"),true);return ActionResult.SUCCESS;
        }
        player.sendMessage(Text.translatable("message.ssc-extras.cart.no_hauler"),true);return ActionResult.FAIL;
    }
    public static boolean eligible(LivingEntity entity) {
        if (!entity.isAlive() || entity.hasVehicle() || entity.isBaby()) return false;
        if (entity instanceof PlayerEntity player)
            return !player.isSpectator() && !RuneboundGuardian.state(player).detached
                    && (DrakeRiding.mountForm(player) || DrakeRiding.quadruped(player) || sscextras.entities.golem.DrakeGolem.is(player));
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
    /** Shared shaft reach for manual players and supervised workers; attach still checks eligibility. */
    public static boolean atHitch(CartEntity cart,LivingEntity entity) {
        return Math.abs(cart.getY()-entity.getY())<1.25
                && cart.local(0,0,towLength(entity)).subtract(entity.getPos()).horizontalLengthSquared()<1.5*1.5;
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
        } else if (entity instanceof sscextras.entities.golem.DrakeWorkerEntity worker) {
            worker.spendEnergy(distance*.008);
        }
    }
}
