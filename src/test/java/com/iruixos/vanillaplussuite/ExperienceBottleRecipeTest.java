package com.iruixos.vanillaplussuite;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRecipeDiscoverEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import static org.bukkit.Material.*;
import static org.bukkit.persistence.PersistentDataType.BYTE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExperienceBottleRecipeTest {
    private static final NamespacedKey KEY = NamespacedKey.fromString("vanillaplussuite:experience_bottle");
    private static final NamespacedKey PROGRESS = NamespacedKey.fromString("vanillaplussuite:experience_bottle_ingredients");
    private final VanillaPlusSuite plugin = mock(VanillaPlusSuite.class);
    private final Server server = mock(Server.class);
    private final YamlConfiguration config = new YamlConfiguration();
    private ExperienceBottleRecipe listener;
    private boolean present;

    @BeforeEach void setup() {
        when(plugin.namespace()).thenReturn("vanillaplussuite");
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(mock(Logger.class));
        when(server.hasRecipe(KEY)).thenAnswer(call -> present);
        when(server.addRecipe(any(ShapedRecipe.class))).thenAnswer(call -> present = true);
        when(server.removeRecipe(KEY)).thenAnswer(call -> { present = false; return true; });
        listener = new ExperienceBottleRecipe(plugin);
    }

    // Paper needs a running item registry to construct real stacks and material choices.
    private ShapedRecipe register() {
        var result = item(EXPERIENCE_BOTTLE);
        try (var stacks = mockStatic(ItemStack.class);
             var recipes = mockConstruction(ShapedRecipe.class, withSettings().defaultAnswer(RETURNS_SELF),
                     (recipe, context) -> assertEquals(List.of(KEY, result), context.arguments()))) {
            stacks.when(() -> ItemStack.of(EXPERIENCE_BOTTLE, 6)).thenReturn(result);
            listener.refresh();
            stacks.verify(() -> ItemStack.of(EXPERIENCE_BOTTLE, 6));
            return recipes.constructed().getFirst();
        }
    }

    private static ItemStack item(Material material) {
        var item = mock(ItemStack.class);
        when(item.getType()).thenReturn(material);
        return item;
    }

    private static Player player(ItemStack... inventory) {
        var player = mock(Player.class);
        var items = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(items);
        when(items.getContents()).thenReturn(inventory);
        when(player.getOpenInventory()).thenReturn(mock(InventoryView.class));
        var data = mock(PersistentDataContainer.class);
        when(player.getPersistentDataContainer()).thenReturn(data);
        byte[] stored = {0};
        when(data.getOrDefault(PROGRESS, BYTE, (byte) 0)).thenAnswer(call -> stored[0]);
        doAnswer(call -> stored[0] = call.getArgument(2)).when(data).set(eq(PROGRESS), eq(BYTE), anyByte());
        return player;
    }

    private void acquire(Player player, Material material) {
        listener.onSlotChanged(new PlayerInventorySlotChangeEvent(player, 9, item(AIR), item(material)));
    }

    @Test void registersTheExactShapedRecipeOnlyOnce() {
        var recipe = register();
        listener.refresh();
        verify(server).addRecipe(recipe);
        verify(recipe).shape("SGS", "GBG", "SGS");
        verify(recipe).setIngredient('S', SCULK);
        verify(recipe).setIngredient('G', GLOWSTONE);
        verify(recipe).setIngredient('B', GLASS_BOTTLE);
    }

    @ParameterizedTest @CsvSource({
            "SCULK,GLOWSTONE,GLASS_BOTTLE", "SCULK,GLASS_BOTTLE,GLOWSTONE",
            "GLOWSTONE,SCULK,GLASS_BOTTLE", "GLOWSTONE,GLASS_BOTTLE,SCULK",
            "GLASS_BOTTLE,SCULK,GLOWSTONE", "GLASS_BOTTLE,GLOWSTONE,SCULK"
    })
    void learnsOnlyAfterAllThreeInAnyOrder(Material first, Material second, Material third) {
        register();
        var player = player();
        acquire(player, first);
        acquire(player, AIR);
        acquire(player, second);
        acquire(player, first);
        acquire(player, GLOWSTONE_DUST);
        acquire(player, SCULK_VEIN);
        acquire(player, POTION);
        acquire(player, EXPERIENCE_BOTTLE);
        verify(player, never()).discoverRecipe(KEY);
        var early = new PlayerRecipeDiscoverEvent(player, KEY, true);
        listener.onDiscover(early);
        assertTrue(early.isCancelled());
        acquire(player, third);
        var eligible = new PlayerRecipeDiscoverEvent(player, KEY, true);
        listener.onDiscover(eligible);
        assertFalse(eligible.isCancelled());
        when(player.hasDiscoveredRecipe(KEY)).thenReturn(true);
        acquire(player, third);
        verify(player).discoverRecipe(KEY);
        verify(player.getPersistentDataContainer(), times(3)).set(eq(PROGRESS), eq(BYTE), anyByte());
    }

    @Test void reconnectUsesSavedProgressAndCurrentInventoryForThatPlayerOnly() {
        register();
        var first = player();
        acquire(first, GLOWSTONE);
        acquire(first, SCULK);
        var other = player();
        acquire(other, GLASS_BOTTLE);
        verify(other, never()).discoverRecipe(KEY);
        var unrelated = new PlayerRecipeDiscoverEvent(other, NamespacedKey.minecraft("bread"), true);
        listener.onDiscover(unrelated);
        assertFalse(unrelated.isCancelled());

        var returning = player(null, item(GLASS_BOTTLE));
        var saved = first.getPersistentDataContainer();
        when(returning.getPersistentDataContainer()).thenReturn(saved);
        when(returning.isOnline()).thenReturn(true);
        var scheduler = mock(BukkitScheduler.class);
        when(server.getScheduler()).thenReturn(scheduler);
        var join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(returning);
        listener.onJoin(join);
        var task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTask(eq(plugin), task.capture());
        task.getValue().run();
        verify(returning).discoverRecipe(KEY);
    }

    @Test void disableRemovesRecipeAndPausesTrackingButKeepsEarnedProgress() {
        var player = player(item(SCULK), item(GLOWSTONE), item(GLASS_BOTTLE));
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        config.set("experience-bottle-recipe.enabled", false);
        listener.refresh();
        acquire(player, SCULK);
        verify(player, never()).getPersistentDataContainer();
        verify(server, never()).addRecipe(any());
        config.set("experience-bottle-recipe.enabled", true);
        register();
        verify(player).discoverRecipe(KEY);
        when(player.hasDiscoveredRecipe(KEY)).thenReturn(true);
        config.set("experience-bottle-recipe.enabled", false);
        listener.refresh();
        listener.stop();
        verify(player).undiscoverRecipe(KEY);
        verify(server).removeRecipe(KEY);
        when(player.getInventory().getContents()).thenReturn(new ItemStack[0]);
        when(player.hasDiscoveredRecipe(KEY)).thenReturn(false);
        config.set("experience-bottle-recipe.enabled", true);
        register();
        verify(player, times(2)).discoverRecipe(KEY);
    }

    @Test void leavesAConflictingDataPackRecipeAlone() {
        register();
        listener.onResourcesReloaded(mock(ServerResourcesReloadedEvent.class));
        listener.stop();
        verify(server, times(1)).addRecipe(any());
        verify(server, never()).removeRecipe(KEY);
    }

    @Test void restoresALearnedRecipeSilentlyWhenThePlayerComesBack() {
        var player = player(item(GLASS_BOTTLE), item(SCULK), item(GLOWSTONE));
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        var notifications = new java.util.ArrayList<Boolean>();
        when(player.discoverRecipe(KEY)).thenAnswer(call -> {
            var event = new PlayerRecipeDiscoverEvent(player, KEY, true);
            listener.onDiscover(event);
            assertFalse(event.isCancelled());
            notifications.add(event.shouldShowNotification());
            return true;
        });
        register();
        when(player.hasDiscoveredRecipe(KEY)).thenReturn(true);
        var quit = mock(PlayerQuitEvent.class);
        when(quit.getPlayer()).thenReturn(player);
        listener.onQuit(quit);
        verify(player).undiscoverRecipe(KEY);
        when(player.getInventory().getContents()).thenReturn(new ItemStack[0]);
        when(player.hasDiscoveredRecipe(KEY)).thenReturn(false);
        listener.refresh();
        assertEquals(List.of(true, false), notifications);
    }

    @Test void crafterAndTableRespectTheToggleEvenWhenPaperCachesTheRecipe() {
        var recipe = register();
        when(recipe.getKey()).thenReturn(KEY);
        var auto = mock(CrafterCraftEvent.class);
        var manual = mock(CraftItemEvent.class);
        when(auto.getRecipe()).thenReturn(recipe);
        when(manual.getRecipe()).thenReturn(recipe);
        listener.onCrafter(auto);
        listener.onCraft(manual);
        verify(auto, never()).setCancelled(anyBoolean());
        verify(manual, never()).setCancelled(anyBoolean());

        var player = player();
        var table = mock(CraftingInventory.class);
        when(player.getOpenInventory().getTopInventory()).thenReturn(table);
        when(table.getRecipe()).thenReturn(recipe);
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        config.set("experience-bottle-recipe.enabled", false);
        listener.refresh();
        verify(table).setResult(null);
        verify(table, never()).setMatrix(any());
        listener.onCrafter(auto);
        listener.onCraft(manual);
        verify(auto).setCancelled(true);
        verify(manual).setCancelled(true);

        var other = mock(ShapedRecipe.class);
        when(other.getKey()).thenReturn(NamespacedKey.minecraft("bread"));
        when(auto.getRecipe()).thenReturn(other);
        listener.onCrafter(auto);
        verify(auto, times(1)).setCancelled(true);
    }
}
