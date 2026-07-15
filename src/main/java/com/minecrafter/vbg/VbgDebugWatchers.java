package com.minecrafter.vbg;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class VbgDebugWatchers {
    private static final int WATCH_INTERVAL_TICKS = 10;
    private static final VbgDebugWatchers INSTANCE = new VbgDebugWatchers();

    private final Map<UUID, WatchSession> sessions = new HashMap<>();

    private VbgDebugWatchers() {
    }

    static VbgDebugWatchers get() {
        return INSTANCE;
    }

    void watchStatus(UUID watcherId) {
        this.sessions.put(watcherId, new WatchSession(WatchType.STATUS, null, 10));
    }

    void watchPlayer(UUID watcherId, UUID targetPlayerId) {
        this.sessions.put(watcherId, new WatchSession(WatchType.PLAYER, targetPlayerId, 10));
    }

    void watchTop(UUID watcherId, int limit) {
        this.sessions.put(watcherId, new WatchSession(WatchType.TOP, null, Math.max(1, limit)));
    }

    boolean stopWatching(UUID watcherId) {
        return this.sessions.remove(watcherId) != null;
    }

    void onServerTick(MinecraftServer server) {
        if (this.sessions.isEmpty() || server.getTickCount() % WATCH_INTERVAL_TICKS != 0) {
            return;
        }

        java.util.Iterator<Map.Entry<UUID, WatchSession>> iterator = this.sessions.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, WatchSession> entry = iterator.next();
            ServerPlayer watcher = server.getPlayerList().getPlayer(entry.getKey());
            if (watcher == null) {
                iterator.remove();
                continue;
            }

            WatchSession session = entry.getValue();
            List<Component> lines = switch (session.type()) {
                case STATUS -> VbgDebugCommands.buildStatusLines(server);
                case PLAYER -> buildPlayerWatchLines(server, session.targetPlayerId());
                case TOP -> VbgDebugCommands.buildTopLines(watcher.serverLevel(), session.topLimit());
            };

            for (Component line : lines) {
                watcher.sendSystemMessage(line);
            }
        }
    }

    void sendSnapshot(MinecraftServer server, UUID watcherId) {
        WatchSession session = this.sessions.get(watcherId);
        if (session == null) {
            return;
        }

        ServerPlayer watcher = server.getPlayerList().getPlayer(watcherId);
        if (watcher == null) {
            this.sessions.remove(watcherId);
            return;
        }

        List<Component> lines = switch (session.type()) {
            case STATUS -> VbgDebugCommands.buildStatusLines(server);
            case PLAYER -> buildPlayerWatchLines(server, session.targetPlayerId());
            case TOP -> VbgDebugCommands.buildTopLines(watcher.serverLevel(), session.topLimit());
        };

        for (Component line : lines) {
            watcher.sendSystemMessage(line);
        }
    }

    private static List<Component> buildPlayerWatchLines(MinecraftServer server, UUID targetPlayerId) {
        if (targetPlayerId == null) {
            return List.of(Component.literal("[VBG] watched player target missing"));
        }

        ServerPlayer target = server.getPlayerList().getPlayer(targetPlayerId);
        if (target == null) {
            return List.of(Component.literal("[VBG] watched player is offline"));
        }

        return VbgDebugCommands.buildPlayerLines(target);
    }

    private enum WatchType {
        STATUS,
        PLAYER,
        TOP
    }

    private record WatchSession(WatchType type, UUID targetPlayerId, int topLimit) {
    }
}
