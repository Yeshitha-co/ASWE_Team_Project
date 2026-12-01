package edu.columbia.licensegraph.client;

import java.util.LinkedHashMap;
import java.util.Map;

public class CommandLineParser {

    public Map<String, String> parseOptions(String[] args, int startIndex) {
        Map<String, String> options = new LinkedHashMap<>();

        int i = startIndex;

        while (i < args.length) {
            String key = args[i];

            if (!key.startsWith("--")) {
                if (options.containsKey("manifest")) {
                    throw new IllegalArgumentException(
                            "Only one manifest path may be provided.");
                }

                options.put("manifest", key);
                i++;
                continue;
            }

            if (i + 1 >= args.length || args[i + 1].startsWith("--")) {
                throw new IllegalArgumentException(
                        "Missing value for option: " + key);
            }

            if (options.containsKey(key)) {
                throw new IllegalArgumentException(
                        "Duplicate option: " + key);
            }

            options.put(key, args[i + 1]);
            i += 2;
        }

        return options;
    }
}