package com.iruixos.vanillaplussuite;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

final class StoredItemDataTest {
    private static byte[] compressed(byte[] raw) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(out)) { gzip.write(raw); }
        return out.toByteArray();
    }

    @Test void checksCompoundWithinFrameAndVerifiesCrc() throws Exception {
        byte[] raw = {10,0,0, 9,0,1,'a', 8,0,0,0,1, 0,1,'x', 11,0,1,'b', 0,0,0,1, 0,0,0,7, 0};
        byte[] bytes = compressed(raw);
        byte[] frame = new byte[bytes.length + 9];
        System.arraycopy(bytes, 0, frame, 9, bytes.length);
        assertEquals(raw.length, StoredItemData.check(frame, 9, bytes.length));
        bytes[bytes.length - 8] ^= 1;
        assertThrows(IOException.class, () -> StoredItemData.check(bytes, 0, bytes.length));
    }

    @Test void rejectsTruncatedFieldsUnboundedCountsAndOversizedInflation() throws Exception {
        byte[] deep = new byte[3 * 70 + 71];
        for (int i = 0; i < 70; i++) deep[i * 3] = 10;
        for (byte[] raw : new byte[][] {
                {10,0,0, 8,0,0, 0,2,1}, {10,0,0, 7,0,0, 127,-1,-1,-1,0},
                {10,0,0, 9,0,0, 1,127,-1,-1,-1,0}, {10,0,0, 12,0,0, -1,-1,-1,-1,0},
                {10,0,0,0,1}, deep, new byte[StoredItemData.MAX_EXPANDED + 1]}) {
            byte[] bytes = compressed(raw);
            assertThrows(IOException.class, () -> StoredItemData.check(bytes, 0, bytes.length));
            assertThrows(IOException.class, () -> ArmoredElytras.decode(ArmoredElytras.packPaperBytes(bytes)));
        }
    }

    @Test void keepsOldReceiptsAndStoresLargerOnesAsBytes() {
        var key = NamespacedKey.minecraft("test");
        var data = mock(PersistentDataContainer.class);
        String old = "A".repeat(65_535);
        assertNull(DeathChests.emergencyData(data, key));
        DeathChests.setEmergency(data, key, old);
        verify(data).set(key, PersistentDataType.STRING, old);
        when(data.has(key)).thenReturn(true);
        when(data.has(key, PersistentDataType.STRING)).thenReturn(true);
        when(data.get(key, PersistentDataType.STRING)).thenReturn(old);
        assertEquals(old, DeathChests.emergencyData(data, key));
        String longer = old + "B";
        byte[] bytes = longer.getBytes(StandardCharsets.UTF_8);
        DeathChests.setEmergency(data, key, longer);
        verify(data).set(key, PersistentDataType.BYTE_ARRAY, bytes);
        when(data.has(key, PersistentDataType.STRING)).thenReturn(false);
        when(data.has(key, PersistentDataType.BYTE_ARRAY)).thenReturn(true);
        when(data.get(key, PersistentDataType.BYTE_ARRAY)).thenReturn(bytes);
        assertEquals(longer, DeathChests.emergencyData(data, key));
        DeathChests.setEmergency(data, key, null);
        verify(data).remove(key);
    }

    @Test void doesNotOverwriteUnknownOrOversizedReceipts() {
        var key = NamespacedKey.minecraft("test");
        var data = mock(PersistentDataContainer.class);
        when(data.has(key)).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> DeathChests.emergencyData(data, key));
        assertThrows(IllegalArgumentException.class,
                () -> DeathChests.setEmergency(data, key, "A".repeat(2 * 1024 * 1024 + 1)));
        verify(data, never()).remove(key);
        verify(data, never()).set(any(), any(), any());
    }
}
