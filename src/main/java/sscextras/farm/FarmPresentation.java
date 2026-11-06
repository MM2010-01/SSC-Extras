package sscextras.farm;
public interface FarmPresentation {
    String sscExtras$farmName();
    void sscExtras$farmName(String value);
    int sscExtras$fitting();
    void sscExtras$fitting(int value);
    static int fitting(net.minecraft.entity.player.PlayerEntity player){return ((FarmPresentation)player).sscExtras$fitting() & 255;}
}
