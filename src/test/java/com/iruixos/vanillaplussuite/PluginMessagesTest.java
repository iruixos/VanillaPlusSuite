package com.iruixos.vanillaplussuite;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PluginMessagesTest {
    @Test void retainsColoursAndSuppliesOneConsistentPrefix() {
        var legacy = LegacyComponentSerializer.legacyAmpersand();
        for (var message : new String[] {"Rowan &7is now AFK.", "&7[Vanilla+] &eRowan &7is now AFK.",
                "§a[Vanilla+] §bRowan §7is now AFK.", "&7[Vanilla+] &ERowan &7is now AFK."}) {
            assertEquals("&7[Vanilla+] &eRowan &7is now AFK.", legacy.serialize(PluginMessages.format(message)));
        }
    }

    @Test void preservesLiteralAmpersandsInternalPrefixesAndSignExamples() {
        String body = "A & B [Vanilla+] /sign color #FF69B4 2";
        assertEquals("[Vanilla+] " + body, PlainTextComponentSerializer.plainText().serialize(PluginMessages.format(body)));
    }

    @Test void uppercaseFormattingCodesInExistingConfigurationStillWork() {
        assertEquals("&7[Vanilla+] &eRowan &cis back",
                LegacyComponentSerializer.legacyAmpersand().serialize(PluginMessages.format("Rowan &Cis back")));
    }
}
