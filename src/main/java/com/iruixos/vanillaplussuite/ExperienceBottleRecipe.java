package com.iruixos.vanillaplussuite;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.lang.ref.WeakReference;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRecipeDiscoverEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.persistence.PersistentDataType;

final class ExperienceBottleRecipe implements Listener {
    // These bits live in player data. Each ingredient only needs to be seen once.
    private static final int SCULK = 1, GLOWSTONE = 2, BOTTLE = 4, LEARNED = 8;
    private static final int ALL = SCULK | GLOWSTONE | BOTTLE;
    private final VanillaPlusSuite plugin;
    private final NamespacedKey recipeKey;
    private final NamespacedKey ingredientsKey;
    private boolean registered;
    private boolean cacheWarning;

    ExperienceBottleRecipe(VanillaPlusSuite plugin) {
        this.plugin = plugin;
        recipeKey = new NamespacedKey(plugin, "experience_bottle");
        ingredientsKey = new NamespacedKey(plugin, "experience_bottle_ingredients");
    }

    void refresh() {
        if (!plugin.getConfig().getBoolean("experience-bottle-recipe.enabled", true)) {
            stop();
            return;
        }
        var server = plugin.getServer();
        boolean adding = !server.hasRecipe(recipeKey);
        if (adding) {
            var recipe = new ShapedRecipe(recipeKey, ItemStack.of(Material.EXPERIENCE_BOTTLE, 6))
                    .shape("SGS", "GBG", "SGS")
                    .setIngredient('S', Material.SCULK)
                    .setIngredient('G', Material.GLOWSTONE)
                    .setIngredient('B', Material.GLASS_BOTTLE);
            registered = server.addRecipe(recipe);
        }
        if (!registered) {
            plugin.getLogger().warning("Could not register " + recipeKey + ". Check for a conflicting recipe.");
            return;
        }
        if (adding) invalidateCrafterCache();
        for (Player player : server.getOnlinePlayers()) {
            sync(player);
            if (adding && player.getOpenInventory().getTopInventory() instanceof CraftingInventory grid
                    && grid.getType() == InventoryType.WORKBENCH
                    && ours(server.getCraftingRecipe(grid.getMatrix(), player.getWorld()))) {
                // Ask Paper to recalculate an already filled table, including other plugins' checks.
                grid.setItem(1, grid.getItem(1));
            }
        }
    }

    void stop() {
        if (!registered) return;
        registered = false;
        var server = plugin.getServer();
        for (Player player : server.getOnlinePlayers()) {
            if (player.hasDiscoveredRecipe(recipeKey)) player.undiscoverRecipe(recipeKey);
            if (player.getOpenInventory().getTopInventory() instanceof CraftingInventory grid && ours(grid.getRecipe())) {
                grid.setResult(null);
                player.updateInventory();
            }
        }
        if (server.removeRecipe(recipeKey)) invalidateCrafterCache();
    }

    // Paper 26.4.1 caches both successful and failed Crafter matches across add/removeRecipe.
    // Forget only the cache's weak reference so vanilla refreshes it on the next lookup.
    private void invalidateCrafterCache() {
        if (cacheWarning) return;
        try {
            var field = Class.forName("net.minecraft.world.level.block.CrafterBlock").getDeclaredField("RECIPE_CACHE");
            field.setAccessible(true);
            Object cache = field.get(null);
            var manager = cache.getClass().getDeclaredField("cachedRecipeManager");
            manager.setAccessible(true);
            ((WeakReference<?>) manager.get(cache)).clear();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            cacheWarning = true;
            plugin.getLogger().warning("Could not refresh the Crafter recipe cache (" + e.getClass().getSimpleName()
                    + "). Restart Paper if a Crafter still rejects the recipe after enabling it.");
        }
    }

    private boolean ours(Recipe recipe) {
        return recipe instanceof Keyed keyed && recipeKey.equals(keyed.getKey());
    }

    // Paper can keep a matching result in an open table or in the Crafter's cache after removal.
    private boolean stale(Recipe recipe) {
        return !registered && ours(recipe) && !plugin.getServer().hasRecipe(recipeKey);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (stale(event.getRecipe())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (stale(event.getRecipe())) event.setCancelled(true);
    }

    @EventHandler
    public void onResourcesReloaded(ServerResourcesReloadedEvent event) {
        // A data pack reload replaces the registry. A pack may now own the key.
        registered = false;
        refresh();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!registered) return;
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (registered && player.isOnline()) sync(player);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        // Keep the unlock in player data. Saving a runtime recipe in the vanilla book causes
        // an unknown-recipe error on next login if the server disabled it while the player was away.
        Player player = event.getPlayer();
        if (registered && player.hasDiscoveredRecipe(recipeKey)) player.undiscoverRecipe(recipeKey);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSlotChanged(PlayerInventorySlotChangeEvent event) {
        if (!registered) return;
        int found = ingredient(event.getNewItemStack());
        if (found != 0) record(event.getPlayer(), found);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDiscover(PlayerRecipeDiscoverEvent event) {
        // Other plugins can also request discovery through Paper.
        if (!registered || !recipeKey.equals(event.getRecipe())) return;
        int saved = progress(event.getPlayer());
        if ((saved & ALL) != ALL) event.setCancelled(true);
        else if ((saved & LEARNED) != 0) event.shouldShowNotification(false);
    }

    private static int ingredient(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        return switch (stack.getType()) {
            case SCULK -> SCULK;
            case GLOWSTONE -> GLOWSTONE;
            case GLASS_BOTTLE -> BOTTLE;
            default -> 0;
        };
    }

    private void sync(Player player) {
        int found = 0;
        for (ItemStack item : player.getInventory().getContents()) found |= ingredient(item);
        record(player, found);
    }

    private int progress(Player player) {
        return player.getPersistentDataContainer().getOrDefault(ingredientsKey, PersistentDataType.BYTE, (byte) 0);
    }

    private void record(Player player, int found) {
        int previous = progress(player);
        int collected = previous | found;
        if (collected != previous)
            player.getPersistentDataContainer().set(ingredientsKey, PersistentDataType.BYTE, (byte) collected);
        if ((collected & ALL) != ALL || player.hasDiscoveredRecipe(recipeKey)) return;
        if (player.discoverRecipe(recipeKey) && (collected & LEARNED) == 0)
            player.getPersistentDataContainer().set(ingredientsKey, PersistentDataType.BYTE, (byte) (collected | LEARNED));
    }
}
