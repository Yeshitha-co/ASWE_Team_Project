package com.licensegraph.impact;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.licensegraph.common.json.EnumJson;

/**
 * AI-assisted: What a stored decision would be after the change (C13). JSON values:
 * {@code allow}, {@code deny}, {@code no-longer-valid}.
 */
public enum ImpactOutcome {
    ALLOW,
    DENY,
    NO_LONGER_VALID;

    /** Writes the value as lowercase kebab-case JSON. */
    @JsonValue
    public String toJson() {
        return EnumJson.toKebab(this);
    }

    /** Reads a kebab-case JSON value; unknown values are rejected. */
    @JsonCreator
    public static ImpactOutcome fromJson(String value) {
        return EnumJson.fromKebab(ImpactOutcome.class, value);
    }
}