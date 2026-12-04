package com.licensegraph.impact;

import com.licensegraph.common.AssetRef;
import java.util.List;

/**
 * AI-assisted: One asset affected by the change, with one path back to the changed source
 * (C12). The path starts at this asset and ends at the source, the same direction as
 * blocking paths: [model-C:v1, model-B:v1, dataset-A:v1].
 *
 * @param asset the affected asset version
 * @param path shortest path from this asset back to the changed source
 */
public record AffectedAsset(AssetRef asset, List<AssetRef> path) {

    /** Keeps an unmodifiable copy of the path. */
    public AffectedAsset {
        path = List.copyOf(path);
    }
}