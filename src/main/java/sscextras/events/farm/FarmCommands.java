package sscextras.events.farm;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.effect.*;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import sscextras.events.drakes.DrakeOutpostOwnership;
import sscextras.events.*;
import sscextras.entities.golem.DrakeGolem;
import sscextras.items.guardian.GuardianEquipment;
import sscextras.entities.player.*;
import sscextras.events.rituals.*;
import sscextras.items.farm.FarmEquipment;

/** The physical collar owns requested fitting checkpoints and Clarity; FarmLabor owns progression. */
public final class FarmCommands {
    public static final net.minecraft.util.Identifier CONTROL = DrakeGolem.id("farm_command");
    public static final StatusEffect CLARITY = new StatusEffect(StatusEffectCategory.BENEFICIAL, 0xa8d9ff) {};
    private static final Map<ServerPlayerEntity, AssignedNpcEvent> RUNS = new WeakHashMap<>();
    private static final Map<ServerPlayerEntity, Presses> PRESSES = new WeakHashMap<>();
    private record Presses(long last, int count) { }
    private FarmCommands() { }
    public static ItemStack collar(net.minecraft.entity.player.PlayerEntity player) { return GuardianEquipment.equipped(player, "necklace"); }
    public static boolean commanded(net.minecraft.entity.player.PlayerEntity player) {
        return FarmEquipment.command(player);
    }
    /** A fully feral Golem follows its assigned work, without changing its physical collar. */
    public static boolean droneMind(net.minecraft.entity.player.PlayerEntity player) {
        return DrakeGolem.is(player) && sscextras.events.drakes.DrakeFeralization.mindRestricted(player);
    }
    public static boolean automatic(net.minecraft.entity.player.PlayerEntity player) {
        return (commanded(player) || droneMind(player)) && !clarity(player);
    }
    public static int clarityDuration(net.minecraft.entity.player.PlayerEntity player) {
        return commanded(player) && droneMind(player) ? 300 : 600;
    }
    public static void register() {
        Registry.register(Registries.STATUS_EFFECT, DrakeGolem.id("clarity"), CLARITY);
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->stop(handler.player));
        ServerLifecycleEvents.SERVER_STOPPING.register(server->{new ArrayList<>(RUNS.keySet()).forEach(FarmCommands::stop);PRESSES.clear();});
    }
    public static void stop(ServerPlayerEntity player) {
        var run=RUNS.remove(player); if(run!=null)run.finish(); PRESSES.remove(player);
    }
    public static void offence(ServerPlayerEntity player, BlockPos crime) {
        var binding=FarmEquipment.collar(player);
        if(binding==null || !binding.world().equals(player.getWorld().getRegistryKey()) || !binding.farm().contains(crime) || commanded(player))return;
        stop(player);
    }
    public static void tick(ServerPlayerEntity player) {
        var stack=collar(player);var binding=FarmEquipment.binding(stack);
        boolean eligible=player.isAlive()&&!player.isDisconnected()&&!player.isCreative()&&!player.isSpectator()&&DrakeGolem.is(player)
                &&binding!=null&&binding.world().equals(player.getWorld().getRegistryKey())&&binding.farm().contains(player.getBlockPos());
        if(!eligible){stop(player);player.removeStatusEffect(CLARITY);return;}
        var tag=stack.getOrCreateNbt();
        if(tag.getInt("FarmClarityTicks")>0){
            tag.putInt("FarmClarityTicks",tag.getInt("FarmClarityTicks")-1);stop(player);
            if(!player.hasStatusEffect(CLARITY))player.addStatusEffect(new StatusEffectInstance(CLARITY,tag.getInt("FarmClarityTicks"),0,false,false,true));
            if(tag.getInt("FarmClarityTicks")==0)player.removeStatusEffect(CLARITY);
            return;
        }
        player.removeStatusEffect(CLARITY);
        if(FarmConversionState.get(player.getServer()).admissions.containsKey(player.getUuid())){stop(player);return;}
        var run=RUNS.get(player);
        if(run!=null&&run.status()==NpcEvent.Status.FINISHED){RUNS.remove(player);run=null;}
        if(run!=null){
            if(run instanceof CommandRitual ritual)ritual.tick();
            return;
        }
        if(commanded(player))return;
        if(tag.getBoolean("FarmCommandRequested")){
            FarmLabor.interrupt(player);RUNS.put(player,new CommandRitual(player,binding,stack));
        }
    }
    public static boolean clarity(net.minecraft.entity.player.PlayerEntity player){
        // The effect is the native client projection; the bound collar remains the save owner.
        if(player.getWorld().isClient)return player.hasStatusEffect(CLARITY);
        var stack=collar(player);return FarmEquipment.binding(stack)!=null&&stack.getNbt().getInt("FarmClarityTicks")>0;
    }
    public static boolean ritualActive(ServerPlayerEntity player){var run=RUNS.get(player);return run!=null&&run.status()!=NpcEvent.Status.FINISHED;}
    /** Queue the same visible fitting for a purchased/ordered collar. Does not grant a second service reward. */
    public static boolean request(ServerPlayerEntity player){
        if(FarmEquipment.collar(player)==null||commanded(player))return false;
        collar(player).getOrCreateNbt().putBoolean("FarmCommandRequested",true);FarmLabor.interrupt(player);return true;
    }
    /** Same input-edge packet as capture. Rate-limited on the server; a held key cannot accumulate presses. */
    public static void struggle(ServerPlayerEntity player) {
        if(!automatic(player)||FarmEquipment.collar(player)==null||!PlayerControl.owns(player,CONTROL))return;
        long now=player.getWorld().getTime();var old=PRESSES.get(player);
        if(old!=null&&now-old.last()<2)return;
        int count=old==null||now-old.last()>40?1:old.count()+1;
        if(count<20){PRESSES.put(player,new Presses(now,count));return;}
        int duration=clarityDuration(player);
        collar(player).getOrCreateNbt().putInt("FarmClarityTicks",duration);
        FarmLabor.interrupt(player);PlayerControl.stop(player,CONTROL);stop(player);
        player.addStatusEffect(new StatusEffectInstance(CLARITY,duration,0,false,false,true));
        FarmLabor.hint(player,"clarity",duration/20);
    }
    private static final class CommandRitual extends AbstractRitual<CommandRitual> {
        private final ServerPlayerEntity player;
        private final FarmEquipment.Binding binding;
        private final ItemStack collar;
        private final RitualProgress progress;
        private VillagerEntity farmer;
        private PlayerControl.Handle control;
        CommandRitual(ServerPlayerEntity player,FarmEquipment.Binding binding,ItemStack collar){
            this(player,binding,collar,RitualProgress.read(collar.getOrCreateNbt().getCompound("FarmCommandRitual")));
        }
        private CommandRitual(ServerPlayerEntity player,FarmEquipment.Binding binding,ItemStack collar,RitualProgress progress){
            super(List.of(RitualStage.afterAndWhen("present_command",60,r->true,r->true),
                    RitualStage.afterAndWhen("fit_command",100,r->true,CommandRitual::fit)),progress);
            this.player=player;this.binding=binding;this.collar=collar;this.progress=progress;stages.resume();
        }
        private boolean fit(){
            if(!FarmEquipment.fitCommand(player,binding))return false;
            player.getWorld().playSound(null, player.getBlockPos(), net.minecraft.sound.SoundEvents.ITEM_ARMOR_EQUIP_CHAIN,
                    net.minecraft.sound.SoundCategory.PLAYERS, .8f, 1);
            collar.getOrCreateNbt().remove("FarmCommandRequested");
            FarmConversions.hint(player,"command_fitted");return true;
        }
        void tick(){
            if(collar(player)!=collar||!binding.equals(FarmEquipment.collar(player))){finish();return;}
            if(farmer!=null&&(!farmer.isAlive()||farmer.isRemoved()||farmer.getWorld()!=player.getWorld())){finish();return;}
            if(farmer==null){
                var candidates = FarmConversions.residents(player.getServerWorld(), binding.farm());
                candidates.sort(Comparator.comparingDouble(player::squaredDistanceTo));
                for(var candidate:candidates)
                    if(VillagerWork.canCarryProp(candidate)&&reserve(DrakeOutpostOwnership.get(player.getServer()).assignments(),List.of(player.getUuid(),candidate.getUuid()))){
                        farmer=candidate; farmer.wakeUp(); farmer.addCommandTag("ssc_extras_guardian_worker"); break;
                    }
                if(farmer==null)return;
            }
            boolean ready=farmer.squaredDistanceTo(player)<6.25&&farmer.canSee(player);
            if(!ready){VillagerWork.walk(farmer,player.getPos(),.8,true);releaseControl();return;}
            farmer.getNavigation().stop();farmer.getLookControl().lookAt(player);
            if (FarmLabor.resting(player)) sscextras.entities.golem.DrakeGolemBody.get(player).toggleStatue();
            if(control==null||!control.active())control=PlayerControl.tryStart(player,DrakeGolem.id("farm_command_ritual"),()->new PlayerBrain(){
                public net.minecraft.world.World world(){return player.getWorld();}
                public net.minecraft.util.math.Vec3d movement(){return net.minecraft.util.math.Vec3d.ZERO;}
                public boolean freeLook(){return true;}
                public void think(){player.setVelocity(net.minecraft.util.math.Vec3d.ZERO);}
                public void stop(){}
            },0);
            if(control==null)return;
            resume();RitualView.begin(player,this);
            if (progress.stage().equals("fit_command")) {
                VillagerWork.clearProp(farmer);
                FarmPresentation.fitting(player, 0, FarmPresentation.COMMAND_COLLAR, progress.elapsed(), false);
            } else VillagerWork.prop(farmer, FarmEquipment.stack(true, binding));
            if(progress.elapsed()%20==0)farmer.swingHand(Hand.MAIN_HAND);
            var result=stages.tick(this,1,true);collar.getOrCreateNbt().put("FarmCommandRitual",progress.write());
            if(result==RitualStageRunner.Result.COMPLETE){collar.getOrCreateNbt().remove("FarmCommandRitual");finish();}
        }
        private void releaseControl(){
            if (FarmPresentation.action(player) == FarmPresentation.COMMAND_COLLAR) ((FarmPresentation)player).sscExtras$fitting(0);
            if(control!=null&&control.active())control.close();control=null;RitualView.end(player,this);
        }
        @Override protected void releaseParticipants(){releaseControl();if(farmer!=null&&owns(farmer.getUuid()))VillagerWork.releaseWorker(farmer);}
    }
}
