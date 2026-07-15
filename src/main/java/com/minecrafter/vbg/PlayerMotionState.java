package com.minecrafter.vbg;

import net.minecraft.server.level.ServerPlayer;

final class PlayerMotionState {
    private boolean initialized;
    private double previousX;
    private double previousZ;
    private double emaX;
    private double emaZ;
    private int cooldownTicks;

    void sample(ServerPlayer player) {
        double currentX = player.getX();
        double currentZ = player.getZ();
        if (!this.initialized) {
            this.initialized = true;
            this.previousX = currentX;
            this.previousZ = currentZ;
            this.emaX = 0.0D;
            this.emaZ = 0.0D;
            return;
        }

        double deltaX = currentX - this.previousX;
        double deltaZ = currentZ - this.previousZ;
        this.previousX = currentX;
        this.previousZ = currentZ;

        double teleportThreshold = Config.TELEPORT_RESET_DISTANCE.get();
        if ((deltaX * deltaX) + (deltaZ * deltaZ) > teleportThreshold * teleportThreshold) {
            this.resetTo(player);
            this.cooldownTicks = 2;
            return;
        }

        if (this.cooldownTicks > 0) {
            this.cooldownTicks--;
            return;
        }

        double alpha = Config.SMOOTHING_FACTOR.get();
        this.emaX = alpha * deltaX + (1.0D - alpha) * this.emaX;
        this.emaZ = alpha * deltaZ + (1.0D - alpha) * this.emaZ;
    }

    void resetTo(ServerPlayer player) {
        this.initialized = true;
        this.previousX = player.getX();
        this.previousZ = player.getZ();
        this.emaX = 0.0D;
        this.emaZ = 0.0D;
    }

    void clear() {
        this.initialized = false;
        this.previousX = 0.0D;
        this.previousZ = 0.0D;
        this.emaX = 0.0D;
        this.emaZ = 0.0D;
        this.cooldownTicks = 0;
    }

    boolean isReady() {
        return this.initialized && this.cooldownTicks == 0;
    }

    double emaX() {
        return this.emaX;
    }

    double emaZ() {
        return this.emaZ;
    }
}