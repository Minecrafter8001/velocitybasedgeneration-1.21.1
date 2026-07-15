package com.minecrafter.vbg;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.neoforged.fml.ModList;

public final class PriorityController {
    private static final double EPSILON = 0.0001D;
    private static final TicketType<ChunkPos> FORWARD_TICKET = TicketType.create("vbg_forward", Comparator.comparingLong(ChunkPos::toLong));
    private static final PriorityController INSTANCE = new PriorityController();

    private final Map<UUID, PlayerMotionState> motionStates = new HashMap<>();
    private final Map<ResourceKey<Level>, Long2DoubleOpenHashMap> influenceByDimension = new HashMap<>();
    private final Map<ResourceKey<Level>, LongSet> activeTicketsByDimension = new HashMap<>();

    private PriorityController() {
    }

    public static PriorityController get() {
        return INSTANCE;
    }

    public void onPlayerTick(ServerPlayer player) {
        this.motionStates.computeIfAbsent(player.getUUID(), ignored -> new PlayerMotionState()).sample(player);
    }

    public void resetPlayer(ServerPlayer player) {
        this.motionStates.computeIfAbsent(player.getUUID(), ignored -> new PlayerMotionState()).resetTo(player);
    }

    public void clearPlayer(UUID playerId) {
        PlayerMotionState state = this.motionStates.remove(playerId);
        if (state != null) {
            state.clear();
        }
    }

    public void onServerTick(MinecraftServer server) {
        CompatibilityMode resolvedMode = this.getResolvedMode();
        if (resolvedMode == CompatibilityMode.DISABLED) {
            this.clearInfluences(server);
            return;
        }

        if (server.getTickCount() % Config.RECOMPUTE_INTERVAL_TICKS.get() != 0) {
            return;
        }

        this.recomputeNow(server);
    }

    public void recomputeNow(MinecraftServer server) {
        CompatibilityMode resolvedMode = this.getResolvedMode();
        if (resolvedMode == CompatibilityMode.DISABLED) {
            this.clearInfluences(server);
            return;
        }

        for (ServerLevel level : server.getAllLevels()) {
            Long2DoubleOpenHashMap newInfluence = this.computeInfluenceMap(level);
            this.influenceByDimension.put(level.dimension(), newInfluence);
            this.syncForwardTickets(level, this.toTicketChunks(newInfluence), resolvedMode);
        }
    }

    public int getTrackedPlayerCount() {
        return this.motionStates.size();
    }

    public List<DimensionDebugInfo> getDimensionDebugInfo(MinecraftServer server) {
        List<DimensionDebugInfo> info = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            ResourceKey<Level> dimension = level.dimension();
            Long2DoubleOpenHashMap influenceMap = this.influenceByDimension.get(dimension);
            LongSet activeTickets = this.activeTicketsByDimension.get(dimension);
            int influenceCount = influenceMap == null ? 0 : influenceMap.size();
            int activeTicketCount = activeTickets == null ? 0 : activeTickets.size();
            info.add(new DimensionDebugInfo(dimension.location().toString(), influenceCount, activeTicketCount));
        }

        return info;
    }

    public PlayerDebugInfo getPlayerDebugInfo(ServerPlayer player) {
        PlayerMotionState state = this.motionStates.get(player.getUUID());
        if (state == null) {
            return new PlayerDebugInfo(false, false, 0.0D, 0.0D, 0.0D);
        }

        double emaX = state.emaX();
        double emaZ = state.emaZ();
        double speed = Math.sqrt(emaX * emaX + emaZ * emaZ);
        return new PlayerDebugInfo(true, state.isReady(), emaX, emaZ, speed);
    }

    public List<ChunkDebugInfo> getTopInfluenceChunks(ResourceKey<Level> dimension, int limit) {
        Long2DoubleOpenHashMap influenceMap = this.influenceByDimension.get(dimension);
        if (influenceMap == null || influenceMap.isEmpty()) {
            return List.of();
        }

        return influenceMap.keySet().longStream()
                .mapToObj(chunkPosLong -> {
                    ChunkPos chunkPos = new ChunkPos(chunkPosLong);
                    return new ChunkDebugInfo(chunkPos.x, chunkPos.z, influenceMap.get(chunkPosLong));
                })
                .sorted(Comparator.comparingDouble(ChunkDebugInfo::score).reversed())
                .limit(Math.max(0, limit))
                .collect(Collectors.toList());
    }

    public CompatibilityMode getResolvedMode() {
        CompatibilityMode configuredMode = Config.COMPATIBILITY_MODE.get();
        if (configuredMode != CompatibilityMode.AUTO) {
            return configuredMode;
        }

        if (ModList.get().isLoaded("c2me")) {
            return CompatibilityMode.DISABLED;
        }

        return CompatibilityMode.STANDARD;
    }

    private void clearInfluences(MinecraftServer server) {
        if (this.influenceByDimension.isEmpty() && this.activeTicketsByDimension.isEmpty()) {
            return;
        }

        for (ServerLevel level : server.getAllLevels()) {
            this.influenceByDimension.remove(level.dimension());
            LongSet activeTickets = this.activeTicketsByDimension.remove(level.dimension());
            if (activeTickets != null && !activeTickets.isEmpty()) {
                LongIterator iterator = activeTickets.iterator();
                while (iterator.hasNext()) {
                    this.removeForwardTicket(level.getChunkSource(), iterator.nextLong());
                }
            }
        }
    }

    private void syncForwardTickets(ServerLevel level, LongSet newTickets, CompatibilityMode resolvedMode) {
        LongSet oldTickets = this.activeTicketsByDimension.get(level.dimension());
        ServerChunkCache chunkSource = level.getChunkSource();
        if (oldTickets != null) {
            LongIterator iterator = oldTickets.iterator();
            while (iterator.hasNext()) {
                long chunkPos = iterator.nextLong();
                if (!newTickets.contains(chunkPos)) {
                    this.removeForwardTicket(chunkSource, chunkPos);
                }
            }
        }

        LongIterator iterator = newTickets.iterator();
        while (iterator.hasNext()) {
            long chunkPos = iterator.nextLong();
            if (oldTickets == null || !oldTickets.contains(chunkPos)) {
                this.addForwardTicket(chunkSource, chunkPos, resolvedMode);
            }
        }

        this.activeTicketsByDimension.put(level.dimension(), new LongOpenHashSet(newTickets));
    }

    private LongSet toTicketChunks(Long2DoubleOpenHashMap influenceMap) {
        return new LongOpenHashSet(influenceMap.keySet());
    }

    private void addForwardTicket(ServerChunkCache chunkSource, long chunkPosLong, CompatibilityMode resolvedMode) {
        ChunkPos chunkPos = new ChunkPos(chunkPosLong);
        int radius = resolvedMode == CompatibilityMode.STRICT ? 0 : 1;
        chunkSource.addRegionTicket(FORWARD_TICKET, chunkPos, radius, chunkPos);
    }

    private void removeForwardTicket(ServerChunkCache chunkSource, long chunkPosLong) {
        ChunkPos chunkPos = new ChunkPos(chunkPosLong);
        chunkSource.removeRegionTicket(FORWARD_TICKET, chunkPos, 0, chunkPos);
        chunkSource.removeRegionTicket(FORWARD_TICKET, chunkPos, 1, chunkPos);
    }

    private Long2DoubleOpenHashMap computeInfluenceMap(ServerLevel level) {
        Long2DoubleOpenHashMap influenceMap = new Long2DoubleOpenHashMap();
        influenceMap.defaultReturnValue(0.0D);
        WorldBorder worldBorder = level.getWorldBorder();
        double minimumSpeed = Config.MINIMUM_SPEED.get();
        double fullBiasSpeed = Math.max(minimumSpeed + EPSILON, Config.FULL_BIAS_SPEED.get());
        int maxChunksPerPlayer = Config.MAX_PROMOTED_CHUNKS_PER_PLAYER.get();
        double lookAheadDistance = Config.LOOK_AHEAD_DISTANCE.get();
        int lookAheadChunks = Math.max(1, Mth.ceil(lookAheadDistance / 16.0D));
        double halfConeRadians = Math.toRadians(Config.FORWARD_CONE_ANGLE_DEGREES.get() * 0.5D);
        double coneCosine = Math.cos(halfConeRadians);

        for (ServerPlayer player : level.players()) {
            PlayerMotionState state = this.motionStates.get(player.getUUID());
            if (state == null || !state.isReady()) {
                continue;
            }

            double velocityX = state.emaX();
            double velocityZ = state.emaZ();
            double speed = Math.sqrt(velocityX * velocityX + velocityZ * velocityZ);
            if (speed < minimumSpeed) {
                continue;
            }

            double speedWeight = smoothstep(minimumSpeed, fullBiasSpeed, speed);
            if (speedWeight <= 0.0D) {
                continue;
            }

            double forwardX = velocityX / speed;
            double forwardZ = velocityZ / speed;
            ChunkPos playerChunk = player.chunkPosition();
            List<CandidateChunk> candidates = new ArrayList<>();

            for (int offsetX = -lookAheadChunks; offsetX <= lookAheadChunks; offsetX++) {
                for (int offsetZ = -lookAheadChunks; offsetZ <= lookAheadChunks; offsetZ++) {
                    int chunkX = playerChunk.x + offsetX;
                    int chunkZ = playerChunk.z + offsetZ;
                    double centerX = (chunkX << 4) + 8.0D;
                    double centerZ = (chunkZ << 4) + 8.0D;
                    if (!worldBorder.isWithinBounds(BlockPos.containing(centerX, player.getY(), centerZ))) {
                        continue;
                    }

                    double toChunkX = centerX - player.getX();
                    double toChunkZ = centerZ - player.getZ();
                    double distance = Math.sqrt(toChunkX * toChunkX + toChunkZ * toChunkZ);
                    if (distance < EPSILON || distance > lookAheadDistance) {
                        continue;
                    }

                    double directionDot = ((toChunkX / distance) * forwardX) + ((toChunkZ / distance) * forwardZ);
                    double angularWeight = smoothstep(coneCosine, 1.0D, directionDot);
                    if (angularWeight <= 0.0D) {
                        continue;
                    }

                    double distanceWeight = 1.0D - smoothstep(0.0D, lookAheadDistance, distance);
                    double score = speedWeight * angularWeight * distanceWeight;
                    if (score <= 0.0D) {
                        continue;
                    }

                    candidates.add(new CandidateChunk(ChunkPos.asLong(chunkX, chunkZ), score));
                }
            }

            candidates.sort(Comparator.comparingDouble(CandidateChunk::score).reversed());
            int promoted = Math.min(maxChunksPerPlayer, candidates.size());
            for (int index = 0; index < promoted; index++) {
                CandidateChunk candidate = candidates.get(index);
                double existing = influenceMap.get(candidate.chunkPos());
                if (candidate.score() > existing) {
                    influenceMap.put(candidate.chunkPos(), candidate.score());
                }
            }
        }

        return influenceMap;
    }

    private static double smoothstep(double edge0, double edge1, double value) {
        if (edge0 >= edge1) {
            return value >= edge1 ? 1.0D : 0.0D;
        }

        double scaled = Mth.clamp((value - edge0) / (edge1 - edge0), 0.0D, 1.0D);
        return scaled * scaled * (3.0D - 2.0D * scaled);
    }

    private record CandidateChunk(long chunkPos, double score) {
    }

    public record DimensionDebugInfo(String dimensionId, int influenceChunks, int activeTickets) {
    }

    public record PlayerDebugInfo(boolean tracked, boolean ready, double emaX, double emaZ, double speed) {
    }

    public record ChunkDebugInfo(int chunkX, int chunkZ, double score) {
    }
}