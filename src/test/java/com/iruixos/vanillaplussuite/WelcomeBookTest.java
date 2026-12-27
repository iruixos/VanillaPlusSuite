package com.iruixos.vanillaplussuite;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WelcomeBookTest {
    private final UUID issued = UUID.randomUUID(), waiting = UUID.randomUUID();

    private YamlConfiguration history() {
        var y = new YamlConfiguration();
        y.set("initial-scan-complete", true);
        y.set("delivered", List.of(issued.toString()));
        y.set("eligible", List.of(issued.toString(), waiting.toString()));
        return y;
    }

    @Test void deliveredPlayerNeverReentersTheQueue() {
        var state = WelcomeBook.DeliveryState.read(history());
        assertTrue(state.scanned());
        assertEquals(Set.of(issued), state.delivered());
        assertEquals(Set.of(waiting), state.eligible());
    }

    @Test void corruptOrTruncatedDeliveryHistoryCannotBecomeAnEmptyList() {
        for (var key : List.of("initial-scan-complete", "delivered", "eligible")) {
            var y = history();
            y.set(key, null);
            assertThrows(IllegalArgumentException.class, () -> WelcomeBook.DeliveryState.read(y), key);
            y.set(key, "false");
            assertThrows(IllegalArgumentException.class, () -> WelcomeBook.DeliveryState.read(y), key);
        }
    }

    @Test void unparseablePlayerIdsCannotSilentlyDisappear() {
        for (Object value : List.of("not a UUID", "1-1-1-1-1", Map.of("player", issued.toString()), 7)) {
            var y = history();
            y.set("delivered", List.of(issued.toString(), value));
            assertThrows(IllegalArgumentException.class, () -> WelcomeBook.DeliveryState.read(y));
        }
    }

    @Test void malformedChapterListsFailBeforeAnyChapterCanBeRetired() {
        for (var ids : List.of(List.of(), List.of("ok", "ok"), List.of("rules", Map.of("title", "old")),
                List.of("one", false), List.of("start", "../chapter"), List.of("MixedCase"))) {
            var y = new YamlConfiguration();
            y.set("chapters", ids);
            assertThrows(IllegalArgumentException.class, () -> WelcomeBook.validateChapterIds(y));
        }
    }

    @Test void numericFileNamesKeepTheirPosition() {
        var y = new YamlConfiguration();
        y.set("chapters", List.of("welcome", 42, "help"));
        assertEquals(List.of("welcome", "42", "help"), List.copyOf(WelcomeBook.validateChapterIds(y)));
    }
}
