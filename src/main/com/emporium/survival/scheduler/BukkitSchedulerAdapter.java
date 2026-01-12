package com.emporium.survival.scheduler;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Scheduler adapter for Paper/Spigot servers using the standard Bukkit
 * scheduler API
 */
public class BukkitSchedulerAdapter implements SchedulerAdapter {

    private final Plugin plugin;

    public BukkitSchedulerAdapter(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public BukkitTask runTask(Runnable task) {
        return Bukkit.getScheduler().runTask(plugin, task);
    }

    @Override
    public BukkitTask runTaskLater(Runnable task, long delay) {
        return Bukkit.getScheduler().runTaskLater(plugin, task, delay);
    }

    @Override
    public BukkitTask runTaskTimer(Runnable task, long delay, long period) {
        return Bukkit.getScheduler().runTaskTimer(plugin, task, delay, period);
    }

    @Override
    public BukkitTask runTaskAsynchronously(Runnable task) {
        return Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
    }

    @Override
    public BukkitTask runTaskTimerAsynchronously(Runnable task, long delay, long period) {
        return Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delay, period);
    }

    @Override
    public void cancelTask(int taskId) {
        Bukkit.getScheduler().cancelTask(taskId);
    }

    @Override
    public void runEntityTask(Entity entity, Runnable task) {
        // On Bukkit/Paper, just run it as a normal sync task
        runTask(task);
    }

    @Override
    public void runLocationTask(Location location, Runnable task) {
        // On Bukkit/Paper, just run it as a normal sync task
        runTask(task);
    }

    @Override
    public void runEntityTaskLater(Entity entity, Runnable task, long delay) {
        // On Bukkit/Paper, just run it as a normal delayed sync task
        runTaskLater(task, delay);
    }

    @Override
    public void runLocationTaskLater(Location location, Runnable task, long delay) {
        // On Bukkit/Paper, just run it as a normal delayed sync task
        runTaskLater(task, delay);
    }
}
