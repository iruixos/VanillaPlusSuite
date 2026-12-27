package com.iruixos.vanillaplussuite;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.plugin.entrypoint.LaunchEntryPointHandler;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.logging.Logger;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.LivingEntity;
import org.bukkit.*;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.CraftRegistry;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.*;
import org.bukkit.event.entity.EntityPotionEffectEvent.Cause;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.mockito.ArgumentCaptor;

import static org.mockito.Mockito.*;

/** Run with the Paper 26.4.1 server runtime, built plugin and Mockito 5.20 agent on the classpath. */
public class InventoryTotemsCheck {
    private final YamlConfiguration config = new YamlConfiguration();
    private final LivingEntity entity = mock(LivingEntity.class);
    private final CraftPlayer player = mock(CraftPlayer.class);
    private final ServerLevel level = mock(ServerLevel.class);
    private final AdvancementProgress progress = mock(AdvancementProgress.class);
    private final DamageSource ordinary = mock(DamageSource.class);
    private final CraftInventoryPlayer inventory = new CraftInventoryPlayer(
            new net.minecraft.world.entity.player.Inventory(mock(ServerPlayer.class), new EntityEquipment()));
    private final Method checkTotem;
    private int events;
    private boolean veto, grantedElsewhere;
    private Runnable duringEvent = () -> {};

    InventoryTotemsCheck() throws Exception {
        var server = mock(CraftServer.class);
        when(server.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(server.getItemFactory()).thenReturn(CraftItemFactory.instance());
        Bukkit.setServer(server);
        var plugin = mock(VanillaPlusSuite.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getConfig()).thenReturn(config);
        var manager = mock(PluginManager.class);
        when(server.getPluginManager()).thenReturn(manager);
        var listener = new InventoryTotems(plugin);
        doAnswer(call -> {
            EntityResurrectEvent event = call.getArgument(0);
            events++;
            if (grantedElsewhere) event.setCancelled(false);
            listener.offerTotem(event);
            duringEvent.run();
            if (veto) event.setCancelled(true);
            listener.finishResurrection(event);
            return null;
        }).when(manager).callEvent(any(EntityResurrectEvent.class));
        when(level.getCraftServer()).thenReturn(server);
        when(entity.level()).thenReturn(level);
        when(entity.getRandom()).thenReturn(RandomSource.create(1));
        when(entity.getBukkitEntity()).thenReturn(player);
        when(player.getInventory()).thenReturn(inventory);
        var world = mock(World.class);
        when(player.getWorld()).thenReturn(world);
        when(player.getLocation()).thenReturn(new Location(world, 1, 65, 1));
        var advancement = mock(Advancement.class);
        when(server.getAdvancement(NamespacedKey.minecraft("adventure/totem_of_undying"))).thenReturn(advancement);
        when(advancement.getCriteria()).thenReturn(Set.of("used_totem"));
        when(player.getAdvancementProgress(advancement)).thenReturn(progress);
        when(entity.getItemInHand(any())).thenAnswer(call -> CraftItemStack.unwrap(
                call.getArgument(0) == InteractionHand.MAIN_HAND ? inventory.getItemInMainHand() : inventory.getItemInOffHand()));
        checkTotem = LivingEntity.class.getDeclaredMethod("checkTotemDeathProtection", DamageSource.class);
        checkTotem.setAccessible(true);
    }

    private boolean revive(DamageSource source) throws Exception {
        return (boolean) checkTotem.invoke(entity, source);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    void run() throws Exception {
        var totem = ItemStack.of(Material.TOTEM_OF_UNDYING);
        var sword = ItemStack.of(Material.DIAMOND_SWORD);
        var shield = ItemStack.of(Material.SHIELD);
        inventory.setItemInMainHand(sword);
        inventory.setItemInOffHand(shield);
        inventory.setItem(35, totem.clone());
        check(!revive(ordinary) && inventory.getItem(35).equals(totem), "disabled stored totem");
        config.set("inventory-totems.enabled", true);
        check(revive(ordinary) && inventory.getItem(35) == null, "one stored totem saves the player");
        check(inventory.getItemInMainHand().equals(sword) && inventory.getItemInOffHand().equals(shield), "both hands preserved");
        verify(entity).setHealth(1.0F);
        verify(entity).removeAllEffects(Cause.TOTEM);
        var effects = ArgumentCaptor.forClass(MobEffectInstance.class);
        verify(entity, times(3)).addEffect(effects.capture(), eq(Cause.TOTEM));
        check(effects.getAllValues().stream().map(MobEffectInstance::getEffect).collect(java.util.stream.Collectors.toSet())
                .equals(Set.of(MobEffects.REGENERATION, MobEffects.ABSORPTION, MobEffects.FIRE_RESISTANCE)), "native revival effects");
        verify(level).broadcastEntityEvent(entity, (byte) 35);
        verify(player).incrementStatistic(Statistic.USE_ITEM, Material.TOTEM_OF_UNDYING);
        verify(progress).awardCriteria("used_totem");
        check(!revive(ordinary), "second hit with no totems");
        inventory.setItem(8, totem.clone());
        inventory.setItem(12, totem.clone());
        inventory.setItemInOffHand(totem.clone());
        veto = true;
        check(!revive(ordinary) && inventory.getItemInOffHand().equals(totem) && inventory.getItem(8).equals(totem),
                "a vetoed held totem does not fall back to storage");
        veto = false;
        for (boolean enabled : new boolean[]{false, true}) {
            config.set("inventory-totems.enabled", enabled);
            inventory.setItemInMainHand(totem.clone());
            inventory.setItemInOffHand(totem.clone());
            check(revive(ordinary) && inventory.getItemInMainHand().isEmpty() && inventory.getItemInOffHand().equals(totem), "main hand first");
            check(revive(ordinary) && inventory.getItemInOffHand().isEmpty() && inventory.getItem(8).equals(totem), "offhand before storage");
        }
        check(revive(ordinary) && inventory.getItem(8) == null && inventory.getItem(12).equals(totem), "unselected hotbar slot");
        int before = events;
        var bypass = mock(DamageSource.class);
        when(bypass.is(DamageTypeTags.BYPASSES_INVULNERABILITY)).thenReturn(true);
        check(!revive(bypass) && events == before && inventory.getItem(12).equals(totem), "vanilla totem-bypassing damage");
        grantedElsewhere = true;
        check(revive(ordinary) && inventory.getItem(12).equals(totem), "another resurrection provider");
        grantedElsewhere = false;
        var stack = totem.clone();
        stack.setData(DataComponentTypes.MAX_STACK_SIZE, 4);
        stack.editMeta(meta -> meta.customName(net.kyori.adventure.text.Component.text("Keepsake")));
        stack.setAmount(3);
        inventory.setItem(12, stack.clone());
        veto = true;
        check(!revive(ordinary) && inventory.getItem(12).equals(stack), "veto restores named stack in its slot");
        veto = false;
        check(revive(ordinary) && inventory.getItem(12).equals(stack.asQuantity(2)), "successful rescue debits just one");
        inventory.clear();
        inventory.setItem(12, stack.asOne());
        veto = true;
        duringEvent = () -> inventory.setItem(12, shield.clone());
        check(!revive(ordinary) && inventory.getItem(12).equals(shield) && inventory.containsAtLeast(stack.asOne(), 1),
                "veto after another plugin fills the slot");
        duringEvent = () -> {};
        veto = false;
        inventory.clear();
        var inert = totem.clone();
        inert.unsetData(DataComponentTypes.DEATH_PROTECTION);
        inventory.setItem(8, inert);
        inventory.setHelmet(totem.clone());
        check(!revive(ordinary) && inventory.getItem(8).equals(inert) && inventory.getHelmet().equals(totem),
                "storage only and a working death-protection component required");
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        LaunchEntryPointHandler.INSTANCE.populateProviderStorage();
        Bootstrap.bootStrap();
        CraftRegistry.setMinecraftRegistry(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(VanillaRegistries.createWorldLookup())
                .forEach(DataComponentInitializers.PendingComponents::apply);
        new InventoryTotemsCheck().run();
        new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out)).println(
                "PASS native totem revival, effects, held priority, toggle, storage, bypass, cancellation and exact stack consumption");
    }
}
