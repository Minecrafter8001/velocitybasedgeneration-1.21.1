package com.minecrafter.vbg;

import com.minecrafter.vbg.mixin.ChunkTaskPriorityQueueAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkTaskPriorityQueue;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;

public final class QueuePriorityHooks {
    private static final Map<ServerLevel, Set<QueueSorterBridge>> REGISTERED_SORTERS = Collections.synchronizedMap(new WeakHashMap<>());

    private QueuePriorityHooks() {
    }

    public static void registerSorter(ServerLevel level, ChunkTaskPriorityQueueSorter sorter) {
        if (!(sorter instanceof QueueSorterBridge bridge)) {
            return;
        }

        bridge.vbg$setLevel(level);
        REGISTERED_SORTERS.computeIfAbsent(level, ignored -> Collections.newSetFromMap(new WeakHashMap<>())).add(bridge);
    }

    public static void refreshQueuedChunks(ServerLevel level, LongSet changedChunks) {
        Set<QueueSorterBridge> sorters = REGISTERED_SORTERS.get(level);
        if (sorters == null || sorters.isEmpty()) {
            return;
        }

        List<QueueSorterBridge> snapshot = new ArrayList<>(sorters);
        for (QueueSorterBridge sorter : snapshot) {
            sorter.vbg$refreshQueuedChunks(changedChunks);
        }
    }

    public static void enqueue(ChunkTaskPriorityQueue<?> queue, ServerLevel level, Optional<?> task, long chunkPos, int rawLevel) {
        QueueState state = queueState(queue);
        int effectiveLevel = effectiveLevel(level, chunkPos, rawLevel);
        Long2ObjectLinkedOpenHashMap<List<Optional<Object>>> bucket = state.taskQueue().get(effectiveLevel);
        @SuppressWarnings("unchecked")
        List<Optional<Object>> tasks = bucket.computeIfAbsent(chunkPos, ignored -> new ArrayList<>());
        tasks.add((Optional<Object>) task);
        state.firstQueue(Math.min(state.firstQueue(), effectiveLevel));
        reorderWithinBucket(bucket, chunkPos, tasks, preferFront(level, chunkPos));
    }

    public static void reprioritizeChunk(ChunkTaskPriorityQueue<?> queue, ServerLevel level, long chunkPos, int rawLevel) {
        QueueState state = queueState(queue);
        int currentBucket = findCurrentBucket(state.taskQueue(), chunkPos);
        if (currentBucket < 0) {
            return;
        }

        Long2ObjectLinkedOpenHashMap<List<Optional<Object>>> sourceBucket = state.taskQueue().get(currentBucket);
        List<Optional<Object>> tasks = sourceBucket.remove(chunkPos);
        if (tasks == null || tasks.isEmpty()) {
            recalculateFirstQueue(state);
            return;
        }

        int effectiveLevel = effectiveLevel(level, chunkPos, rawLevel);
        Long2ObjectLinkedOpenHashMap<List<Optional<Object>>> destinationBucket = state.taskQueue().get(effectiveLevel);
        List<Optional<Object>> merged = destinationBucket.get(chunkPos);
        if (merged != null) {
            merged.addAll(tasks);
            tasks = merged;
        } else {
            destinationBucket.put(chunkPos, tasks);
        }

        reorderWithinBucket(destinationBucket, chunkPos, tasks, preferFront(level, chunkPos));
        recalculateFirstQueue(state);
    }

    public static void reprioritizeQueuedTasks(ChunkTaskPriorityQueue<?> queue, ServerLevel level, LongSet changedChunks) {
        LongIterator iterator = changedChunks.iterator();
        while (iterator.hasNext()) {
            long chunkPos = iterator.nextLong();
            reprioritizeChunk(queue, level, chunkPos, getCurrentQueueLevel(level, chunkPos));
        }
    }

    private static int effectiveLevel(ServerLevel level, long chunkPos, int rawLevel) {
        CompatibilityMode resolvedMode = PriorityController.get().getResolvedMode();
        if (level == null || resolvedMode == CompatibilityMode.DISABLED) {
            return clampLevel(rawLevel);
        }

        double influence = PriorityController.get().getInfluence(level, chunkPos);
        if (influence <= 0.0D || resolvedMode == CompatibilityMode.STRICT) {
            return clampLevel(rawLevel);
        }

        int maxShift = Config.MAXIMUM_FORWARD_BIAS.get();
        int shift = Math.max(0, Math.min(maxShift, (int) Math.ceil(influence * maxShift)));
        return clampLevel(rawLevel - shift);
    }

    private static boolean preferFront(ServerLevel level, long chunkPos) {
        CompatibilityMode resolvedMode = PriorityController.get().getResolvedMode();
        return level != null && resolvedMode != CompatibilityMode.DISABLED && PriorityController.get().getInfluence(level, chunkPos) > 0.0D;
    }

    private static int getCurrentQueueLevel(ServerLevel level, long chunkPos) {
        if (level == null) {
            return ChunkTaskPriorityQueue.PRIORITY_LEVEL_COUNT - 1;
        }

        ServerChunkCache chunkCache = level.getChunkSource();
        ChunkHolder holder = chunkCache.chunkMap.getVisibleChunkIfPresent(chunkPos);
        if (holder == null) {
            return ChunkTaskPriorityQueue.PRIORITY_LEVEL_COUNT - 1;
        }

        return clampLevel(holder.getQueueLevel());
    }

    private static void reorderWithinBucket(
        Long2ObjectLinkedOpenHashMap<List<Optional<Object>>> bucket,
        long chunkPos,
        List<Optional<Object>> tasks,
        boolean prioritize
    ) {
        if (prioritize) {
            bucket.putAndMoveToFirst(chunkPos, tasks);
        } else {
            bucket.putAndMoveToLast(chunkPos, tasks);
        }
    }

    private static int findCurrentBucket(List<Long2ObjectLinkedOpenHashMap<List<Optional<Object>>>> taskQueue, long chunkPos) {
        for (int index = 0; index < taskQueue.size(); index++) {
            if (taskQueue.get(index).containsKey(chunkPos)) {
                return index;
            }
        }

        return -1;
    }

    private static void recalculateFirstQueue(QueueState state) {
        int firstQueue = ChunkTaskPriorityQueue.PRIORITY_LEVEL_COUNT;
        for (int index = 0; index < state.taskQueue().size(); index++) {
            if (!state.taskQueue().get(index).isEmpty()) {
                firstQueue = index;
                break;
            }
        }

        state.firstQueue(firstQueue);
    }

    @SuppressWarnings("unchecked")
    private static QueueState queueState(ChunkTaskPriorityQueue<?> queue) {
        ChunkTaskPriorityQueueAccessor accessor = (ChunkTaskPriorityQueueAccessor) queue;
        return new QueueState(
            (List<Long2ObjectLinkedOpenHashMap<List<Optional<Object>>>>) (List<?>) accessor.vbg$getTaskQueue(),
            accessor.vbg$getFirstQueue(),
            accessor::vbg$setFirstQueue
        );
    }

    private static int clampLevel(int rawLevel) {
        return Math.max(0, Math.min(ChunkTaskPriorityQueue.PRIORITY_LEVEL_COUNT - 1, rawLevel));
    }

    public interface QueueSorterBridge {
        void vbg$setLevel(ServerLevel level);

        void vbg$refreshQueuedChunks(LongSet changedChunks);
    }

    private record QueueState(
        List<Long2ObjectLinkedOpenHashMap<List<Optional<Object>>>> taskQueue,
        int firstQueue,
        java.util.function.IntConsumer firstQueueSetter
    ) {
        void firstQueue(int updatedFirstQueue) {
            firstQueueSetter.accept(updatedFirstQueue);
        }
    }
}