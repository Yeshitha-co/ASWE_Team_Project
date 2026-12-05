package com.licensegraph.impact;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.licensegraph.common.json.EnumJson;

/**
 * AI-assisted: How the impact target changed (C10). JSON values: {@code asset-withdrawn},
 * {@code policy-replaced}. An asset target pairs with asset-withdrawn and a policy target
 * pairs with policy-replaced.
 */
public enum ChangeType {
    ASSET_WITHDRAWN,
    POLICY_REPLACED;

    /** Writes the value as lowercase kebab-case JSON. */
    @JsonValue
    public String toJson() {
        return EnumJson.toKebab(this);
    }

    /** Reads a kebab-case JSON value; unknown values are rejected. */
    @JsonCreator
    public static ChangeType fromJson(String value) {
        return EnumJson.fromKebab(ChangeType.class, value);
    }
}