package com.emporium.survival.scheduler;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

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
        ScheduledTask st = Bukkit.getGlobalRegionScheduler().run(plugin, scheduledTask -> task.run());
        return new FoliaBukkitTaskWrapper(st);
    }

    @Override
    public BukkitTask runTaskLater(Runnable task, long delay) {
        long d = Math.max(1L, delay);
        ScheduledTask st = Bukkit.getGlobalRegionScheduler().runDelayed(plugin, scheduledTask -> task.run(), d);
        return new FoliaBukkitTaskWrapper(st);
    }

    @Override
    public BukkitTask runTaskTimer(Runnable task, long delay, long period) {
        long d = Math.max(1L, delay);
        long p = Math.max(1L, period);
        ScheduledTask st = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, scheduledTask -> task.run(), d, p);
        return new FoliaBukkitTaskWrapper(st);
    }

    @Override
    public BukkitTask runTaskAsynchronously(Runnable task) {
        ScheduledTask st = Bukkit.getAsyncScheduler().runNow(plugin, scheduledTask -> task.run());
        return new FoliaBukkitTaskWrapper(st);
    }

    @Override
    public BukkitTask runTaskTimerAsynchronously(Runnable task, long delay, long period) {
        // Folia async scheduler uses time units, convert ticks to milliseconds (1 tick
        // = 50ms)
        long delayMs = Math.max(1, delay) * 50;
        long periodMs = Math.max(1, period) * 50;
        ScheduledTask st = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, scheduledTask -> task.run(),
                delayMs, periodMs, TimeUnit.MILLISECONDS);
        return new FoliaBukkitTaskWrapper(st);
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
        long d = Math.max(1L, delay);
        entity.getScheduler().runDelayed(plugin, scheduledTask -> task.run(), null, d);
    }

    @Override
    public void runLocationTaskLater(Location location, Runnable task, long delay) {
        // On Folia, run a delayed task on the region scheduler for this location
        long d = Math.max(1L, delay);
        Bukkit.getRegionScheduler().runDelayed(plugin, location, scheduledTask -> task.run(), d);
    }

    /**
     * Wrapper class to provide BukkitTask compatibility for Folia's ScheduledTask
     * This is a minimal implementation for basic compatibility
     */
    private class FoliaBukkitTaskWrapper implements BukkitTask {
        private final ScheduledTask task;

        public FoliaBukkitTaskWrapper(ScheduledTask task) {
            this.task = task;
        }

        @Override
        public int getTaskId() {
            return -1; // Folia doesn't use task IDs
        }

        @Override
        public Plugin getOwner() {
            return plugin;
        }

        @Override
        public boolean isSync() {
            return true; // Approximation
        }

        @Override
        public boolean isCancelled() {
            return task.isCancelled(); // ScheduledTask has isCancelled()
        }

        @Override
        public void cancel() {
            task.cancel();
        }
    }
}
