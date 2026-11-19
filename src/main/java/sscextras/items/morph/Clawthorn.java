package sscextras.items.morph;

import java.util.List;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.recipe.*;
import net.minecraft.registry.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.*;
import sscextras.entities.player.bodymorph.AnatomyGrowthEffect;
import sscextras.entities.player.bodymorph.BodyParts;
import sscextras.entities.player.bodymorph.Claws;

public final class Clawthorn extends AnatomyConsumableItem {
    public static final Clawthorn ITEM = new Clawthorn();
    public static final RecipeSerializer<AnatomyDyeRecipe> DYE_RECIPE = new SpecialRecipeSerializer<>(
            (id, category) -> new AnatomyDyeRecipe(id, category, ITEM, () -> Clawthorn.DYE_RECIPE));
    private Clawthorn() { super("clawthorn", 0xf4e8cc); }
    public static void register() {
        Claws.register();
        Registry.register(Registries.ITEM, BodyParts.id("clawthorn"), ITEM);
        Registry.register(Registries.RECIPE_SERIALIZER, BodyParts.id("clawthorn_dye"), DYE_RECIPE);
        ITEM.registerUses();
    }
    @Override protected List<Identifier> sites(PlayerEntity player) { return Claws.GROWING.dyeSites(player, Claws.present(player)); }
    @Override protected AnatomyGrowthEffect growthEffect() { return Claws.GROWING; }
    public static boolean apply(ServerPlayerEntity actor, ServerPlayerEntity target, Hand hand) { return ITEM.applyTo(actor, target, hand); }
}
