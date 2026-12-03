package com.licensegraph.impact;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.licensegraph.common.json.EnumJson;

/**
 * AI-assisted: What an impact analysis starts from (C10). JSON values: {@code asset},
 * {@code policy}.
 */
public enum TargetType {
    ASSET,
    POLICY;

    /** Writes the value as lowercase kebab-case JSON. */
    @JsonValue
    public String toJson() {
        return EnumJson.toKebab(this);
    }

    /** Reads a kebab-case JSON value; unknown values are rejected. */
    @JsonCreator
    public static TargetType fromJson(String value) {
        return EnumJson.fromKebab(TargetType.class, value);
    }
}