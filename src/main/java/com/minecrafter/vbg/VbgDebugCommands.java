package com.minecrafter.vbg;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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
                        .executes(context -> runTop(context.getSource(), IntegerArgumentType.getInteger(context, "limit")))))
                .then(Commands.literal("watch")
                    .then(Commands.literal("status")
                        .executes(context -> runWatchStatus(context.getSource())))
                    .then(Commands.literal("player")
                        .executes(context -> runWatchPlayer(context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.player())
                            .executes(context -> runWatchPlayer(context.getSource(), EntityArgument.getPlayer(context, "target")))))
                    .then(Commands.literal("top")
                        .executes(context -> runWatchTop(context.getSource(), 10))
                        .then(Commands.argument("limit", IntegerArgumentType.integer(1, MAX_TOP_LIMIT))
                            .executes(context -> runWatchTop(context.getSource(), IntegerArgumentType.getInteger(context, "limit")))))
                    .then(Commands.literal("stop")
                        .executes(context -> runWatchStop(context.getSource())))));
    }

    private static int runStatus(CommandSourceStack source) {
            sendLines(source, buildStatusLines(source.getServer()));
        return 1;
    }

    private static int runRecompute(CommandSourceStack source) {
        PriorityController.get().recomputeNow(source.getServer());
        source.sendSuccess(() -> Component.literal("[VBG] recompute completed"), true);
        return 1;
    }

    private static int runPlayer(CommandSourceStack source, ServerPlayer player) {
        sendLines(source, buildPlayerLines(player));
        return 1;
    }

    private static int runTop(CommandSourceStack source, int limit) {
        sendLines(source, buildTopLines(source.getLevel(), limit));
        return 1;
    }

    static List<Component> buildStatusLines(MinecraftServer server) {
        PriorityController controller = PriorityController.get();
        List<Component> lines = new java.util.ArrayList<>();
        lines.add(Component.literal("[VBG] configuredMode=" + Config.COMPATIBILITY_MODE.get()
                + ", resolvedMode=" + controller.getResolvedMode()
                + ", trackedPlayers=" + controller.getTrackedPlayerCount()));

        List<PriorityController.DimensionDebugInfo> dimensions = controller.getDimensionDebugInfo(server);
        if (dimensions.isEmpty()) {
            lines.add(Component.literal("[VBG] no loaded dimensions"));
            return lines;
        }

        for (PriorityController.DimensionDebugInfo info : dimensions) {
            lines.add(Component.literal("[VBG] " + info.dimensionId()
                    + " influenceChunks=" + info.influenceChunks()
                    + ", activeTickets=" + info.activeTickets()));
        }

        return lines;
    }

    static List<Component> buildPlayerLines(ServerPlayer player) {
        PriorityController.PlayerDebugInfo info = PriorityController.get().getPlayerDebugInfo(player);
        return java.util.List.of(Component.literal("[VBG] player=" + player.getGameProfile().getName()
                + ", tracked=" + info.tracked()
                + ", ready=" + info.ready()
                + ", emaX=" + format3(info.emaX())
                + ", emaZ=" + format3(info.emaZ())
                + ", speed=" + format3(info.speed())));
    }

    static List<Component> buildTopLines(Level level, int limit) {
        List<Component> lines = new java.util.ArrayList<>();
        List<PriorityController.ChunkDebugInfo> top = PriorityController.get().getTopInfluenceChunks(level.dimension(), limit);
        lines.add(Component.literal("[VBG] top influence chunks in "
                + level.dimension().location() + " (limit=" + limit + ")"));

        if (top.isEmpty()) {
            lines.add(Component.literal("[VBG] no influence chunks tracked"));
            return lines;
        }

        for (int index = 0; index < top.size(); index++) {
            int rank = index + 1;
            PriorityController.ChunkDebugInfo chunk = top.get(index);
            lines.add(Component.literal("[VBG] #" + rank
                    + " chunk=(" + chunk.chunkX() + ", " + chunk.chunkZ() + ")"
                    + " score=" + format3(chunk.score())));
        }

        return lines;
    }

    private static int runWatchStatus(CommandSourceStack source) {
        ServerPlayer watcher = requirePlayer(source);
        if (watcher == null) {
            return 0;
        }

        VbgDebugWatchers.get().watchStatus(watcher.getUUID());
        source.sendSuccess(() -> Component.literal("[VBG] watch status started (0.5s interval). Use /vbgdebug watch stop to stop."), false);
        VbgDebugWatchers.get().sendSnapshot(source.getServer(), watcher.getUUID());
        return 1;
    }

    private static int runWatchPlayer(CommandSourceStack source, ServerPlayer target) {
        ServerPlayer watcher = requirePlayer(source);
        if (watcher == null) {
            return 0;
        }

        VbgDebugWatchers.get().watchPlayer(watcher.getUUID(), target.getUUID());
        source.sendSuccess(() -> Component.literal("[VBG] watch player started for "
                + target.getGameProfile().getName() + " (0.5s interval). Use /vbgdebug watch stop to stop."), false);
        VbgDebugWatchers.get().sendSnapshot(source.getServer(), watcher.getUUID());
        return 1;
    }

    private static int runWatchTop(CommandSourceStack source, int limit) {
        ServerPlayer watcher = requirePlayer(source);
        if (watcher == null) {
            return 0;
        }

        VbgDebugWatchers.get().watchTop(watcher.getUUID(), limit);
        source.sendSuccess(() -> Component.literal("[VBG] watch top started (limit=" + limit
                + ", 0.5s interval). Use /vbgdebug watch stop to stop."), false);
        VbgDebugWatchers.get().sendSnapshot(source.getServer(), watcher.getUUID());
        return 1;
    }

    private static int runWatchStop(CommandSourceStack source) {
        ServerPlayer watcher = requirePlayer(source);
        if (watcher == null) {
            return 0;
        }

        boolean stopped = VbgDebugWatchers.get().stopWatching(watcher.getUUID());
        if (stopped) {
            source.sendSuccess(() -> Component.literal("[VBG] watch stopped"), false);
            return 1;
        }

        source.sendFailure(Component.literal("[VBG] no active watch"));
        return 0;
    }

    private static ServerPlayer requirePlayer(CommandSourceStack source) {
        try {
            return source.getPlayerOrException();
        } catch (CommandSyntaxException exception) {
            source.sendFailure(Component.literal("[VBG] watch commands require an in-game player source"));
            return null;
        }
    }

    private static void sendLines(CommandSourceStack source, List<Component> lines) {
        for (Component line : lines) {
            source.sendSuccess(() -> line, false);
        }
    }

    private static String format3(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }
}
