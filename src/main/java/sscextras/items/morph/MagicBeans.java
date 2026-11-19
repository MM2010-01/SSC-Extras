package sscextras.items.morph;

import java.util.List;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.recipe.*;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.*;
import sscextras.entities.player.bodymorph.AnatomyGrowthEffect;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.PawPads;

/** The stack carries one removable dye charge. All anatomy is owned by BodyMorphState. */
public final class MagicBeans extends AnatomyConsumableItem {
    public static final MagicBeans ITEM = new MagicBeans();
    public static final RecipeSerializer<MagicBeansDyeRecipe> DYE_RECIPE = new SpecialRecipeSerializer<>(MagicBeansDyeRecipe::new);
    private MagicBeans() { super("magic_beans", 0xd6a1ae); }
    public static void register() {
        PawPads.register();
        Registry.register(Registries.ITEM, BodyParts.id("magic_beans"), ITEM);
        Registry.register(Registries.RECIPE_SERIALIZER, BodyParts.id("magic_beans_dye"), DYE_RECIPE);
        ITEM.registerUses();
    }
    @Override protected List<Identifier> sites(PlayerEntity player) { return PawPads.GROWING.dyeSites(player, PawPads.present(player)); }
    @Override protected AnatomyGrowthEffect growthEffect() { return PawPads.GROWING; }
    @Override protected void afterGrowth(PlayerEntity player) { PawPads.retainCompleted(player); }
    public static boolean apply(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand) { return ITEM.applyTo(actor, target, hand); }
}
