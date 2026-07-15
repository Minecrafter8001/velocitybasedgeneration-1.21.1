package com.minecrafter.vbg.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ChunkTaskPriorityQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChunkTaskPriorityQueue.class)
public interface ChunkTaskPriorityQueueAccessor {
    @Accessor("taskQueue")
    List<Long2ObjectLinkedOpenHashMap<List<Optional<Object>>>> vbg$getTaskQueue();

    @Accessor("firstQueue")
    int vbg$getFirstQueue();

    @Accessor("firstQueue")
    void vbg$setFirstQueue(int firstQueue);
}