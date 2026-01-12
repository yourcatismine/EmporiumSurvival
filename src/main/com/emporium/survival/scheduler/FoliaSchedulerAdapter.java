package com.emporium.survival.scheduler;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.TimeUnit;

/**
 * Scheduler adapter for Folia servers using the region-based scheduler API
 */
public class FoliaSchedulerAdapter implements SchedulerAdapter {

    private final Plugin plugin;

    public FoliaSchedulerAdapter(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public BukkitTask runTask(Runnable task) {
        // On Folia, use the global region scheduler for global tasks
        Bukkit.getGlobalRegionScheduler().run(plugin, scheduledTask -> task.run());
        return new FoliaBukkitTaskWrapper(); // Return a dummy wrapper for compatibility
    }

    @Override
    public BukkitTask runTaskLater(Runnable task, long delay) {
        Bukkit.getGlobalRegionScheduler().runDelayed(plugin, scheduledTask -> task.run(), delay);
        return new FoliaBukkitTaskWrapper();
    }

    @Override
    public BukkitTask runTaskTimer(Runnable task, long delay, long period) {
        Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, scheduledTask -> task.run(), delay, period);
        return new FoliaBukkitTaskWrapper();
    }

    @Override
    public BukkitTask runTaskAsynchronously(Runnable task) {
        Bukkit.getAsyncScheduler().runNow(plugin, scheduledTask -> task.run());
        return new FoliaBukkitTaskWrapper();
    }

    @Override
    public BukkitTask runTaskTimerAsynchronously(Runnable task, long delay, long period) {
        // Folia async scheduler uses time units, convert ticks to milliseconds (1 tick
        // = 50ms)
        long delayMs = delay * 50;
        long periodMs = period * 50;
        Bukkit.getAsyncScheduler().runAtFixedRate(plugin, scheduledTask -> task.run(),
                delayMs, periodMs, TimeUnit.MILLISECONDS);
        return new FoliaBukkitTaskWrapper();
    }

    @Override
    public void cancelTask(int taskId) {
        // Folia tasks are managed differently, this is mostly for compatibility
        // Individual ScheduledTask objects need to be cancelled, not by ID
        // This method is kept for interface compatibility but may not work as expected
        // on Folia
    }

    @Override
    public void runEntityTask(Entity entity, Runnable task) {
        // On Folia, run the task on the entity's scheduler
        entity.getScheduler().run(plugin, scheduledTask -> task.run(), null);
    }

    @Override
    public void runLocationTask(Location location, Runnable task) {
        // On Folia, run the task on the region scheduler for this location
        Bukkit.getRegionScheduler().run(plugin, location, scheduledTask -> task.run());
    }

    @Override
    public void runEntityTaskLater(Entity entity, Runnable task, long delay) {
        // On Folia, run a delayed task on the entity's scheduler
        entity.getScheduler().runDelayed(plugin, scheduledTask -> task.run(), null, delay);
    }

    @Override
    public void runLocationTaskLater(Location location, Runnable task, long delay) {
        // On Folia, run a delayed task on the region scheduler for this location
        Bukkit.getRegionScheduler().runDelayed(plugin, location, scheduledTask -> task.run(), delay);
    }

    /**
     * Wrapper class to provide BukkitTask compatibility for Folia's ScheduledTask
     * This is a minimal implementation for basic compatibility
     */
    private static class FoliaBukkitTaskWrapper implements BukkitTask {

        @Override
        public int getTaskId() {
            return -1; // Folia doesn't use task IDs
        }

        @Override
        public Plugin getOwner() {
            return null;
        }

        @Override
        public boolean isSync() {
            return true;
        }

        @Override
        public boolean isCancelled() {
            return false;
        }

        @Override
        public void cancel() {
            // No-op, Folia tasks need to be cancelled via their ScheduledTask reference
        }
    }
}
