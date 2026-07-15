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
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.neoforged.fml.ModList;

public final class PriorityController {
    private static final double EPSILON = 0.0001D;
    private static final PriorityController INSTANCE = new PriorityController();

    private final Map<UUID, PlayerMotionState> motionStates = new HashMap<>();
    private final Map<ResourceKey<Level>, Long2DoubleOpenHashMap> influenceByDimension = new HashMap<>();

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
        if (this.getResolvedMode() == CompatibilityMode.DISABLED) {
            this.clearInfluences(server);
            return;
        }

        if (server.getTickCount() % Config.RECOMPUTE_INTERVAL_TICKS.get() != 0) {
            return;
        }

        for (ServerLevel level : server.getAllLevels()) {
            Long2DoubleOpenHashMap oldInfluence = this.influenceByDimension.get(level.dimension());
            Long2DoubleOpenHashMap newInfluence = this.computeInfluenceMap(level);
            LongSet changedChunks = this.diff(oldInfluence, newInfluence);
            this.influenceByDimension.put(level.dimension(), newInfluence);
            if (!changedChunks.isEmpty()) {
                QueuePriorityHooks.refreshQueuedChunks(level, changedChunks);
            }
        }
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

    public double getInfluence(ServerLevel level, long chunkPos) {
        Long2DoubleOpenHashMap influenceMap = this.influenceByDimension.get(level.dimension());
        if (influenceMap == null) {
            return 0.0D;
        }

        return influenceMap.get(chunkPos);
    }

    private void clearInfluences(MinecraftServer server) {
        if (this.influenceByDimension.isEmpty()) {
            return;
        }

        for (ServerLevel level : server.getAllLevels()) {
            Long2DoubleOpenHashMap oldInfluence = this.influenceByDimension.remove(level.dimension());
            if (oldInfluence != null && !oldInfluence.isEmpty()) {
                LongSet changedChunks = new LongOpenHashSet(oldInfluence.keySet());
                QueuePriorityHooks.refreshQueuedChunks(level, changedChunks);
            }
        }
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

    private LongSet diff(Long2DoubleOpenHashMap oldInfluence, Long2DoubleOpenHashMap newInfluence) {
        LongOpenHashSet changedChunks = new LongOpenHashSet();
        if (oldInfluence != null) {
            LongIterator iterator = oldInfluence.keySet().iterator();
            while (iterator.hasNext()) {
                long chunkPos = iterator.nextLong();
                if (Math.abs(oldInfluence.get(chunkPos) - newInfluence.get(chunkPos)) > EPSILON) {
                    changedChunks.add(chunkPos);
                }
            }
        }

        LongIterator iterator = newInfluence.keySet().iterator();
        while (iterator.hasNext()) {
            long chunkPos = iterator.nextLong();
            if (oldInfluence == null || Math.abs(oldInfluence.get(chunkPos) - newInfluence.get(chunkPos)) > EPSILON) {
                changedChunks.add(chunkPos);
            }
        }

        return changedChunks;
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
}