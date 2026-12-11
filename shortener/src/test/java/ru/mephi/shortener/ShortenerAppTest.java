package ru.mephi.shortener;

import org.junit.jupiter.api.Test;
import ru.mephi.shortener.config.ConfigurationException;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ShortenerAppTest {

    @Test
    public void parsesConfigOptionInBothForms() {
        assertEquals(Optional.of(Path.of("a.properties")),
                ShortenerApp.configPath(new String[] {"--config", "a.properties"}));
        assertEquals(Optional.of(Path.of("b.properties")),
                ShortenerApp.configPath(new String[] {"--config=b.properties"}));
    }

    @Test
    public void rejectsUnknownArguments() {
        assertThrows(ConfigurationException.class, () -> ShortenerApp.configPath(new String[] {"--verbose"}));
    }

    @Test
    public void serveCommandSwitchesToHttpMode() {
        assertTrue(ShortenerApp.isServeMode(new String[] {"serve"}));
        assertTrue(ShortenerApp.isServeMode(new String[] {"serve", "--config", "a.properties"}));
        assertFalse(ShortenerApp.isServeMode(new String[] {}));
        assertFalse(ShortenerApp.isServeMode(new String[] {"--config", "serve"}));
    }
}
