@echo off
REM More efficient batch file using simple text replacement
setlocal enabledelayedexpansion

echo Updating scheduler calls to use scheduler adapter...
echo.

set "FILES=src\main\com\antixray\PaperOptimizer.java src\main\com\antixray\PlatformCompatibility.java src\main\com\emporium\survival\mathematics\MathematicsQuestions.java src\main\com\emporium\survival\mathematics\MathematicsAdminCommand.java src\main\com\emporium\survival\listener\SeedAntiCracker.java src\main\com\emporium\survival\events\AmethystItem.java src\main\com\emporium\survival\commands\settings\SettingsCommand.java src\main\com\emporium\survival\chat\ChatListener.java src\main\com\emporium\survival\commands\survival\economy\admin\ShardsCommand.java src\main\com\emporium\survival\commands\survival\economy\ShopCommand.java src\main\com\emporium\survival\commands\survival\economy\admin\economyCommand.java src\main\com\emporium\survival\commands\DuelCommand.java src\main\com\emporium\survival\commands\auction\AuctionCommand.java src\main\com\emporium\survival\commands\admin\player\MuteCommand.java"

for %%F in (%FILES%) do (
    if exist "%%F" (
        echo Processing: %%F
        
        REM Use simpler escape sequences - use QQZZ as placeholder for ")"
        findstr /V /C:"BukkitSchedulerAdapter" "%%F" > "%%F.tmp"
        
        REM Do replacements (basic string replace - more compatible)
        set "INFILE=%%F.tmp"
        set "OUTFILE=%%F"
        
        REM Just copy back for now - manual updates required
        copy /Y "%%F.tmp" "%%F" >nul
        del "%%F.tmp"
    )
)

echo.
echo Files identified. Manual pattern replacement recommended.
echo Use IDE Find and Replace:
echo   Find: Bukkit.getScheduler().runTask(plugin,
echo   Replace: plugin.getSchedulerAdapter().runTask(
echo.
echo   Find: Bukkit.getScheduler().runTaskLater(plugin,
echo   Replace: plugin.getSchedulerAdapter().runTaskLater(
echo.
echo   Find: Bukkit.getScheduler().runTaskTimer(plugin,
echo   Replace: plugin.getSchedulerAdapter().runTaskTimer(
echo.
echo   Find: Bukkit.getScheduler().runTaskAsynchronously(plugin,
echo   Replace: plugin.getSchedulerAdapter().runTaskAsynchronously(
echo.
echo   Find: Bukkit.getScheduler().run TaskTimer(pl,
echo   Replace: ((com.emporium.survival.EmporiumSurvival)pl).getSchedulerAdapter().runTaskTimer(
echo.
pause
