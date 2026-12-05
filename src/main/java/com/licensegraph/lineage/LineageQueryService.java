package com.licensegraph.lineage;

import com.licensegraph.asset.PolicyConflict;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.LineageGraph;
import com.licensegraph.common.exception.NotFoundException;
import java.util.List;
import java.util.Set;

/**
 * Ancestry and descendant queries over the derivation graph (Section 10, Module C).
 *
 * <p>Implemented by Module C. Used by D. Missing targets throw {@link NotFoundException}.
 * {@code findConflicts} feeds the unresolved conflicts in D's compliance report (T4).
 */
public interface LineageQueryService {

    LineageGraph findAncestors(String clientId, AssetRef target);

    LineageGraph findDescendants(String clientId, AssetRef source);


    /**
     * AI-assisted: Conflicts stored on the edges that lead into any of the given assets (T4,
     * C16). Each conflict appears once. Assets are not checked here; the caller has already
     * resolved them.
     *
     * @param clientId the calling client
     * @param assets the assets whose incoming edges are read, for example a report target
     *               and its ancestors
     * @return stored conflicts, without duplicates
     */
    List<PolicyConflict> findConflicts(String clientId, Set<AssetRef> assets);
}
