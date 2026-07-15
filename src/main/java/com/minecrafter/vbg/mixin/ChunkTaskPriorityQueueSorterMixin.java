package com.minecrafter.vbg.mixin;

import com.minecrafter.vbg.QueuePriorityHooks;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.server.level.ChunkTaskPriorityQueue;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.util.thread.ProcessorHandle;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChunkTaskPriorityQueueSorter.class)
public abstract class ChunkTaskPriorityQueueSorterMixin implements QueuePriorityHooks.QueueSorterBridge {
    @Shadow
    @Final
    private Map<ProcessorHandle<?>, ChunkTaskPriorityQueue<? extends Function<ProcessorHandle<Unit>, ?>>> queues;

    @Unique
    private ServerLevel vbg$level;

    @Override
    public void vbg$setLevel(ServerLevel level) {
        this.vbg$level = level;
    }

    @Override
    public void vbg$refreshQueuedChunks(LongSet changedChunks) {
        if (this.vbg$level == null || changedChunks.isEmpty()) {
            return;
        }

        for (ChunkTaskPriorityQueue<? extends Function<ProcessorHandle<Unit>, ?>> queue : this.queues.values()) {
            QueuePriorityHooks.reprioritizeQueuedTasks(queue, this.vbg$level, changedChunks);
        }
    }

    @Redirect(
        method = "submit",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkTaskPriorityQueue;submit(Ljava/util/Optional;JI)V"
        )
    )
    private <T> void vbg$enqueueWithDirectionalPriority(
        ChunkTaskPriorityQueue<Function<ProcessorHandle<Unit>, T>> queue,
        Optional<Function<ProcessorHandle<Unit>, T>> task,
        long chunkPos,
        int rawLevel
    ) {
        QueuePriorityHooks.enqueue(queue, this.vbg$level, task, chunkPos, rawLevel);
    }

    @Redirect(
        method = "onLevelChange",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkTaskPriorityQueue;resortChunkTasks(ILnet/minecraft/world/level/ChunkPos;I)V"
        )
    )
    private <T> void vbg$reorderWithDirectionalPriority(
        ChunkTaskPriorityQueue<Function<ProcessorHandle<Unit>, T>> queue,
        int previousRawLevel,
        ChunkPos chunkPos,
        int nextRawLevel
    ) {
        QueuePriorityHooks.reprioritizeChunk(queue, this.vbg$level, chunkPos.toLong(), nextRawLevel);
    }
}