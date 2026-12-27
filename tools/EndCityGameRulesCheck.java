package com.iruixos.vanillaplussuite;

import io.papermc.paper.plugin.entrypoint.LaunchEntryPointHandler;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import org.bukkit.Difficulty;
import org.bukkit.GameRules;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftRegistry;
import org.bukkit.plugin.java.JavaPlugin;

import static org.mockito.Mockito.*;

/** Run with the Paper 26.4.1 server runtime, built plugin and Mockito 5.20 agent. */
public final class EndCityGameRulesCheck {
    public static void main(String[] args) {
        var output = System.out;
        SharedConstants.tryDetectVersion();
        LaunchEntryPointHandler.INSTANCE.populateProviderStorage();
        Bootstrap.bootStrap();
        CraftRegistry.setMinecraftRegistry(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));

        var plugin = mock(JavaPlugin.class);
        var server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        var shulkers = new EndCityShulkers(plugin);
        int cases = 0;
        Boolean[] values = {true, false, null};
        for (World.Environment environment : List.of(World.Environment.THE_END, World.Environment.NORMAL)) {
            for (Difficulty difficulty : List.of(Difficulty.HARD, Difficulty.PEACEFUL)) {
                for (boolean allow : List.of(true, false)) {
                    for (Boolean mobs : values) {
                        for (Boolean monsters : values) {
                            World world = mock(World.class);
                            when(server.getWorlds()).thenReturn(List.of(world));
                            when(world.getEnvironment()).thenReturn(environment);
                            when(world.getDifficulty()).thenReturn(difficulty);
                            when(world.getAllowMonsters()).thenReturn(allow);
                            when(world.getGameRuleValue(GameRules.SPAWN_MOBS)).thenReturn(mobs);
                            when(world.getGameRuleValue(GameRules.SPAWN_MONSTERS)).thenReturn(monsters);
                            shulkers.tick();
                            // The visitor scan is the first step after checking spawn eligibility.
                            boolean eligible = environment == World.Environment.THE_END
                                    && difficulty == Difficulty.HARD && allow
                                    && Boolean.TRUE.equals(mobs) && Boolean.TRUE.equals(monsters);
                            verify(world, times(eligible ? 1 : 0)).getPlayers();
                            cases++;
                        }
                    }
                }
            }
        }
        output.println("PASS " + cases + " End City spawn rule, difficulty and world combinations");
    }
}
