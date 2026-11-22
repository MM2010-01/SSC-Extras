package sscextras.blocks.warren;

import java.util.List;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import sscextras.entities.kobold.KoboldMorph;
import sscextras.entities.kobold.KoboldParts;
import sscextras.entities.player.bodymorph.BodyMorphState;
import sscextras.entities.player.bodymorph.BodyMorphs;
import sscextras.screen.DialogueScreenFactory;

/** A warren dice table quotes one still-human anatomical group for a single roll. */
public final class HumanityTable extends Block {
    public static HumanityTable BLOCK;
    public static ScreenHandlerType<HumanityWager> SCREEN;
    static final int PRIZE = 4;
    private static final List<String> STAKES = List.of("nails", "pads", "tail", "feet", "legs",
            "hands", "arms", "neck", "torso", "head");

    private HumanityTable() { super(Settings.copy(Blocks.DARK_OAK_PLANKS)); }

    public static void register() {
        if (true) return; // Unreleased.
        var id = new Identifier("ssc-extras", "humanity_table");
        BLOCK = Registry.register(Registries.BLOCK, id, new HumanityTable());
        SCREEN = Registry.register(Registries.SCREEN_HANDLER, id, new ScreenHandlerType<>(HumanityWager::new, FeatureFlags.VANILLA_FEATURES));
    }

    static String nextStake(ServerPlayerEntity player) {
        if (!KoboldMorph.supported(player)) return null;
        var state = BodyMorphState.get(player);
        for (String row : STAKES) {
            var group = KoboldParts.targets(row);
            if (group.keySet().stream().anyMatch(site -> KoboldMorph.units(state, site) < KoboldMorph.MAX)
                    && BodyMorphs.canFit(player, group)) return row;
        }
        return null;
    }

    static Text part(String row) { return Text.translatable("gui.ssc-extras.morph.kobold_part." + row); }

    @Override public ActionResult onUse(BlockState state, World world, BlockPos pos,
            PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayerEntity server && !server.isSpectator() && hand == Hand.MAIN_HAND) {
            String stake = nextStake(server);
            if (stake == null) {
                server.sendMessage(Text.translatable("wager.ssc-extras.unavailable"), false);
            } else {
                var terms = Text.translatable("wager.ssc-extras.terms", PRIZE, part(stake));
                server.openHandledScreen(DialogueScreenFactory.of(terms, (id, inventory, visitor) ->
                        new HumanityWager(id, ScreenHandlerContext.create(world, pos), stake)));
            }
        }
        return ActionResult.success(world.isClient);
    }
}
