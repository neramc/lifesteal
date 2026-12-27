package dev.lifesteal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** 계층 경계와 금지된 API를 소스 수준에서 확인한다. */
class ArchitectureTest {

    private static final Path SOURCES = Path.of("src/main/java/dev/lifesteal");

    private static List<String> violations(String directory, String regex) throws IOException {
        Pattern forbidden = Pattern.compile(regex);
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SOURCES.resolve(directory))) {
            for (Path file :
                    files.filter(path -> path.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int index = 0; index < lines.size(); index++) {
                    if (forbidden.matcher(lines.get(index)).find()) {
                        found.add(file + ":" + (index + 1) + " "
                                + lines.get(index).strip());
                    }
                }
            }
        }
        return found;
    }

    @Test
    void coreLayersDoNotDependOnTheServer() throws IOException {
        String server = "org\\.bukkit|io\\.papermc|net\\.kyori|com\\.destroystokyo";
        for (String layer : List.of("domain", "application", "persistence")) {
            assertEquals(List.of(), violations(layer, server));
        }
    }

    @Test
    void dependenciesPointInward() throws IOException {
        assertEquals(List.of(), violations("domain", "import dev\\.lifesteal\\.(?!domain)"));
        assertEquals(List.of(), violations("persistence", "import dev\\.lifesteal\\.(?!domain|persistence)"));
        assertEquals(
                List.of(), violations("application", "import dev\\.lifesteal\\.(?!domain|persistence|application)"));
    }

    @Test
    void supportingServerLayersDoNotDependOnIntegration() throws IOException {
        for (String layer : List.of("config", "messaging", "item")) {
            assertEquals(List.of(), violations(layer, "import dev\\.lifesteal\\.(platform|bootstrap)"));
        }
        assertEquals(List.of(), violations("platform", "import dev\\.lifesteal\\.bootstrap"));
    }

    @Test
    void unsafeServerApisAreNotUsed() throws IOException {
        assertEquals(
                List.of(),
                violations(
                        "",
                        "BukkitScheduler|BukkitRunnable|net\\.minecraft|org\\.bukkit\\.craftbukkit"
                                + "|java\\.lang\\.reflect|\\.teleport\\(|getAddress\\(|Thread\\.sleep"));
    }

    @Test
    void blockingWaitsExistOnlyInDatabaseStartup() throws IOException {
        List<String> waits = violations("", "\\.join\\(\\)|\\.get\\(\\d|getNow\\(|awaitTermination");
        assertEquals(
                List.of(),
                waits.stream()
                        .filter(line -> !line.contains("persistence/Database.java"))
                        .toList());
    }
}
