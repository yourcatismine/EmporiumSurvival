@echo off
REM Batch script to replace Bukkit.getScheduler() calls with plugin.getSchedulerAdapter() calls
REM This script uses PowerShell for complex string replacement

setlocal enabledelayedexpansion

echo Starting Folia scheduler adapter migration...
echo.

REM Files to process (based on grep search results)
set "FILES_TO_PROCESS=src\main\com\emporium\survival\mathematics\MathematicsQuestions.java src\main\com\emporium\survival\mathematics\MathematicsAdminCommand.java src\main\com\emporium\survival\manager\RedstoneManager.java src\main\com\emporium\survival\listener\SeedAntiCracker.java src\main\com\emporium\survival\events\AmethystItem.java src\main\com\emporium\survival\commands\DuelCommand.java src\main\com\emporium\survival\commands\survival\economy\ShopCommand.java src\main\com\emporium\survival\commands\survival\economy\admin\economyCommand.java src\main\com\emporium\survival\commands\survival\economy\admin\ShardsCommand.java src\main\com\emporium\survival\commands\settings\SettingsCommand.java src\main\com\emporium\survival\commands\auction\AuctionCommand.java src\main\com\emporium\survival\commands\admin\player\MuteCommand.java src\main\com\antixray\PaperOptimizer.java"

set COUNT=0

for %%F in (%FILES_TO_PROCESS%) do (
    if exist "%%F" (
        echo Processing: %%F
        
        REM Use PowerShell for replacement
        powershell -Command "(Get-Content '%%F') -replace 'Bukkit\.getScheduler\(\)\.runTask\(plugin,', 'plugin.getSchedulerAdapter().runTask(' | Set-Content '%%F'"
        powershell -Command "(Get-Content '%%F') -replace 'Bukkit\.getScheduler\(\)\.runTaskLater\(plugin,', 'plugin.getSchedulerAdapter().runTaskLater(' | Set-Content '%%F'"
        powershell -Command "(Get-Content '%%F') -replace 'Bukkit\.getScheduler\(\)\.runTaskTimer\(plugin,', 'plugin.getSchedulerAdapter().runTaskTimer(' | Set-Content '%%F'"
        powershell -Command "(Get-Content '%%F') -replace 'Bukkit\.getScheduler\(\)\.runTaskAsynchronously\(plugin,', 'plugin.getSchedulerAdapter().runTaskAsynchronously(' | Set-Content '%%F'"
        powershell -Command "(Get-Content '%%F') -replace 'Bukkit\.getScheduler\(\)\.cancelTask\(', 'plugin.getSchedulerAdapter().cancelTask(' | Set-Content '%%F'"
        powershell -Command "(Get-Content '%%F') -replace 'Bukkit\.getScheduler\(\)', 'plugin.getSchedulerAdapter()' | Set-Content '%%F'"
        
        set /a COUNT+=1
    ) else (
        echo WARNING: File not found: %%F
    )
)

echo.
echo Processed !COUNT! files.
echo Migration complete!
pause
