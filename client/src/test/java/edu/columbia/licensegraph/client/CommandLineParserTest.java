package edu.columbia.licensegraph.client;

import org.junit.jupiter.api.Test;

import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandLineParserTest {

    @Test
    void parsesInstanceAndServiceUrl() {
        CommandLineParser parser = new CommandLineParser();

        Map<String, String> options = parser.parseOptions(
                new String[]{
                        "--instance", "laptop-1",
                        "--service-url", "http://localhost:8080"
                },
                0
        );

        assertEquals("laptop-1", options.get("--instance"));
        assertEquals(
                "http://localhost:8080",
                options.get("--service-url")
        );
    }

    /**
     * AI-assisted:
     */
    @Test
    void parsesManifestPath() {
        CommandLineParser parser = new CommandLineParser();

        Map<String, String> options = parser.parseOptions(
                new String[]{"demo/manifest-chain.json"},
                0
        );

        assertEquals(
                "demo/manifest-chain.json",
                options.get("manifest")
        );
    }

    @Test
    void rejectsOptionWithoutValue() {
        CommandLineParser parser = new CommandLineParser();

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parseOptions(
                        new String[]{"--instance", "--asset", "Model-A:1"},
                        0
                )
        );
    }

    @Test
    void rejectsMultipleManifestPaths() {
        CommandLineParser parser = new CommandLineParser();

        assertThrows(
                IllegalArgumentException.class,
                () -> parser.parseOptions(
                        new String[]{
                                "manifest-one.json",
                                "manifest-two.json"
                        },
                        0
                )
        );
    }

    /**
     * AI-assisted:
     */
    @Test
    void rejectsDuplicateOptions() {
        CommandLineParser parser = new CommandLineParser();

        String[] args = {
                "--instance", "dev",
                "--instance", "prod"
        };

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> parser.parseOptions(args, 0)
        );

        org.junit.jupiter.api.Assertions.assertTrue(
                exception.getMessage().contains("Duplicate option")
        );
    }
}