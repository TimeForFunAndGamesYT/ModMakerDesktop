package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class FabricPlayerTest {
    @TempDir Path folder;
    @Test void missingWrapperGivesUsefulErrorWithoutStarting() {
        IOException error = assertThrows(IOException.class, () -> FabricPlayer.play(folder, line -> {}));
        assertTrue(error.getMessage().contains("Gradle wrapper"));
    }
}
