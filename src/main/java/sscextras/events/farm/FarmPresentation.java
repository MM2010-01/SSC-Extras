package sscextras.events.farm;
public interface FarmPresentation {
    String sscExtras$farmName();
    void sscExtras$farmName(String value);
    int sscExtras$fitting();
    void sscExtras$fitting(int value);
    java.util.UUID sscExtras$workCart();
    void sscExtras$workCart(java.util.UUID value);
    static int fitting(net.minecraft.entity.player.PlayerEntity player){return ((FarmPresentation)player).sscExtras$fitting() & 255;}
    static int action(net.minecraft.entity.player.PlayerEntity player){return ((FarmPresentation)player).sscExtras$fitting() >>> 8 & 255;}
    static int actionTicks(net.minecraft.entity.player.PlayerEntity player){return ((FarmPresentation)player).sscExtras$fitting() >>> 16 & 4095;}
    static boolean cursed(net.minecraft.entity.player.PlayerEntity player){return (((FarmPresentation)player).sscExtras$fitting() & 1 << 28) != 0;}
    static void fitting(net.minecraft.entity.player.PlayerEntity player,int extension,int action,int ticks,boolean cursed){
        ((FarmPresentation)player).sscExtras$fitting(extension & 255 | (action & 255) << 8
                | Math.min(4095,Math.max(0,ticks)) << 16 | (cursed ? 1 << 28 : 0));
    }
}
