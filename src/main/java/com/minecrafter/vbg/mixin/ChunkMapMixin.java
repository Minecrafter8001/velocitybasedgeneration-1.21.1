package com.minecrafter.vbg.mixin;

import com.minecrafter.vbg.QueuePriorityHooks;
import java.util.concurrent.Executor;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTaskPriorityQueueSorter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.entity.ChunkStatusUpdateListener;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.util.thread.BlockableEventLoop;
import com.mojang.datafixers.DataFixer;
import java.util.function.Supplier;
import net.minecraft.world.level.chunk.LightChunkGetter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Shadow
    @Final
    private ChunkTaskPriorityQueueSorter queueSorter;

    @Shadow
    @Final
    private ServerLevel level;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void vbg$registerQueueSorter(
        ServerLevel level,
        LevelStorageSource.LevelStorageAccess storageAccess,
        DataFixer dataFixer,
        StructureTemplateManager templateManager,
        Executor workerExecutor,
        BlockableEventLoop<Runnable> mainThreadExecutor,
        LightChunkGetter lightChunkGetter,
        ChunkGenerator chunkGenerator,
        ChunkProgressListener progressListener,
        ChunkStatusUpdateListener statusUpdateListener,
        Supplier<DimensionDataStorage> overworldDataStorage,
        int serverViewDistance,
        boolean sync,
        CallbackInfo ci
    ) {
        QueuePriorityHooks.registerSorter(this.level, this.queueSorter);
    }
}