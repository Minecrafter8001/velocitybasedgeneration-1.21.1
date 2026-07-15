package com.minecrafter.vbg;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

public final class VbgDebugCommands {
    private static final int MAX_TOP_LIMIT = 50;

    private VbgDebugCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("vbgdebug")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status")
                        .executes(context -> runStatus(context.getSource())))
                .then(Commands.literal("recompute")
                        .executes(context -> runRecompute(context.getSource())))
                .then(Commands.literal("player")
                        .executes(context -> runPlayer(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(context -> runPlayer(context.getSource(), EntityArgument.getPlayer(context, "target")))))
                .then(Commands.literal("top")
                        .executes(context -> runTop(context.getSource(), 10))
                        .then(Commands.argument("limit", IntegerArgumentType.integer(1, MAX_TOP_LIMIT))
                                .executes(context -> runTop(context.getSource(), IntegerArgumentType.getInteger(context, "limit"))))));
    }

    private static int runStatus(CommandSourceStack source) {
        PriorityController controller = PriorityController.get();
        source.sendSuccess(() -> Component.literal("[VBG] configuredMode=" + Config.COMPATIBILITY_MODE.get()
                + ", resolvedMode=" + controller.getResolvedMode()
                + ", trackedPlayers=" + controller.getTrackedPlayerCount()), false);

        List<PriorityController.DimensionDebugInfo> dimensions = controller.getDimensionDebugInfo(source.getServer());
        if (dimensions.isEmpty()) {
            source.sendSuccess(() -> Component.literal("[VBG] no loaded dimensions"), false);
            return 1;
        }

        for (PriorityController.DimensionDebugInfo info : dimensions) {
            source.sendSuccess(() -> Component.literal("[VBG] " + info.dimensionId()
                    + " influenceChunks=" + info.influenceChunks()
                    + ", activeTickets=" + info.activeTickets()), false);
        }

        return 1;
    }

    private static int runRecompute(CommandSourceStack source) {
        PriorityController.get().recomputeNow(source.getServer());
        source.sendSuccess(() -> Component.literal("[VBG] recompute completed"), true);
        return 1;
    }

    private static int runPlayer(CommandSourceStack source, ServerPlayer player) {
        PriorityController.PlayerDebugInfo info = PriorityController.get().getPlayerDebugInfo(player);
        source.sendSuccess(() -> Component.literal("[VBG] player=" + player.getGameProfile().getName()
                + ", tracked=" + info.tracked()
                + ", ready=" + info.ready()
                + ", emaX=" + format3(info.emaX())
                + ", emaZ=" + format3(info.emaZ())
                + ", speed=" + format3(info.speed())), false);
        return 1;
    }

    private static int runTop(CommandSourceStack source, int limit) {
        Level level = source.getLevel();
        List<PriorityController.ChunkDebugInfo> top = PriorityController.get().getTopInfluenceChunks(level.dimension(), limit);
        source.sendSuccess(() -> Component.literal("[VBG] top influence chunks in "
                + level.dimension().location() + " (limit=" + limit + ")"), false);

        if (top.isEmpty()) {
            source.sendSuccess(() -> Component.literal("[VBG] no influence chunks tracked"), false);
            return 1;
        }

        for (int index = 0; index < top.size(); index++) {
            int rank = index + 1;
            PriorityController.ChunkDebugInfo chunk = top.get(index);
            source.sendSuccess(() -> Component.literal("[VBG] #" + rank
                    + " chunk=(" + chunk.chunkX() + ", " + chunk.chunkZ() + ")"
                    + " score=" + format3(chunk.score())), false);
        }

        return top.size();
    }

    private static String format3(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }
}
