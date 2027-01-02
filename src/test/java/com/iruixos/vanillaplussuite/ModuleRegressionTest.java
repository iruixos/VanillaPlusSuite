package com.iruixos.vanillaplussuite;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.util.Base64;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

class ModuleRegressionTest {
    @Test void newArmorPayloadLimitIncludesTheLastRecoverableByte() throws Exception {
        byte[] bytes = new byte[ArmoredElytras.MAX_ITEM_BYTES];
        bytes[0] = 42;
        bytes[bytes.length - 1] = 12;
        String stored = ArmoredElytras.packPaperBytes(bytes);
        assertTrue(stored.startsWith("nbt1:"));
        new java.io.DataOutputStream(new ByteArrayOutputStream()).writeUTF(stored);
        assertArrayEquals(bytes, Base64.getDecoder().decode(stored.substring(5)));
        assertThrows(IOException.class, () -> ArmoredElytras.packPaperBytes(new byte[bytes.length + 1]));
        assertThrows(IOException.class, () -> ArmoredElytras.decode("nbt1:" + "A".repeat(200_004)));
    }

    @Test void malformedAndOversizedLegacyRecordsAreRejectedBeforeAnOutputExists() {
        assertThrows(IOException.class, () -> ArmoredElytras.decode(null));
        assertThrows(IOException.class, () -> ArmoredElytras.decode("not-base64!"));
        assertThrows(IOException.class, () -> ArmoredElytras.decode("A".repeat(2_000_001)));
    }

    @Test void legacyReaderAcceptsDataContainersButRequiresAnItemRoot() throws Exception {
        var values = new HashMap<String, Object>();
        values.put("version", 1);
        IOException error = assertThrows(IOException.class, () -> ArmoredElytras.decode(serialized(values)));
        assertEquals("Invalid legacy item", error.getMessage());
    }

    @Test void legacyReaderRejectsClassesOutsideTheItemSchema() throws Exception {
        var data = serialized(new java.util.Date(0));
        assertThrows(java.io.InvalidClassException.class, () -> ArmoredElytras.decode(data));
    }

    private static String serialized(Object value) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var stream = new ObjectOutputStream(out)) { stream.writeObject(value); }
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    @Test void firstJoinIssuanceDoesNotQueueOldAccountsOrPreviouslyDeliveredCopies() {
        assertTrue(WelcomeBook.shouldQueueNew(false, true, false));
        assertFalse(WelcomeBook.shouldQueueNew(true, true, false));
        assertFalse(WelcomeBook.shouldQueueNew(false, false, false));
        assertFalse(WelcomeBook.shouldQueueNew(false, true, true));
    }

    @Test void mergePolicyIsSymmetricAndSeparatesFiniteIndefiniteAndVanillaDrops() {
        Long[] expiry = {null, -1L, 500L, 1000L};
        boolean[][] compatible = {{true,false,false,false}, {false,true,false,false},
                {false,false,true,true}, {false,false,true,true}};
        for (int i=0; i<expiry.length; i++)
            for (int j=0; j<expiry.length; j++)
                assertEquals(compatible[i][j], PersistentPassiveDrops.compatible(expiry[i], expiry[j]));
    }
}
