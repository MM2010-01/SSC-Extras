package sscextras.entities.cart;

import java.util.*;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.entity.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.*;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.*;
import net.minecraft.inventory.*;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.*;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.*;
import sscextras.entities.drakes.DrakeRiding;

/** Native entity, passengers, inventory and tracking. The cart alone owns its hitch and contents. */
public final class CartEntity extends Entity implements Inventory,ExtendedScreenHandlerFactory {
    private static final TrackedData<Integer> HAULER=DataTracker.registerData(CartEntity.class,TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> HAND_LED=DataTracker.registerData(CartEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> OPEN=DataTracker.registerData(CartEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> WORKING=DataTracker.registerData(CartEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> BOARDING=DataTracker.registerData(CartEntity.class,TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Float> STEERING=DataTracker.registerData(CartEntity.class,TrackedDataHandlerRegistry.FLOAT);
    private final CartKind kind;
    private final DefaultedList<ItemStack> contents;
    private final Set<UUID> viewers=new HashSet<>();
    private UUID haulerUuid,ownerUuid;
    private LivingEntity linked;
    private Vec3d previousHauler;
    private boolean towLead;
    private boolean workOpen;
    private float health=20;
    private int workTicks,boardingTicks,lerpSteps;
    private double targetX,targetY,targetZ;
    private float targetYaw;
    public float wheelAngle,previousWheelAngle,cutterAngle,previousCutterAngle;
    public float lid,previousLid,gate,previousGate,park=1,previousPark=1;

    public CartEntity(EntityType<? extends CartEntity> type,World world,CartKind kind) {
        super(type,world);this.kind=kind;contents=DefaultedList.ofSize(kind.slots,ItemStack.EMPTY);setStepHeight(1);
    }
    public CartKind kind() { return kind; }
    @Override protected void initDataTracker() {
        dataTracker.startTracking(HAULER,0);dataTracker.startTracking(OPEN,false);
        dataTracker.startTracking(HAND_LED,false);
        dataTracker.startTracking(WORKING,false);dataTracker.startTracking(BOARDING,false);dataTracker.startTracking(STEERING,0f);
    }
    public LivingEntity hauler() {
        return getWorld().isClient ? getWorld().getEntityById(dataTracker.get(HAULER)) instanceof LivingEntity living?living:null : linked;
    }
    public boolean hitched() { return getWorld().isClient?dataTracker.get(HAULER)!=0:haulerUuid!=null; }
    public boolean handLed() { return dataTracker.get(HAND_LED); }
    public boolean working() { return dataTracker.get(WORKING); }
    /** Transient lid ownership for an assigned nearby handler; the event must close it on interruption. */
    public void workOpen(boolean value) {
        if (!getWorld().isClient) { workOpen = value; dataTracker.set(OPEN, workOpen || !viewers.isEmpty()); }
    }
    public float steering() { return dataTracker.get(STEERING); }
    public Vec3d forward() { return new Vec3d(-Math.sin(Math.toRadians(getYaw())),0,Math.cos(Math.toRadians(getYaw()))); }
    public Vec3d local(double x,double y,double z) {
        var f=forward();return getPos().add(f.z*x+f.x*z,y,-f.x*x+f.z*z);
    }
    public boolean hitch(LivingEntity mount,PlayerEntity owner,boolean hasLead) {
        return attach(mount,owner,hasLead,false);
    }
    public boolean leadBy(LivingEntity handler,boolean hasLead) {
        return attach(handler,handler instanceof PlayerEntity player?player:null,hasLead,true);
    }
    private boolean available(LivingEntity mount,boolean byHand) {
        if(getWorld().isClient || !(byHand?CartTowing.canLead(mount):CartTowing.eligible(mount)) || mount.getWorld()!=getWorld()
                || squaredDistanceTo(mount)>100 || hasPassengerDeep(mount))return false;
        var existing=((CartTowing.State)mount).sscExtras$towedCart();
        return existing==null || existing==this || existing.isRemoved();
    }
    private boolean attach(LivingEntity mount,PlayerEntity owner,boolean hasLead,boolean byHand) {
        if(hitched() || !available(mount,byHand))return false;
        connect(mount,owner,hasLead,byHand);return true;
    }
    /** Transfer the existing lead only after validating the destination; failure keeps the hand lead. */
    public boolean transfer(LivingEntity handler,LivingEntity mount) {
        if(!handLed() || linked!=handler || handler.squaredDistanceTo(mount)>36 || !available(mount,false))return false;
        CartTowing.release(this,linked);connect(mount,handler instanceof PlayerEntity player?player:null,towLead,false);return true;
    }
    private void connect(LivingEntity mount,PlayerEntity owner,boolean hasLead,boolean byHand) {
        linked=mount;haulerUuid=mount.getUuid();ownerUuid=owner==null?null:owner.getUuid();towLead=hasLead;
        dataTracker.set(HAND_LED,byHand);
        previousHauler=mount.getPos();dataTracker.set(HAULER,mount.getId());CartTowing.apply(this,mount);
    }
    public void unhitch(boolean refund) {
        if(linked!=null)CartTowing.release(this,linked);
        linked=null;haulerUuid=null;previousHauler=null;dataTracker.set(HAULER,0);dataTracker.set(STEERING,0f);
        if(refund && towLead && !getWorld().isClient && getWorld().getGameRules().getBoolean(GameRules.DO_ENTITY_DROPS))dropItem(Items.LEAD);
        towLead=false;
        dataTracker.set(HAND_LED,false);
    }
    public void haulerUnloaded(LivingEntity entity) {
        if(linked!=entity)return;
        var reason=entity.getRemovalReason();
        if(!entity.isAlive() || CartTowing.overstretched(this,entity) || reason==RemovalReason.KILLED || reason==RemovalReason.DISCARDED || reason==RemovalReason.CHANGED_DIMENSION)unhitch(true);
        else {CartTowing.release(this,entity);linked=null;previousHauler=null;dataTracker.set(HAULER,0);}
    }
    private void resolveHauler() {
        if(linked!=null || haulerUuid==null || age%20!=0 || !(getWorld() instanceof ServerWorld world))return;
        if(world.getEntity(haulerUuid) instanceof LivingEntity found) {
            var existing=((CartTowing.State)found).sscExtras$towedCart();
            if(!(handLed()?CartTowing.canLead(found):CartTowing.eligible(found)) || CartTowing.overstretched(this,found) || existing!=null && existing!=this) {unhitch(true);return;}
            linked=found;previousHauler=found.getPos();dataTracker.set(HAULER,found.getId());CartTowing.apply(this,found);
        }
    }
    @Override public void tick() {
        super.tick();Vec3d before=getPos();
        previousWheelAngle=wheelAngle;previousCutterAngle=cutterAngle;
        previousLid=lid;previousGate=gate;previousPark=park;
        if(getWorld().isClient) {
            if(lerpSteps>0) {
                setPosition(getX()+(targetX-getX())/lerpSteps,getY()+(targetY-getY())/lerpSteps,getZ()+(targetZ-getZ())/lerpSteps);
                setYaw(getYaw()+MathHelper.wrapDegrees(targetYaw-getYaw())/lerpSteps);lerpSteps--;
            }
        } else {
            resolveHauler();
            if(linked!=null && (linked.isRemoved() || linked.getWorld()!=getWorld()))haulerUnloaded(linked);
            // A posture/form change is not an unload; release its hitch immediately.
            if(linked!=null && !(handLed()?CartTowing.canLead(linked):CartTowing.eligible(linked)))unhitch(true);
            Vec3d horizontal=Vec3d.ZERO;
            if(linked!=null) {
                var difference=linked.getPos().subtract(getPos());double span=difference.horizontalLength();
                double length=CartTowing.towLength(linked);
                if(CartTowing.overstretched(this,linked))unhitch(true);
                else {
                    CartTowing.apply(this,linked);
                    if(previousHauler!=null)CartTowing.exert(linked,linked.getPos().subtract(previousHauler).horizontalLength());
                    previousHauler=linked.getPos();
                    if(span>length) {
                        float heading=(float)(MathHelper.atan2(-difference.x,difference.z)*180/Math.PI);
                        setYaw(getYaw()+MathHelper.clamp(MathHelper.wrapDegrees(heading-getYaw()),-8,8));
                        dataTracker.set(STEERING,MathHelper.clamp(MathHelper.wrapDegrees(heading-getYaw()),-30,30));
                        double step=Math.min(.65,span-length);
                        horizontal=new Vec3d(difference.x/span*step,0,difference.z/span*step);
                    } else dataTracker.set(STEERING,MathHelper.lerp(.25f,steering(),0));
                }
            }
            double dy=isOnGround()?-.04:Math.max(-.8,getVelocity().y-.04);
            setVelocity(horizontal.x,dy,horizontal.z);move(MovementType.SELF,getVelocity());
            setVelocity(0,isOnGround()?0:getVelocity().y*.98,0);
            boolean changed=linked!=null && CartFarming.work(this,before,getPos());
            workTicks=changed?8:Math.max(0,workTicks-1);dataTracker.set(WORKING,workTicks>0);
            boardingTicks=Math.max(0,boardingTicks-1);dataTracker.set(BOARDING,boardingTicks>0);
            if(age%20==0) {
                viewers.removeIf(id->{var p=getWorld().getPlayerByUuid(id);return p==null || !(p.currentScreenHandler instanceof CartScreenHandler) || !canPlayerUse(p);});
                dataTracker.set(OPEN,workOpen || !viewers.isEmpty());
            }
        }
        var movement=getPos().subtract(before);double rolling=movement.horizontalLength();
        if(rolling<4) {
            wheelAngle+=(float)(rolling/.483*Math.signum(movement.dotProduct(forward())));
            if(working())cutterAngle+=(float)(rolling/.18);
        }
        lid=MathHelper.clamp(lid+(dataTracker.get(OPEN)?.1f:-.1f),0,1);
        gate=MathHelper.clamp(gate+(dataTracker.get(BOARDING)?.2f:-.1f),0,1);
        park=MathHelper.clamp(park+(hitched()?-.15f:.15f),0,1);
    }
    @Override public void updateTrackedPositionAndAngles(double x,double y,double z,float yaw,float pitch,int steps,boolean interpolate) {
        targetX=x;targetY=y;targetZ=z;targetYaw=yaw;lerpSteps=Math.max(1,steps);
    }
    @Override protected Box calculateBoundingBox() {
        if(kind==null)return super.calculateBoundingBox();
        double width=2.5,length=kind.length;
        double angle=Math.toRadians(getYaw()),x=(Math.abs(Math.cos(angle))*width+Math.abs(Math.sin(angle))*length)/2;
        double z=(Math.abs(Math.sin(angle))*width+Math.abs(Math.cos(angle))*length)/2;
        // Combined implement extends behind its axle while retaining the original forward hitch.
        var center=kind==CartKind.HARVESTER_SEEDER?getPos().subtract(forward().multiply(.55)):getPos();
        return new Box(center.x-x,getY(),center.z-z,center.x+x,getY()+kind.height,center.z+z);
    }
    @Override public boolean canHit() { return !isRemoved(); }
    @Override public boolean isCollidable() { return isAlive(); }
    @Override public boolean isPushable() { return false; }
    /** Block shapes supplied by the native movement solver are in world coordinates. */
    public boolean blocksMovement(VoxelShape shape) {
        var bounds = shape.getBoundingBox();
        return bounds.getXLength() > .5 || bounds.getZLength() > .5
                || bounds.getYLength() > .75 || bounds.maxY > getY() + .75;
    }
    @Override public boolean collidesWith(Entity other) {
        return other!=hauler() && !hasPassengerDeep(other) && (other.isCollidable() || other.isPushable()) && !isConnectedThroughVehicle(other);
    }
    @Override public boolean damage(DamageSource source,float amount) {
        if(isInvulnerableTo(source) || isRemoved())return false;
        if (source.getAttacker() instanceof PlayerEntity player && sscextras.items.guardian.GuardianEquipment.protects(player, this)) {
            sscextras.events.farm.FarmDiscipline.protectedAttack(player, this);
            return false;
        }
        if(getWorld().isClient)return true;
        health-=amount;
        if(health<=0 || source.getAttacker() instanceof PlayerEntity p && p.isCreative()) {
            unhitch(true);removeAllPassengers();
            if(getWorld().getGameRules().getBoolean(GameRules.DO_ENTITY_DROPS)) {
                ItemScatterer.spawn(getWorld(),this,this);clear();
                if(!(source.getAttacker() instanceof PlayerEntity p && p.isCreative()))dropStack(asStack());
            }
            discard();
        }
        return true;
    }
    private ItemStack asStack() { var stack=new ItemStack(Carts.ITEMS.get(kind));if(hasCustomName())stack.setCustomName(getCustomName());return stack; }
    @Override public ItemStack getPickBlockStack() { return asStack(); }
    @Override public ActionResult interact(PlayerEntity player,Hand hand) {
        if(player.isSpectator())return ActionResult.PASS;
        var held=player.getStackInHand(hand);
        if(held.isOf(Items.LEAD) || player.isSneaking() && hauler()==player) {
            if(!getWorld().isClient) {
                if(player.isSneaking())unhitch(true);
                else {
                    var ridden=player.getRootVehicle();
                    boolean attached=ridden instanceof LivingEntity mount && mount!=player && CartTowing.eligible(mount)
                            ? hitch(mount,player,!player.isCreative()):leadBy(player,!player.isCreative());
                    if(attached) {
                        if(!player.isCreative())held.decrement(1);
                    } else player.sendMessage(Text.translatable("message.ssc-extras.cart.no_hauler"),true);
                }
            }
            return ActionResult.success(getWorld().isClient);
        }
        if(kind==CartKind.PASSENGER) {
            if(!getWorld().isClient) {
                if(player.isSneaking()) {
                    var nearby=getWorld().getEntitiesByClass(MobEntity.class,getBoundingBox().expand(3),
                            mob->mob.isAlive() && !mob.hasVehicle() && DrakeRiding.humanoidPassenger(mob));
                    nearby.sort(Comparator.comparingDouble(this::squaredDistanceTo));boolean boarded=false;
                    for(var mob:nearby)if(mob.startRiding(this)){mob.detachLeash(true,true);boarded=true;break;}
                    if(!boarded)removeAllPassengers();
                } else player.startRiding(this);
                boardingTicks=15;dataTracker.set(BOARDING,true);
            }
        } else if(player instanceof ServerPlayerEntity server)server.openHandledScreen(this);
        return ActionResult.success(getWorld().isClient);
    }
    @Override protected boolean canAddPassenger(Entity passenger) {
        return kind.passengers>getPassengerList().size() && passenger!=hauler() && DrakeRiding.humanoidPassenger(passenger);
    }
    @Override protected void updatePassengerPosition(Entity passenger,PositionUpdater updater) {
        if(!hasPassenger(passenger))return;
        int seat=getPassengerList().indexOf(passenger);double side=seat%2==0?-.5875:.5875;
        // Anchor the rendered pelvis to the bench, rather than adding a boat/horse foot offset.
        boolean scaledNative=passenger instanceof PlayerEntity || passenger instanceof net.minecraft.entity.passive.MerchantEntity
                || passenger instanceof net.minecraft.entity.mob.IllagerEntity || passenger instanceof net.minecraft.entity.mob.WitchEntity;
        double pelvis=.75*(scaledNative?.9375:1)*virtuoel.pehkui.util.ScaleUtils.getModelHeightScale(passenger);
        if(passenger instanceof LivingEntity living && living.isBaby())pelvis*=.5;
        var at=local(side,1.3125-pelvis,seat<2?-.4375:.4375);
        updater.accept(passenger,at.x,at.y,at.z);
        if(passenger instanceof LivingEntity living)living.bodyYaw=getYaw()+(side<0?-90:90);
    }
    @Override protected void removePassenger(Entity passenger) { super.removePassenger(passenger);boardingTicks=15; }
    @Override public Vec3d updatePassengerForDismount(LivingEntity passenger) {
        for(double side:new double[]{1.8,-1.8,0})for(double back:new double[]{-1.9,1.9}) {
            var at=local(side,0,back);var pos=BlockPos.ofFloored(at);
            for(int rise=0;rise<=1;rise++) {
                var floor=getWorld().getBlockState(pos.down()).getCollisionShape(getWorld(),pos.down());
                var point=Vec3d.ofBottomCenter(pos);
                if(!floor.isEmpty() && getWorld().isSpaceEmpty(passenger,passenger.getDimensions(EntityPose.STANDING).getBoxAt(point)))return point;
                pos=pos.up();
            }
        }
        return super.updatePassengerForDismount(passenger);
    }
    @Override public void remove(RemovalReason reason) {
        if(linked!=null)CartTowing.release(this,linked);
        linked=null;previousHauler=null;viewers.clear();super.remove(reason);
    }
    public PlayerEntity farmingPlayer() {
        if(linked instanceof PlayerEntity player)return player;
        if(linked!=null && linked.getControllingPassenger() instanceof PlayerEntity player)return player;
        return ownerUuid==null?null:getWorld().getPlayerByUuid(ownerUuid);
    }
    @Override protected void writeCustomDataToNbt(NbtCompound tag) {
        Inventories.writeNbt(tag,contents);tag.putFloat("CartHealth",health);tag.putBoolean("TowLead",towLead);tag.putBoolean("HandLed",handLed());
        if(haulerUuid!=null)tag.putUuid("Hauler",haulerUuid);if(ownerUuid!=null)tag.putUuid("CartOwner",ownerUuid);
    }
    @Override protected void readCustomDataFromNbt(NbtCompound tag) {
        contents.clear();Inventories.readNbt(tag,contents);health=tag.contains("CartHealth")?MathHelper.clamp(tag.getFloat("CartHealth"),1,20):20;
        haulerUuid=tag.containsUuid("Hauler")?tag.getUuid("Hauler"):null;ownerUuid=tag.containsUuid("CartOwner")?tag.getUuid("CartOwner"):null;
        towLead=tag.getBoolean("TowLead");dataTracker.set(HAND_LED,tag.getBoolean("HandLed"));linked=null;previousHauler=null;
    }
    @Override public Packet<ClientPlayPacketListener> createSpawnPacket() { return new EntitySpawnS2CPacket(this); }
    @Override public int size() { return contents.size(); }
    @Override public boolean isEmpty() { return contents.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getStack(int slot) { return contents.get(slot); }
    @Override public ItemStack removeStack(int slot,int amount) { return Inventories.splitStack(contents,slot,amount); }
    @Override public ItemStack removeStack(int slot) { return Inventories.removeStack(contents,slot); }
    @Override public void setStack(int slot,ItemStack stack) { contents.set(slot,stack);stack.setCount(Math.min(stack.getCount(),Math.min(getMaxCountPerStack(),stack.getMaxCount()))); }
    @Override public void markDirty() { }
    @Override public void clear() { contents.clear(); }
    @Override public boolean isValid(int slot,ItemStack stack) { return kind!=CartKind.SEEDER || CartFarming.seed(stack); }
    @Override public boolean canPlayerUse(PlayerEntity player) { return isAlive() && player.isAlive() && player.getWorld()==getWorld() && player.squaredDistanceTo(this)<=64; }
    @Override public void onOpen(PlayerEntity player) { if(!getWorld().isClient){viewers.add(player.getUuid());dataTracker.set(OPEN,true);} }
    @Override public void onClose(PlayerEntity player) { if(!getWorld().isClient){viewers.remove(player.getUuid());dataTracker.set(OPEN,workOpen || !viewers.isEmpty());} }
    @Override public ScreenHandler createMenu(int syncId,PlayerInventory inventory,PlayerEntity player) { return new CartScreenHandler(syncId,inventory,this); }
    @Override public void writeScreenOpeningData(ServerPlayerEntity player,PacketByteBuf buf) { buf.writeVarInt(size()); }
}
