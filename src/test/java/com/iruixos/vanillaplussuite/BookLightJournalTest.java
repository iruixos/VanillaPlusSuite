package com.iruixos.vanillaplussuite;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BookLightJournalTest {
    @TempDir Path dir;
    final BookLightJournal.Cell cell = new BookLightJournal.Cell(UUID.randomUUID(),-17,-63,32);

    @Test void legacyCoordinatesSurviveFormatUpgradeAndBackupIsExact() throws Exception {
        Path path=dir.resolve("dynamic-light-recovery.yml");
        String original="locations:\n  - '"+cell.encode()+"'\n";
        Files.writeString(path,original);
        var journal=new BookLightJournal(path);
        assertEquals(Map.of(cell,-1),journal.read());
        journal.write(Map.of(cell,14));
        assertEquals(Map.of(cell,14),new BookLightJournal(path).read());
        assertEquals(original,Files.readString(dir.resolve("dynamic-light-recovery.yml.last-good")));
    }

    @Test void unreadablePartialJournalIsNeverOverwritten() throws Exception {
        Path path=dir.resolve("state.yml");
        var journal=new BookLightJournal(path);
        journal.write(Map.of(cell,14));
        String torn=Files.readString(path).replace("=14","=12");
        Files.writeString(path,torn);
        assertThrows(IOException.class,journal::read);
        assertThrows(IOException.class,()->journal.write(Map.of()));
        assertEquals(torn,Files.readString(path));
    }

    @Test void missingPrimaryWithExistingBackupPausesRecovery() throws Exception {
        Path path=dir.resolve("state.yml");
        var journal=new BookLightJournal(path);
        journal.write(Map.of(cell,14)); journal.write(Map.of());
        assertEquals(Map.of(),journal.read());
        Files.delete(path);
        assertThrows(IOException.class,journal::read);
    }

    @Test void malformedAndAmbiguousLegacyFilesAreRejected() throws Exception {
        Path path=dir.resolve("state.yml");
        var journal=new BookLightJournal(path);
        for(String text : new String[]{"locations: bad\n","locations: ['bad']\n",
                "locations: ['"+cell.encode()+"','"+cell.encode()+"']\n","{}\n","version: 3\nentries: []\n"}) {
            Files.writeString(path,text);
            assertThrows(IOException.class,journal::read);
        }
    }
}
