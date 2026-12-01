package edu.columbia.licensegraph.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

public class ApiKeyStore {

    private final Path directory;

    public ApiKeyStore() {
        this(Paths.get(
                System.getProperty("user.home"),
                ".licensegraph-gate"));
    }

    ApiKeyStore(Path directory) {
        this.directory = directory;
    }

    /**
     * AI-assisted:
     */
    public void save(String instance, String serviceUrl, String apiKey) {
        validateInstance(instance);

        if (serviceUrl == null || serviceUrl.isBlank()
                || apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException(
                    "Service URL and API key are required.");
        }

        try {
            Files.createDirectories(directory);

            Path file = getFile(instance);
            Properties properties = new Properties();
            properties.setProperty("serviceUrl", serviceUrl);
            properties.setProperty("apiKey", apiKey);

            try (OutputStream output = Files.newOutputStream(
                    file,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE)) {
                properties.store(output, "LicenseGraph client credentials");
            }
        } catch (IOException exception) {
            throw new ApiClientException(
                    "Could not save credentials for instance " + instance,
                    exception);
        }
    }

    /**
     * AI-assisted:
     */
    public String getApiKey(String instance) {
        return load(instance).getProperty("apiKey");
    }

    public String getServiceUrl(String instance) {
        return load(instance).getProperty("serviceUrl");
    }

    private Properties load(String instance) {
        validateInstance(instance);
        Path file = getFile(instance);

        if (!Files.exists(file)) {
            throw new ApiClientException(
                    "No credentials found for instance '" + instance
                            + "'. Run the register command first.");
        }

        Properties properties = new Properties();

        try (InputStream input = Files.newInputStream(file)) {
            properties.load(input);

            String serviceUrl = properties.getProperty("serviceUrl");
            String apiKey = properties.getProperty("apiKey");

            if (serviceUrl == null || serviceUrl.isBlank()
                    || apiKey == null || apiKey.isBlank()) {
                throw new ApiClientException(
                        "Credentials file for instance '" + instance
                                + "' is missing a service URL or API key."
                );
            }

            return properties;
        } catch (IOException exception) {
            throw new ApiClientException(
                    "Could not read credentials for instance " + instance,
                    exception
            );
        }
    }

    private Path getFile(String instance) {
        return directory.resolve(instance + ".properties");
    }

    private void validateInstance(String instance) {
        if (instance == null
                || !instance.matches("[a-zA-Z0-9_-]+")) {
            throw new IllegalArgumentException(
                    "Instance name may contain only letters, numbers, "
                            + "underscores, and hyphens.");
        }
    }
}