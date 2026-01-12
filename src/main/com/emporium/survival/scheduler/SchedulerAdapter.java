package com.emporium.survival.scheduler;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.scheduler.BukkitTask;

/**
 * Abstraction layer for scheduler operations that works on both Paper/Spigot
 * and Folia.
 * Implementations handle the platform-specific scheduler APIs.
 */
public interface SchedulerAdapter {

    /**
     * Run a task on the main thread
     * 
     * @param task the task to run
     * @return the scheduled task
     */
    BukkitTask runTask(Runnable task);

    /**
     * Run a delayed task on the main thread
     * 
     * @param task  the task to run
     * @param delay the delay in ticks
     * @return the scheduled task
     */
    BukkitTask runTaskLater(Runnable task, long delay);

    /**
     * Run a repeating task on the main thread
     * 
     * @param task   the task to run
     * @param delay  the initial delay in ticks
     * @param period the period between runs in ticks
     * @return the scheduled task
     */
    BukkitTask runTaskTimer(Runnable task, long delay, long period);

    /**
     * Run a task asynchronously
     * 
     * @param task the task to run
     * @return the scheduled task
     */
    BukkitTask runTaskAsynchronously(Runnable task);

    /**
     * Run a repeating task asynchronously
     * 
     * @param task   the task to run
     * @param delay  the initial delay in ticks
     * @param period the period between runs in ticks
     * @return the scheduled task
     */
    BukkitTask runTaskTimerAsynchronously(Runnable task, long delay, long period);

    /**
     * Cancel a task by ID
     * 
     * @param taskId the task ID to cancel
     */
    void cancelTask(int taskId);

    /**
     * Run a task on the entity's region (Folia) or globally (Bukkit)
     * 
     * @param entity the entity whose region should execute the task
     * @param task   the task to run
     */
    void runEntityTask(Entity entity, Runnable task);

    /**
     * Run a task on the location's region (Folia) or globally (Bukkit)
     * 
     * @param location the location whose region should execute the task
     * @param task     the task to run
     */
    void runLocationTask(Location location, Runnable task);

    /**
     * Run a delayed task on the entity's region (Folia) or globally (Bukkit)
     * 
     * @param entity the entity whose region should execute the task
     * @param task   the task to run
     * @param delay  the delay in ticks
     */
    void runEntityTaskLater(Entity entity, Runnable task, long delay);

    /**
     * Run a delayed task on the location's region (Folia) or globally (Bukkit)
     * 
     * @param location the location whose region should execute the task
     * @param task     the task to run
     * @param delay    the delay in ticks
     */
    void runLocationTaskLater(Location location, Runnable task, long delay);
}
