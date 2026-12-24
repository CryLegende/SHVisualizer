package org.Cry_Legende.sHVisualizer;

import org.bukkit.Note;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NotesTest {

    @Test
    void numeroDesVingtCinqNotes() {
        for (int i = 0; i <= 24; i++) {
            assertEquals(i, Notes.numero(new Note(i)));
        }
    }
}
