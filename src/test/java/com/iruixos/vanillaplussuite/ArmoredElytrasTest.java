package com.iruixos.vanillaplussuite;

import java.util.List;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

class ArmoredElytrasTest {
    private final World world = mock(World.class);
    private final ItemStack combined = stack(), wings = stack(), armor = stack();

    private static ItemStack stack() {
        var stack = mock(ItemStack.class);
        when(stack.clone()).thenReturn(stack);
        return stack;
    }

    private Item drop(ItemStack stack) {
        var item = mock(Item.class);
        when(item.getLocation()).thenReturn(new Location(world, 1, 4, 1));
        when(item.isValid()).thenReturn(true);
        when(item.getItemStack()).thenReturn(stack);
        when(world.dropItem(any(), same(stack))).thenReturn(item);
        return item;
    }

    @Test void vetoOnSecondOutputOnlyRollsBackTheFirst() {
        var input = drop(combined);
        var first = drop(wings);
        var second = drop(armor);
        when(second.isValid()).thenReturn(false);
        ArmoredElytras.exchange(List.of(input), List.of(combined), wings, armor);
        verify(first).remove();
        verify(input, never()).remove();
    }

    @Test void replacementDuringSpawnPreservesBothInputs() {
        var first = drop(wings);
        var second = drop(armor);
        var output = drop(combined);
        when(output.getItemStack()).thenReturn(armor);
        ArmoredElytras.exchange(List.of(first, second), List.of(wings, armor), combined);
        verify(output).remove();
        verify(first, never()).remove();
        verify(second, never()).remove();
    }

    @Test void successfulExchangeConsumesTheOriginalOnlyAfterCheckingBothOutputs() {
        var input = drop(combined);
        var first = drop(wings);
        var second = drop(armor);
        ArmoredElytras.exchange(List.of(input), List.of(combined), wings, armor);
        var order = inOrder(first, second, input);
        order.verify(first).getItemStack();
        order.verify(second).getItemStack();
        order.verify(input).getItemStack();
        order.verify(input).remove();
        verify(first, never()).remove();
        verify(second, never()).remove();
    }
}
