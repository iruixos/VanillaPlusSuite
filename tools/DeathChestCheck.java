package com.iruixos.vanillaplussuite;

import static org.mockito.Mockito.*;

import com.mojang.serialization.Lifecycle;
import io.papermc.paper.event.entity.ItemTransportingEntitySortEvent;
import io.papermc.paper.event.entity.ItemTransportingEntityValidateTargetEvent;
import io.papermc.paper.plugin.entrypoint.LaunchEntryPointHandler;
import io.papermc.paper.registry.PaperRegistryAccess;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityEquipment;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.SignSide;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftRegistry;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.inventory.*;
import org.bukkit.craftbukkit.persistence.*;
import org.bukkit.damage.DamageSource;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.CopperGolem;
import org.bukkit.entity.Player;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.*;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.util.BoundingBox;

/** Run in an empty directory with the patched Paper server, both release jars and Mockito's agent. */
public class DeathChestCheck {
    final UUID worldId = UUID.randomUUID();
    final CraftServer server = mock(CraftServer.class);
    final VanillaPlusSuite plugin = mock(VanillaPlusSuite.class);
    final PluginManager providers = mock(PluginManager.class);
    final org.bukkit.craftbukkit.scheduler.CraftScheduler scheduler =
            mock(org.bukkit.craftbukkit.scheduler.CraftScheduler.class);
    final YamlConfiguration config = new YamlConfiguration();
    final World world = mock(World.class);
    final Chunk chunk = mock(Chunk.class);
    final List<Runnable> nextTick = new ArrayList<>();
    final Map<List<Integer>, Cell> cells = new HashMap<>();
    final Map<UUID, Player> players = new HashMap<>();
    final Path directory = Files.createTempDirectory("vps-grave-test-");
    final Time time = new Time();
    DeathChests graves;
    DeathChestProtection guards;
    boolean loaded = true;
    static final class Time extends Clock {
        Instant instant = Instant.parse("2026-11-29T12:34:56Z");
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(instant, zone);
        }
        public Instant instant() {
            return instant;
        }
    }
    static void require(boolean yes, String why) {
        if (!yes) throw new AssertionError(why);
    }
    static CraftPersistentDataContainer data() {
        return new CraftPersistentDataContainer(new CraftPersistentDataTypeRegistry());
    }
    DeathChestCheck() throws Exception {
        var logger = Logger.getLogger("DeathChestCheck");
        when(server.getLogger()).thenReturn(logger);
        when(server.getItemFactory()).thenReturn(CraftItemFactory.instance());
        when(server.getPluginManager()).thenReturn(providers);
        when(server.getScheduler()).thenReturn(scheduler);
        when(server.createBlockData(any(Material.class))).thenCallRealMethod();
        doCallRealMethod().when(server).createBlockData(any(Material.class), nullable(String.class));
        Bukkit.setServer(server);
        when(plugin.namespace()).thenReturn("vanillaplussuite");
        when(plugin.getLogger()).thenReturn(logger);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.deathEpitaph(any()))
                .thenReturn(new DeathMessages.Epitaph("Explosion", "A very loud practical lesson."));
        when(world.getName()).thenReturn("test");
        when(world.getUID()).thenReturn(worldId);
        when(server.getWorld(worldId)).thenReturn(world);
        when(server.getPlayer(any(UUID.class))).thenAnswer(c -> players.get(c.getArgument(0)));
        when(world.getMinHeight()).thenReturn(-64);
        when(world.getMaxHeight()).thenReturn(320);
        when(world.getEnvironment()).thenReturn(World.Environment.NORMAL);
        when(world.isChunkLoaded(anyInt(), anyInt()))
                .thenAnswer(c -> loaded && (int) c.getArgument(0) == 0 && (int) c.getArgument(1) == 0);
        var border = mock(WorldBorder.class);
        when(border.isInside(any())).thenReturn(true);
        when(world.getWorldBorder()).thenReturn(border);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt()))
                .thenAnswer(c -> cell(c.getArgument(0), c.getArgument(1), c.getArgument(2)).b);
        when(world.getBlockAt(any(Location.class))).thenAnswer(c -> {
            Location l = c.getArgument(0);
            return cell(l.getBlockX(), l.getBlockY(), l.getBlockZ()).b;
        });
        when(world.getHighestBlockYAt(anyInt(), anyInt(), any(HeightMap.class))).thenReturn(63);
        when(chunk.getWorld()).thenReturn(world);
        when(chunk.getPersistentDataContainer()).thenReturn(data());
        doAnswer(c -> {
            nextTick.add(c.getArgument(1));
            return null;
        })
                .when(scheduler)
                .runTask(eq(plugin), any(Runnable.class));
        doAnswer(c -> {
            nextTick.add(c.getArgument(1));
            return null;
        })
                .when(scheduler)
                .runTaskLater(eq(plugin), any(Runnable.class), anyLong());
        boot();
    }
    void boot() {
        if (graves != null) graves.stop();
        graves = new DeathChests(plugin, time);
        guards = new DeathChestProtection(graves);
        graves.start();
    }
    void tick() {
        for (Runnable r : List.copyOf(nextTick)) r.run();
        nextTick.clear();
    }
    Cell cell(int x, int y, int z) {
        return cells.computeIfAbsent(List.of(x, y, z), k -> new Cell(x, y, z));
    }
    class Cell {
        final Block b;
        final int x, y, z;
        Material type;
        BlockState state;
        BlockData blockData;
        Inventory inventory;
        Cell(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
            b = mock(Block.class);
            when(b.getWorld()).thenReturn(world);
            when(b.getChunk()).thenReturn(chunk);
            when(b.getX()).thenReturn(x);
            when(b.getY()).thenReturn(y);
            when(b.getZ()).thenReturn(z);
            when(b.getLocation()).thenAnswer(c -> new Location(world, x, y, z));
            when(b.getRelative(any(BlockFace.class))).thenAnswer(c -> {
                BlockFace f = c.getArgument(0);
                return cell(x + f.getModX(), y + f.getModY(), z + f.getModZ()).b;
            });
            when(b.getRelative(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(c
                            -> cell(x + (int) c.getArgument(0), y + (int) c.getArgument(1), z + (int) c.getArgument(2))
                                    .b);
            when(b.getType()).thenAnswer(c -> type);
            when(b.isEmpty()).thenAnswer(c -> type.isAir());
            when(b.getBlockData()).thenAnswer(c -> blockData.clone());
            when(b.getState()).thenAnswer(c -> state);
            when(b.getState(anyBoolean())).thenAnswer(c -> state);
            doAnswer(c -> {
                set(c.getArgument(0));
                return null;
            })
                    .when(b)
                    .setType(any(Material.class), anyBoolean());
            doAnswer(c -> {
                BlockData d = c.getArgument(0);
                if (DeathSites.copper(type) && DeathSites.copper(d.getMaterial())) {
                    var old = ((org.bukkit.craftbukkit.block.data.CraftBlockData) blockData).getState();
                    var next = ((org.bukkit.craftbukkit.block.data.CraftBlockData) d).getState();
                    require(next.shouldChangedStateKeepBlockEntity(old), "native copper aging retains inventory and marker");
                    type = d.getMaterial();
                } else set(d.getMaterial());
                blockData = d;
                return null;
            })
                    .when(b)
                    .setBlockData(any(BlockData.class), anyBoolean());
            set(y == 63 ? Material.STONE : Material.AIR);
        }
        void set(Material material) {
            type = material;
            blockData = material.createBlockData();
            inventory = null;
            if (DeathSites.copper(material)) {
                Container container = material == Material.BARREL ? mock(Barrel.class) : mock(Chest.class);
                inventory = new CraftInventoryCustom(null, 27, Component.text("Death storage"));
                when(container.getInventory()).thenReturn(inventory);
                if (container instanceof Chest chest) when(chest.getBlockInventory()).thenReturn(inventory);
                state = container;
            } else if (material == Material.OAK_WALL_SIGN) {
                Sign sign = mock(Sign.class);
                when(sign.getSide(any())).thenReturn(mock(SignSide.class));
                state = sign;
            } else
                state = mock(BlockState.class);
            if (state instanceof TileState tile) when(tile.getPersistentDataContainer()).thenReturn(data());
            when(state.getBlock()).thenReturn(b);
            when(state.update(false, false)).thenReturn(true);
            doAnswer(c -> {
                set(material);
                return true;
            })
                    .when(state)
                    .update(true, false);
        }
        void weather(Material next) {
            var newState = mock(BlockState.class);
            when(newState.getType()).thenReturn(next);
            var event = new BlockFormEvent(b, newState);
            guards.form(event);
            require(event.isCancelled(), "random tick cannot change a protected marker to " + next);
        }
    }
    Player player(String name) {
        Player p = mock(Player.class);
        UUID id = UUID.randomUUID();
        when(p.getUniqueId()).thenReturn(id);
        when(p.getName()).thenReturn(name);
        when(p.getWorld()).thenReturn(world);
        when(p.getLocation()).thenReturn(new Location(world, 8, 64, 8));
        when(p.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(p.getPersistentDataContainer()).thenReturn(data());
        when(p.isOnline()).thenReturn(true);
        var inv = new CraftInventoryPlayer(
                new net.minecraft.world.entity.player.Inventory(mock(ServerPlayer.class), new EntityEquipment()));
        when(p.getInventory()).thenReturn(inv);
        players.put(id, p);
        return p;
    }
    PlayerDeathEvent event(Player p, List<ItemStack> items) {
        return new PlayerDeathEvent(
                p, mock(DamageSource.class), new ArrayList<>(items), 17, Component.text("death"), true);
    }
    PlayerDeathEvent die(Player p, List<ItemStack> items) {
        var e = event(p, items);
        graves.death(e);
        graves.finalDeath(e);
        return e;
    }
    void click(Player p, Block b) {
        graves.click(new PlayerInteractEvent(p, Action.RIGHT_CLICK_BLOCK, null, b, BlockFace.UP, EquipmentSlot.HAND));
    }
    ItemStack guildArmor() throws Exception {
        var armor = ItemStack.of(Material.DIAMOND_CHESTPLATE);
        armor.editMeta(m -> {
            m.displayName(Component.text("[Epic] Starforged Cuirass"));
            m.addEnchant(Enchantment.PROTECTION, 4, true);
        });
        var issuer = Class.forName("com.iruixos.markandmantle.RecyclingGear");
        var ctor = issuer.getDeclaredConstructor(Path.class);
        ctor.setAccessible(true);
        Object service = ctor.newInstance(directory.resolve("guild"));
        var tier = Class.forName("com.iruixos.markandmantle.RecyclingGear$Tier");
        var issue = issuer.getDeclaredMethod("issue", ItemStack.class, tier, UUID.class);
        issue.setAccessible(true);
        issue.invoke(service, armor, tier.getEnumConstants()[3], UUID.randomUUID());
        return armor;
    }
    void privateClaim() throws Exception {
        Player p = player("Hunter"), stranger = player("Other");
        var plate = guildArmor();
        var spare = ItemStack.of(Material.IRON_HELMET);
        var wings = ItemStack.of(Material.SHIELD);
        p.getInventory().setChestplate(plate.clone());
        p.getInventory().setItemInOffHand(wings);
        var e = die(p, List.of(spare, plate, wings));
        require(e.getDrops().isEmpty() && e.getDroppedExp() == 17, "only the actual item drops were captured");
        var location = graves.location(e);
        require(location != null, "death chest placed");
        var b = location.getBlock();
        var s = graves.at(b).site();
        require(b.getType() == Material.COPPER_CHEST && b.getRelative(BlockFace.DOWN).getType() == Material.GLOWSTONE,
                "copper chest and glowstone");
        require(b.getRelative(BlockFace.NORTH).getState() instanceof Sign
                        && b.getRelative(BlockFace.WEST).getState() instanceof Sign,
                "two signs");
        require(graves.at(b).date().equals("29/11/26 12:56"), "requested timestamp");
        cell(s.x(), s.y(), s.z()).weather(Material.EXPOSED_COPPER_CHEST);
        require(b.getType() == Material.COPPER_CHEST, "fresh marker ignores random ticks");
        var replacement = mock(BlockState.class);
        when(replacement.getType()).thenReturn(Material.ICE);
        var replacementEvent = new BlockFormEvent(b, replacement);
        guards.form(replacementEvent);
        require(replacementEvent.isCancelled(), "unrelated transformation denied");
        golem(b);
        guildReservation(b);
        p.getInventory().clear();
        when(p.isOnline()).thenReturn(false);
        boot(); // owner left at the death screen and the plugin restarted
        require(graves.intersects(world, s.bounds()), "companion reverse reservation after restart");
        click(stranger, b);
        require(stranger.getInventory().isEmpty(), "foreign claim");
        verify(stranger, never())
                .playSound(any(Location.class), eq(Sound.BLOCK_NOTE_BLOCK_CHIME), any(SoundCategory.class), anyFloat(),
                        anyFloat());
        var explosion = mock(org.bukkit.event.entity.EntityExplodeEvent.class);
        var exploded = new ArrayList<>(
                List.of(b, b.getRelative(BlockFace.DOWN), b.getRelative(BlockFace.WEST), cell(9, 63, 8).b));
        when(explosion.blockList()).thenReturn(exploded);
        guards.blast(explosion);
        require(exploded.size() == 1, "explosion protects only grave");
        var hopper = mock(HopperInventorySearchEvent.class);
        when(hopper.getInventory()).thenReturn(cell(s.x(), s.y(), s.z()).inventory);
        when(hopper.getSearchBlock()).thenReturn(b);
        guards.hopper(hopper);
        verify(hopper).setInventory(null);
        when(p.isOnline()).thenReturn(true);
        click(p, b.getRelative(BlockFace.DOWN));
        tick();
        verify(p, times(3))
                .playSound(any(Location.class), eq(Sound.BLOCK_NOTE_BLOCK_CHIME), eq(SoundCategory.PLAYERS), anyFloat(),
                        anyFloat());
        verify(p).spawnParticle(eq(Particle.HAPPY_VILLAGER), any(Location.class), eq(16), anyDouble(), anyDouble(),
                anyDouble(), eq(0.0));
        var helmet = p.getInventory().getHelmet();
        require(plate.equals(p.getInventory().getChestplate()) && (helmet == null || helmet.isEmpty()),
                "only pre-death armor re-equipped with guild bytes. Chest: " + p.getInventory().getChestplate()
                        + ", helmet: " + helmet + ", remaining: " + graves.at(b)
                        + ", actual inventory: " + Arrays.toString(p.getInventory().getContents()));
        require(p.getInventory().getItemInOffHand().isSimilar(wings) && p.getInventory().contains(Material.IRON_HELMET),
                "offhand and spare");
        require(b.getType().isAir() && !graves.intersects(world, s.bounds()), "claimed grave removed");
        click(p, b);
        boot();
        graves.recover(p, true);
        require(p.getInventory().getChestplate().equals(plate)
                        && p.getInventory().first(Material.DIAMOND_CHESTPLATE) == -1,
                "repeat claim has no extra loot");
    }
    void fallback() throws Exception {
        loaded = false;
        var p = player("Returner");
        var plate = guildArmor();
        p.getInventory().setChestplate(plate.clone());
        var e = die(p, List.of(plate, ItemStack.of(Material.EMERALD, 9)));
        require(e.getDrops().isEmpty() && graves.location(e) == null, "unable to place uses durable return");
        p.getInventory().clear();
        when(p.isOnline()).thenReturn(false);
        var respawn = mock(PlayerRespawnEvent.class);
        when(respawn.getPlayer()).thenReturn(p);
        graves.respawn(respawn);
        tick();
        require(p.getInventory().isEmpty(), "disconnect before scheduled return");
        boot();
        when(p.isOnline()).thenReturn(true);
        when(p.isDead()).thenReturn(true);
        var join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(p);
        graves.join(join);
        tick();
        require(p.getInventory().isEmpty(), "dead reconnect does not receive items prematurely");
        when(p.isDead()).thenReturn(false);
        for (int i = 0; i < 36; i++) p.getInventory().setItem(i, ItemStack.of(Material.STONE, 64));
        p.getInventory().setChestplate(ItemStack.of(Material.IRON_CHESTPLATE));
        graves.respawn(respawn);
        tick();
        require(p.getInventory().getChestplate().getType() == Material.IRON_CHESTPLATE,
                "occupied armor stays equipped");
        p.getInventory().setItem(0, null);
        graves.recover(p, true);
        require(p.getInventory().getItem(0).equals(plate), "occupied armor returned to storage");
        boot();
        p.getInventory().setItem(1, null);
        graves.recover(p, true);
        graves.recover(p, true);
        require(p.getInventory().getItem(1).getAmount() == 9, "partial fallback delivered once across restart");
        var keep = event(p, List.of(plate));
        keep.setKeepInventory(true);
        graves.death(keep);
        require(keep.getDrops().size() == 1, "keepInventory respected");
        var cancel = event(p, List.of(plate));
        graves.death(cancel);
        cancel.setCancelled(true);
        graves.finalDeath(cancel);
        config.set("death-chests.fallback", "vanilla-drops");
        graves.reload();
        require(die(p, List.of(plate)).getDrops().size() == 1, "configured vanilla drops fallback");
        config.set("death-chests.fallback", "inventory");
        loaded = true;
        graves.reload();
    }
    void pair(Block west, Block east, Material grade) {
        var a = (org.bukkit.block.data.type.Chest) west.getBlockData();
        var b = (org.bukkit.block.data.type.Chest) east.getBlockData();
        require(west.getType() == grade && east.getType() == grade && a.getFacing() == BlockFace.SOUTH
                        && b.getFacing() == BlockFace.SOUTH && a.getType() == org.bukkit.block.data.type.Chest.Type.RIGHT
                        && b.getType() == org.bukkit.block.data.type.Chest.Type.LEFT,
                "one double at age " + grade + " got " + a + " " + b);
    }
    void selectedStacks() throws Exception {
        var p = player("Chooser");
        var inv = p.getInventory();
        var rare = guildArmor();
        var drops = List.of(new DeathItems.Drop(ItemStack.of(Material.DIAMOND, 9), 40), new DeathItems.Drop(rare, 38));
        var half = DeathItems.take(inv, drops, 0, true);
        require(half.moved() == 5 && half.contents()[0].getAmount() == 5 && half.remaining().getFirst().slot() == 40
                        && half.remaining().getFirst().item().getAmount() == 4 && half.remaining().get(1).item().equals(rare)
                        && inv.isEmpty() && drops.getFirst().item().getAmount() == 9, "odd split on copies");
        inv.setContents(half.contents());
        var gear = DeathItems.take(inv, half.remaining(), 1, true);
        require(gear.contents()[1].equals(rare) && gear.remaining().size() == 1 && gear.moved() == 1,
                "selected unstackable keeps its exact bytes and goes to storage");
        inv.setContents(gear.contents());
        require(inv.getChestplate() == null || inv.getChestplate().isEmpty(), "manual recovery never equips armor");
        for (int i = 0; i < 36; i++) inv.setItem(i, ItemStack.of(Material.STONE, 64));
        var full = DeathItems.take(inv, drops, 0, false);
        require(full.moved() == 0 && full.remaining().equals(drops), "full inventory leaves selected loot in escrow");
        inv.setItem(22, ItemStack.of(Material.DIAMOND, 62));
        var partial = DeathItems.take(inv, drops, 0, true);
        require(partial.moved() == 2 && partial.contents()[22].getAmount() == 64
                        && partial.remaining().getFirst().item().getAmount() == 7 && partial.remaining().getFirst().slot() == 40,
                "only the amount that fits is removed");
        var rest = DeathItems.plan(inv, partial.remaining(), true);
        require(rest.contents()[40].getAmount() == 7 && rest.contents()[38].equals(rare) && rest.remaining().isEmpty(),
                "quick recovery can still equip unclaimed gear");
    }

    void legacyPairs() throws Exception {
        var p = player("Upgrade");
        var e = die(p, Collections.nCopies(28, ItemStack.of(Material.IRON_INGOT)));
        var west = graves.location(e).getBlock();
        var east = west.getRelative(BlockFace.EAST);
        var side = east.getRelative(BlockFace.EAST);
        var single = org.bukkit.block.data.type.Chest.Type.SINGLE;
        west.setBlockData(Material.WEATHERED_COPPER_CHEST.createBlockData(), false);
        east.setBlockData(Material.EXPOSED_COPPER_CHEST.createBlockData(), false);
        side.setBlockData(Material.COPPER_CHEST.createBlockData(), false);
        var locked = (Chest) east.getState(false);
        when(locked.isLocked()).thenReturn(true);
        graves.reload();
        require(((org.bukkit.block.data.type.Chest) west.getBlockData()).getType() == single,
                "native lock keeps the old halves separate");
        when(locked.isLocked()).thenReturn(false);
        graves.reload();
        pair(west, east, Material.COPPER_CHEST);
        require(((org.bukkit.block.data.type.Chest) side.getBlockData()).getType() == single,
                "ordinary neighbour remains single");
        click(p, west);
        require(p.getInventory().contains(Material.IRON_INGOT, 28) && graves.at(west) == null
                        && side.getType() == Material.COPPER_CHEST, "recover joined grave without touching neighbours");
        side.setType(Material.AIR, false);
    }
    void expiry() throws Exception {
        var p = player("Late");
        var stranger = player("Looter");
        config.set("death-chests.display", "hologram");
        graves.reload();
        List<ItemStack> drops = new ArrayList<>();
        for (int i = 0; i < 33; i++) drops.add(ItemStack.of(Material.ENDER_PEARL, 16));
        var e = die(p, drops);
        var b = graves.location(e).getBlock();
        var s = graves.at(b).site();
        require(b.getType() == Material.COPPER_CHEST && s.boxes() == 2
                        && b.getRelative(BlockFace.EAST).getType() == Material.COPPER_CHEST,
                "copper and overflow");
        require(b.getRelative(BlockFace.WEST).getState() instanceof Sign,
                "missing optional hologram provider falls back to signs");
        var east = b.getRelative(BlockFace.EAST);
        pair(b, east, Material.COPPER_CHEST);
        time.instant = time.instant.plus(Duration.ofHours(24));
        graves.reload();
        pair(b, east, Material.EXPOSED_COPPER_CHEST);
        cell(s.x(), s.y(), s.z()).weather(Material.WEATHERED_COPPER_CHEST);
        loaded = false;
        time.instant = time.instant.plus(Duration.ofHours(48)).minusMillis(1);
        graves.reload();
        pair(b, east, Material.EXPOSED_COPPER_CHEST);
        loaded = true;
        graves.load(new ChunkLoadEvent(chunk, false));
        pair(b, east, Material.WEATHERED_COPPER_CHEST);
        cell(s.x(), s.y(), s.z()).weather(Material.OXIDIZED_COPPER_CHEST);
        click(stranger, b);
        require(stranger.getInventory().isEmpty(), "private until deadline");
        time.instant = time.instant.plusMillis(1);
        var broken = new BlockBreakEvent(b, stranger);
        guards.breakBlock(broken);
        pair(b, east, Material.OXIDIZED_COPPER_CHEST);
        require(!broken.isCancelled() && !graves.intersects(world, s.bounds()), "exact deadline permits natural break");
        golem(b);
        var first = cell(s.x(), s.y(), s.z()).inventory;
        var second = cell(s.x() + 1, s.y(), s.z()).inventory;
        require(first.getItem(26).getAmount() == 16 && second.getItem(5).getAmount() == 16,
                "all 33 native stacks available");
        first.setItem(0, null);
        boot();
        graves.load(new ChunkLoadEvent(chunk, false));
        require(first.getItem(0) == null, "public loot not replenished after restart");
        try (var menus = mockStatic(DeathChestMenu.class)) {
            var westBox = (Chest) b.getState(false);
            var eastBox = (Chest) east.getState(false);
            click(stranger, b.getRelative(BlockFace.DOWN));
            menus.verify(() -> DeathChestMenu.openPublic(stranger, westBox));
            when(stranger.isSneaking()).thenReturn(true);
            click(stranger, east);
            menus.verify(() -> DeathChestMenu.openPublic(stranger, eastBox));
        }
        require(stranger.getInventory().isEmpty() && first.getItem(1) != null && second.getItem(5) != null,
                "public chest opens without taking items in either stance");
        first.clear();
        second.clear();
        graves.reload();
        require(graves.at(b) == null && b.getType() == Material.OXIDIZED_COPPER_CHEST,
                "empty public storage remains as ordinary blocks");
    }
    void publicClockRollback() throws Exception {
        var owner = player("Early");
        var e = die(owner, List.of(ItemStack.of(Material.DIAMOND, 12)));
        var b = graves.location(e).getBlock();
        var s = graves.at(b).site();
        require(graves.intersects(world, new BoundingBox(-3e7, -64, -3e7, 3e7, 320, 3e7)),
                "world-sized query finds private grave");
        require(!graves.intersects(world, new BoundingBox(-16, 0, -16, 0, 90, 0)), "adjacent negative chunk");
        time.instant = time.instant.plus(Duration.ofHours(72));
        require(!graves.protectedBlock(b), "expired chest released");
        var box = cell(s.x(), s.y(), s.z()).inventory;
        box.setItem(0, ItemStack.of(Material.DIAMOND, 4));
        time.instant = time.instant.minus(Duration.ofHours(1));
        require(!graves.protectedBlock(b) && !graves.intersects(world, s.bounds()), "public stays public");
        try (var menus = mockStatic(DeathChestMenu.class)) {
            var chest = (Chest) b.getState(false);
            click(owner, b);
            menus.verify(() -> DeathChestMenu.openPublic(owner, chest));
        }
        require(owner.getInventory().isEmpty() && box.getItem(0).equals(ItemStack.of(Material.DIAMOND, 4)),
                "public click after clock rollback cannot replay escrow or automatically move items");
        box.clear();
        graves.reload();
    }

    public interface LockPlugin extends org.bukkit.plugin.Plugin {
        Locks getLWC();
    }
    public interface Locks {
        Locks getPhysicalDatabase();
        boolean isConnectionUsable();
        Object findProtection(Location block);
        boolean canAccessProtection(Player player, Block block);
    }

    void lockChanges() {
        var p = player("LockCheck");
        var e = die(p, Collections.nCopies(28, ItemStack.of(Material.ENDER_PEARL, 16)));
        var first = graves.location(e).getBlock();
        var second = first.getRelative(BlockFace.EAST);
        var provider = mock(LockPlugin.class);
        var locks = mock(Locks.class);
        when(providers.getPlugin("LWC")).thenReturn(provider);
        when(provider.isEnabled()).thenReturn(true);
        when(provider.getLWC()).thenReturn(locks);
        when(locks.getPhysicalDatabase()).thenReturn(locks);
        click(p, first);
        require(p.getInventory().isEmpty(), "unavailable lock data pauses collection");
        when(locks.isConnectionUsable()).thenReturn(true);
        when(locks.findProtection(second.getLocation())).thenReturn(new Object());
        click(p, first.getRelative(BlockFace.DOWN));
        require(p.getInventory().isEmpty(), "overflow lock applies from glowstone");
        verify(locks).canAccessProtection(p, second);
        when(locks.canAccessProtection(p, second)).thenReturn(true);
        click(p, first);
        require(p.getInventory().contains(Material.ENDER_PEARL, 28 * 16) && graves.at(first) == null,
                "lock access restored and all contents delivered");
        when(providers.getPlugin("LWC")).thenReturn(null);
    }

    void lateWithdrawal() throws Exception {
        var p = player("Revived");
        for (boolean cancelled : List.of(true, false)) {
            var e = event(p, List.of(ItemStack.of(Material.IRON_INGOT, 3)));
            graves.death(e);
            var b = graves.location(e).getBlock();
            if (cancelled) e.setCancelled(true);
            else e.setKeepInventory(true);
            graves.finalDeath(e);
            require(graves.at(b) == null && b.isEmpty(), "withdrawn death removes grave and marker");
            boot();
            graves.recover(p, true);
            require(p.getInventory().isEmpty(), "withdrawn death cannot be reclaimed");
        }
    }

    void golem(Block chest) {
        var golem = mock(CopperGolem.class);
        var target = new ItemTransportingEntityValidateTargetEvent(golem, chest);
        guards.golemTarget(target);
        require(!target.isAllowed(), "golem rejects a private or public death chest");
        var nearby = new ItemTransportingEntityValidateTargetEvent(golem, cell(chest.getX(), 62, chest.getZ()).b);
        guards.golemTarget(nearby);
        require(nearby.isAllowed(), "other golem targets are unaffected");
        var inventory = mock(Inventory.class);
        when(inventory.getLocation()).thenAnswer(ignored -> chest.getLocation());
        var sort = new ItemTransportingEntitySortEvent(golem, ItemStack.of(Material.COBBLESTONE), inventory);
        guards.golemSort(sort);
        require(sort.getResult() == org.bukkit.event.Event.Result.DENY, "golem cannot deposit into death chest");
    }
    void guildReservation(Block b) throws Exception {
        var guild = mock(com.iruixos.markandmantle.MarkAndMantle.class);
        when(guild.getConfig()).thenReturn(new YamlConfiguration());
        var protection = Class.forName("com.iruixos.markandmantle.StructureProtection");
        var ctor = protection.getDeclaredConstructor(com.iruixos.markandmantle.MarkAndMantle.class);
        ctor.setAccessible(true);
        var query = protection.getDeclaredMethod("registeredRegion", World.class, BoundingBox.class);
        query.setAccessible(true);
        var checks = ctor.newInstance(guild);
        when(providers.getPlugin("VanillaPlusSuite")).thenReturn(plugin);
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.hasProtectedDeathChests(eq(world), any()))
                .thenAnswer(c -> graves.intersects(world, c.getArgument(1)));
        require(String.valueOf(query.invoke(checks, world, BoundingBox.of(b))).contains("death chest"),
                "real guild construction preflight respects grave");
        when(providers.getPlugin("MarkAndMantle")).thenReturn(guild);
        when(guild.isEnabled()).thenReturn(true);
        when(guild.hasProtectedBlocks(eq(world), any())).thenReturn(true);
        var allows = DeathSites.class.getDeclaredMethod("allowed", World.class, DeathGrave.Site.class);
        allows.setAccessible(true);
        var different = new DeathGrave.Site(worldId, 5, 65, 5, 1);
        require(Boolean.FALSE.equals(allows.invoke(new DeathSites(plugin), world, different)),
                "death chest preflight respects guild volume");
        when(providers.getPlugin("MarkAndMantle")).thenReturn(null);
        when(providers.getPlugin("VanillaPlusSuite")).thenReturn(null);
    }
    public static final class HologramApiFixture {
        static final Map<String, List<String>> labels = new HashMap<>();
        public static Object getHologram(String name) {
            return labels.get(name);
        }
        public static Object createHologram(String name, Location at, boolean persistent, List<String> lines) {
            require(!persistent && labels.putIfAbsent(name, List.copyOf(lines)) == null, "only one temporary hologram");
            return lines;
        }
        public static void removeHologram(String name) {
            labels.remove(name);
        }
    }
    void hologramAndDeliveryReplay() throws Exception {
        // Supply the documented DHAPI signatures from a provider classloader without bundling the provider.
        var loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            public Class<?> loadClass(String name) throws ClassNotFoundException {
                if (name.equals("eu.decentsoftware.holograms.api.DHAPI")) return HologramApiFixture.class;
                return super.loadClass(name);
            }
        };
        var dh = (org.bukkit.plugin.Plugin) java.lang.reflect.Proxy.newProxyInstance(loader,
                new Class[] {org.bukkit.plugin.Plugin.class},
                (proxy, method, args) -> method.getName().equals("isEnabled") ? Boolean.TRUE : null);
        when(providers.getPlugin("DecentHolograms")).thenReturn(dh);
        var p = player("Hologram");
        var plate = guildArmor();
        p.getInventory().setChestplate(plate);
        var e = die(p, List.of(plate));
        var b = graves.location(e).getBlock();
        require(HologramApiFixture.labels.size() == 1
                        && HologramApiFixture.labels.values().iterator().next().contains(
                                "A very loud practical lesson."),
                "complete epitaph in DHAPI label");
        require(b.getRelative(BlockFace.NORTH).isEmpty() && b.getRelative(BlockFace.WEST).isEmpty(),
                "hologram replaces signs");
        config.set("death-chests.display", "signs");
        graves.reload();
        require(HologramApiFixture.labels.isEmpty() && b.getRelative(BlockFace.NORTH).getState() instanceof Sign
                        && b.getRelative(BlockFace.WEST).getState() instanceof Sign, "reloading signs retires the label");
        config.set("death-chests.display", "hologram");
        graves.reload();
        require(HologramApiFixture.labels.size() == 1 && b.getRelative(BlockFace.NORTH).isEmpty()
                        && b.getRelative(BlockFace.WEST).isEmpty(), "switching back leaves exactly one label");
        p.getInventory().clear();
        // Simulate a player save failure after inventory application and before journal acknowledgment.
        doThrow(new IllegalStateException("synthetic interrupted save")).doNothing().when(p).saveData();
        click(p, b);
        require(p.getInventory().getChestplate().equals(plate) && graves.at(b).delivery() != null,
                "interrupted delivery retained for reconciliation");
        boot();
        graves.recover(p, true);
        graves.recover(p, true);
        require(p.getInventory().getChestplate().equals(plate)
                        && p.getInventory().first(Material.DIAMOND_CHESTPLATE) == -1,
                "completed inventory receipt prevents redelivery");
        require(HologramApiFixture.labels.isEmpty() && graves.at(b) == null,
                "hologram removed on final claim or restart");
        when(providers.getPlugin("DecentHolograms")).thenReturn(null);
    }
    void independentReturns() throws Exception {
        var one = player("North");
        var two = player("South");
        loaded = false;
        try {
            die(one, List.of(ItemStack.of(Material.RAW_IRON, 9)));
            die(two, List.of(ItemStack.of(Material.COPPER_INGOT, 7)));
            die(one, List.of(ItemStack.of(Material.RAW_GOLD, 4)));
            var key = new NamespacedKey(plugin, "death_return");
            var data = one.getPersistentDataContainer();
            data.set(key, PersistentDataType.STRING, "invalid: true");
            boot();
            graves.recover(one, true);
            require(one.getInventory().contains(Material.RAW_IRON, 9)
                            && one.getInventory().contains(Material.RAW_GOLD, 4)
                            && !one.getInventory().contains(Material.COPPER_INGOT) && two.getInventory().isEmpty(),
                    "one damaged player record cannot block other returns or cross owners");
            require("invalid: true".equals(data.get(key, PersistentDataType.STRING)), "invalid record preserved");
            data.remove(key);
            boot();
            graves.recover(one, false);
            graves.recover(two, true);
            require(!one.getInventory().contains(Material.RAW_IRON, 10)
                            && !one.getInventory().contains(Material.RAW_GOLD, 5)
                            && two.getInventory().contains(Material.COPPER_INGOT, 7),
                    "restart and retry do not mix or repeat deliveries");
        } finally {
            loaded = true;
        }
    }

    void emergencyPlayerData() throws Exception {
        Path journal = directory.resolve("death-chests"), backup = directory.resolve("saved-journal");
        Files.move(journal, backup);
        Files.writeString(journal, "simulate a failed storage mount");
        var p = player("Emergency");
        var plate = guildArmor();
        p.getInventory().setChestplate(plate);
        loaded = false;
        try {
            var event = die(p, List.of(plate));
            require(event.getDrops().isEmpty(), "independent fallback accepted ownership");
            p.getInventory().clear();
            graves.recover(p, false);
            graves.recover(p, false);
            require(p.getInventory().getChestplate().equals(plate)
                            && p.getInventory().first(Material.DIAMOND_CHESTPLATE) == -1,
                    "player-data fallback retains guild gear exactly once");
        } finally {
            Files.delete(journal);
            Files.move(backup, journal);
            loaded = true;
        }
    }
    public static void main(String[] args) {
        var out = new PrintStream(new FileOutputStream(FileDescriptor.out), true);
        try {
            SharedConstants.tryDetectVersion();
            LaunchEntryPointHandler.INSTANCE.populateProviderStorage();
            Bootstrap.bootStrap();
            var lookups = VanillaRegistries.createWorldLookup();
            var registries = new ArrayList<net.minecraft.core.Registry<?>>();
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)
                    .registries()
                    .forEach(e -> registries.add(e.value()));
            var enchants = new MappedRegistry<>(Registries.ENCHANTMENT, Lifecycle.stable());
            lookups.lookupOrThrow(Registries.ENCHANTMENT)
                    .listElements()
                    .forEach(h -> enchants.register(h.key(), h.value(), RegistrationInfo.BUILT_IN));
            enchants.bindAllTagsToEmpty();
            enchants.freeze();
            PaperRegistryAccess.instance().registerRegistry(enchants);
            registries.add(enchants);
            CraftRegistry.setMinecraftRegistry(new RegistryAccess.ImmutableRegistryAccess(registries));
            BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookups).forEach(
                    DataComponentInitializers.PendingComponents::apply);
            var blockRegistry = BuiltInRegistries.BLOCK;
            var copper = new ArrayList<Holder<net.minecraft.world.level.block.Block>>();
            try (var in = DeathChestCheck.class.getResourceAsStream("/data/minecraft/tags/block/copper_chests.json")) {
                for (var entry : com.google.gson.JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in)))
                        .getAsJsonObject().getAsJsonArray("values")) {
                    var key=net.minecraft.resources.ResourceKey.create(Registries.BLOCK,net.minecraft.resources.Identifier.parse(entry.getAsString()));
                    copper.add(blockRegistry.getOrThrow(key));
                }
            }
            blockRegistry.prepareTagReload(new net.minecraft.tags.TagLoader.LoadResult<>(Registries.BLOCK,
                    Map.of(net.minecraft.tags.BlockTags.COPPER_CHESTS,copper))).apply();
            var check = new DeathChestCheck();
            check.privateClaim();
            out.println("PASS private copper chest, signs, protection, restart, glowstone claim, guild-stamped armor "
                        + "and offhand");
            check.fallback();
            out.println("PASS failed placement, death-screen disconnect, respawn, occupied slots, partial recovery, "
                        + "retry and keepInventory");
            check.selectedStacks();
            out.println("PASS stack selection, odd splits, gear metadata, partial and full storage, quick recovery");
            check.legacyPairs();
            out.println("PASS legacy pair repair, lock exclusion and ordinary neighbour isolation");
            check.expiry();
            out.println("PASS 72-hour boundary, timed double chest, saved public handoff and manual opening");
            check.publicClockRollback();
            check.lockChanges();
            out.println("PASS LWC API fixture for unavailable storage, locked overflow and restored access");
            check.lateWithdrawal();
            out.println("PASS post-release clock rollback, large-area reservations, late cancellation and retention");
            check.hologramAndDeliveryReplay();
            out.println("PASS optional hologram create/remove/fallback, interrupted save and idempotent delivery");
            check.independentReturns();
            out.println("PASS independent owners and returns despite corrupt emergency data, restart and retry");
            check.emergencyPlayerData();
            out.println("PASS player-data recovery when the grave journal cannot be written");
        } catch (Throwable failure) {
            failure.printStackTrace(new PrintStream(new FileOutputStream(FileDescriptor.err), true));
            System.exit(1);
        }
    }
}
