
package com.licensegraph.decision;

import com.licensegraph.common.AssetRef;
import com.licensegraph.common.Obligation;
import java.util.List;

/**
 * Represents one obligation and all lineage paths that introduce it.
 *
 * <p>AI-assisted: T4 attribution path reporting model.
 *
 * @param obligation deduplicated license obligation
 * @param paths paths from the report target to the obligation source
 */
public record AttributionWithPaths(
        Obligation obligation,
        List<List<AssetRef>> paths) {
}
