package com.iruixos.vanillaplussuite;

import java.util.Arrays;
import java.util.List;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeathItemsTest {
    private ItemStack stack(int count) {
        var item = mock(ItemStack.class);
        when(item.getAmount()).thenReturn(count);
        when(item.getMaxStackSize()).thenReturn(64);
        when(item.asQuantity(anyInt())).thenAnswer(c -> stack(c.getArgument(0)));
        when(item.clone()).thenAnswer(c -> stack(count));
        return item;
    }

    private PlayerInventory inventory(ItemStack[] slots) {
        var inventory = mock(PlayerInventory.class);
        when(inventory.getContents()).thenReturn(slots);
        when(inventory.getMaxStackSize()).thenReturn(64);
        return inventory;
    }

    @ParameterizedTest
    @CsvSource({"1,true,1", "2,true,1", "9,true,5", "64,true,32", "9,false,9"})
    void manualRecoveryTakesOnlyTheSelectionIntoStorage(int count, boolean half, int moved) {
        var first = new DeathItems.Drop(stack(4), -1);
        var selected = new DeathItems.Drop(stack(count), 40);
        var last = new DeathItems.Drop(stack(1), 38);
        var drops = List.of(first, selected, last);
        var slots = new ItemStack[41];
        var transfer = DeathItems.take(inventory(slots), drops, 1, half);
        assertEquals(moved, transfer.moved());
        assertEquals(moved, transfer.contents()[0].getAmount());
        assertNull(transfer.contents()[40]);
        assertNull(slots[0]);
        assertEquals(count, selected.item().getAmount());
        assertSame(first, transfer.remaining().getFirst());
        assertSame(last, transfer.remaining().getLast());
        if (count == moved) assertEquals(2, transfer.remaining().size());
        else {
            assertEquals(3, transfer.remaining().size());
            assertEquals(count - moved, transfer.remaining().get(1).item().getAmount());
            assertEquals(40, transfer.remaining().get(1).slot());
        }
    }

    @Test void fullStorageLeavesEvenWearableLootInTheGrave() {
        var drops = List.of(new DeathItems.Drop(stack(1), 38));
        var slots = new ItemStack[41];
        Arrays.fill(slots, 0, 36, stack(64));
        var result = DeathItems.take(inventory(slots), drops, 0, false);
        assertEquals(0, result.moved());
        assertEquals(drops, result.remaining());
        assertNull(result.contents()[38]);
    }
}
