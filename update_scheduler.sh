#!/bin/bash
# Script to help update scheduler calls to use the scheduler adapter

# List of files with scheduler usage (from grep search results)
files=(
  "src/main/com/emporium/survival/mathematics/MathematicsQuestions.java"
  "src/main/com/emporium/survival/mathematics/MathematicsAdminCommand.java"
  "src/main/com/emporium/survival/manager/RedstoneManager.java"
  "src/main/com/emporium/survival/manager/AuctionManager.java"
  "src/main/com/emporium/survival/listener/SeedAntiCracker.java"
  "src/main/com/emporium/survival/events/Amethyst Item.java"
  "src/main/com/emporium/survival/commands/DuelCommand.java"
  "src/main/com/emporium/survival/commands/survival/economy/ShopCommand.java"
  "src/main/com/emporium/survival/commands/survival/economy/admin/economyCommand.java"
  "src/main/com/emporium/survival/commands/survival/economy/admin/ShardsCommand.java"
  "src/main/com/emporium/survival/commands/settings/SettingsCommand.java"
  "src/main/com/emporium/survival/commands/auction/AuctionCommand.java"
  "src/main/com/emporium/survival/commands/admin/player/MuteCommand.java"
  "src/main/com/antixray/PaperOptimizer.java"
)

echo "Files to update for Folia scheduler adapter:"
for file in "${files[@]}"; do
  echo "  - $file"
done
