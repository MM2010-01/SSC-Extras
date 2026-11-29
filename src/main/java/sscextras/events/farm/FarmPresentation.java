package sscextras.events.farm;
public interface FarmPresentation {
    int COMMAND_COLLAR = 10;
    String sscExtras$farmName();
    void sscExtras$farmName(String value);
    int sscExtras$fitting();
    void sscExtras$fitting(int value);
    float sscExtras$fitting(float delta);
    float sscExtras$actionTicks(float delta);
    java.util.UUID sscExtras$workCart();
    void sscExtras$workCart(java.util.UUID value);
    net.minecraft.util.math.GlobalPos sscExtras$sightPedestal();
    void sscExtras$sightPedestal(net.minecraft.util.math.GlobalPos value);
    static int fitting(net.minecraft.entity.player.PlayerEntity player){return ((FarmPresentation)player).sscExtras$fitting() & 255;}
    static int action(net.minecraft.entity.player.PlayerEntity player){return ((FarmPresentation)player).sscExtras$fitting() >>> 8 & 255;}
    static int actionTicks(net.minecraft.entity.player.PlayerEntity player){return ((FarmPresentation)player).sscExtras$fitting() >>> 16 & 4095;}
    /** Client tick snapshots, interpolated together for the body, equipment and device. */
    static float fitting(net.minecraft.entity.player.PlayerEntity player,float delta){return ((FarmPresentation)player).sscExtras$fitting(delta);}
    static float actionTicks(net.minecraft.entity.player.PlayerEntity player,float delta){return ((FarmPresentation)player).sscExtras$actionTicks(delta);}
    static boolean cursed(net.minecraft.entity.player.PlayerEntity player){return (((FarmPresentation)player).sscExtras$fitting() & 1 << 28) != 0;}
    static void fitting(net.minecraft.entity.player.PlayerEntity player,int extension,int action,int ticks,boolean cursed){
        ((FarmPresentation)player).sscExtras$fitting(extension & 255 | (action & 255) << 8
                | Math.min(4095,Math.max(0,ticks)) << 16 | (cursed ? 1 << 28 : 0));
    }
}
