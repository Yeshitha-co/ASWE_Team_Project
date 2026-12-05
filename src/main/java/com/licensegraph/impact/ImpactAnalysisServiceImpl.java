package com.licensegraph.impact;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.licensegraph.asset.AssetLookup;
import com.licensegraph.asset.AssetView;
import com.licensegraph.common.AssetRef;
import com.licensegraph.common.Decision;
import com.licensegraph.common.LineageEdge;
import com.licensegraph.common.PolicyRef;
import com.licensegraph.common.exception.ErrorCode;
import com.licensegraph.common.exception.NotFoundException;
import com.licensegraph.common.exception.UnprocessableEntityException;
import com.licensegraph.decision.DecisionAuditStore;
import com.licensegraph.decision.UseDecisionRecord;
import com.licensegraph.decision.UseDecisionResult;
import com.licensegraph.decision.UseDecisionService;
import com.licensegraph.lineage.LineageQueryService;
import com.licensegraph.policy.PolicyLookup;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI-assisted: Operation 5, impact analysis (C10 to C14).
 *
 * <p>Steps: validate the request, find the assets where the change starts, walk downstream to
 * every affected asset, check the stored decisions of those assets, then store the result.
 * Stored decisions are only read, never changed.
 */
@Service
public class ImpactAnalysisServiceImpl implements ImpactAnalysisService {


    /** Orders assets by id, then version, so walks and results are always in the same order. */
    private static final Comparator<AssetRef> BY_ID =
            Comparator.comparing(AssetRef::assetId).thenComparingInt(AssetRef::version);
    private final AssetLookup assets;
    private final PolicyLookup policies;
    private final LineageQueryService lineage;
    private final DecisionAuditStore decisions;
    private final UseDecisionService useDecisions;
    private final ImpactAnalysisRepository repository;
    private final ObjectMapper objectMapper;

    /** Wires the lookups from Modules A, B, C and D, the impact store and JSON mapping. */
    public ImpactAnalysisServiceImpl(AssetLookup assets, PolicyLookup policies,
                                     LineageQueryService lineage, DecisionAuditStore decisions,
                                     UseDecisionService useDecisions,
                                     ImpactAnalysisRepository repository,
                                     ObjectMapper objectMapper) {
        this.assets = assets;
        this.policies = policies;
        this.lineage = lineage;
        this.decisions = decisions;
        this.useDecisions = useDecisions;
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public ImpactResult analyze(String clientId, ImpactRequest request) {
        ImpactRequestValidator.validate(request);
        List<AssetRef> sources = resolveSources(clientId, request);
        List<AffectedAsset> affected = findAffected(clientId, sources);
        List<ChangedDecision> changed = findChangedDecisions(clientId, request, affected);

        ImpactResult result = new ImpactResult(UUID.randomUUID().toString(), request,
                Instant.now(), affected.size(), affected, changed);
        repository.save(new ImpactAnalysisEntity(
                result.impactId(), clientId, result.createdAt(), toJson(result)));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ImpactResult> findById(String clientId, String impactId) {
        return repository.findByImpactIdAndClientId(impactId, clientId)
                .map(entity -> fromJson(entity.getResultJson()));
    }

    /**
     * Finds where the change starts (C11). An asset target is the asset itself; a policy target
     * is every asset on the previous policy version, sorted by id so results are stable.
     */
    private List<AssetRef> resolveSources(String clientId, ImpactRequest request) {
        if (request.targetType() == TargetType.ASSET) {
            AssetRef asset = new AssetRef(request.targetId(), request.previousVersion());
            if (assets.findAsset(clientId, asset).isEmpty()) {
                throw new NotFoundException(ErrorCode.ASSET_NOT_FOUND, "Asset not found: " + asset);
            }
            return List.of(asset);
        }

        PolicyRef previous = new PolicyRef(request.targetId(), request.previousVersion());
        if (policies.findPolicy(clientId, previous).isEmpty()) {
            throw new NotFoundException(
                    ErrorCode.POLICY_NOT_FOUND, "Policy not found: " + previous);
        }
        PolicyRef current = new PolicyRef(request.targetId(), request.currentVersion());
        if (policies.findPolicy(clientId, current).isEmpty()) {
            throw UnprocessableEntityException.unknownPolicy(current.toString());
        }
        return assets.findAssetsByPolicy(clientId, previous).stream()
                .map(AssetView::ref)
                .sorted(BY_ID)
                .toList();
    }

    /**
     * Walks downstream from every source at once (C12). Breadth-first search finds each asset
     * by its shortest path; children are visited in id order so ties are broken by asset name.
     * Sources count as affected, with a path of just themselves.
     */
    private List<AffectedAsset> findAffected(String clientId, List<AssetRef> sources) {
        Map<AssetRef, List<AssetRef>> children = new HashMap<>();
        for (AssetRef source : sources) {
            for (LineageEdge edge : lineage.findDescendants(clientId, source).edges()) {
                children.computeIfAbsent(edge.input(), key -> new ArrayList<>())
                        .add(edge.output());
            }
        }

        Map<AssetRef, AssetRef> parent = new LinkedHashMap<>();
        Deque<AssetRef> queue = new ArrayDeque<>();
        for (AssetRef source : sources) {
            if (parent.putIfAbsent(source, source) == null) {
                queue.add(source);
            }
        }
        while (!queue.isEmpty()) {
            AssetRef current = queue.poll();
            List<AssetRef> next = children.getOrDefault(current, List.of()).stream()
                    .sorted(BY_ID)
                    .toList();
            for (AssetRef child : next) {
                if (parent.putIfAbsent(child, current) == null) {
                    queue.add(child);
                }
            }
        }

        List<AffectedAsset> affected = new ArrayList<>();
        for (AssetRef asset : parent.keySet()) {
            affected.add(new AffectedAsset(asset, pathToSource(asset, parent)));
        }
        return affected;
    }

    /** Follows the parent links from an asset back to the source it was reached from. */
    private static List<AssetRef> pathToSource(AssetRef asset, Map<AssetRef, AssetRef> parent) {
        List<AssetRef> path = new ArrayList<>();
        AssetRef step = asset;
        path.add(step);
        while (!parent.get(step).equals(step)) {
            step = parent.get(step);
            path.add(step);
        }
        return path;
    }

    /**
     * Checks the stored decisions of every affected asset (C13). Only decisions whose result
     * would change are listed. Stored decisions are read, never modified.
     */
    private List<ChangedDecision> findChangedDecisions(String clientId, ImpactRequest request,
                                                       List<AffectedAsset> affected) {
        List<ChangedDecision> changed = new ArrayList<>();
        for (AffectedAsset item : affected) {
            for (UseDecisionRecord stored : decisions.findByTarget(clientId, item.asset())) {
                UseDecisionResult old = stored.result();
                ImpactOutcome outcome = outcomeAfterChange(clientId, request, old);
                if (outcome != toOutcome(old.decision())) {
                    changed.add(new ChangedDecision(stored.decisionId(), old.target(),
                            old.use(), old.decision(), outcome));
                }
            }
        }
        return changed;
    }

    /** What a stored decision would be after the change. */
    private ImpactOutcome outcomeAfterChange(String clientId, ImpactRequest request,
                                             UseDecisionResult old) {
        if (request.changeType() == ChangeType.ASSET_WITHDRAWN) {
            return ImpactOutcome.NO_LONGER_VALID;
        }
        PolicyRef previous = new PolicyRef(request.targetId(), request.previousVersion());
        PolicyRef current = new PolicyRef(request.targetId(), request.currentVersion());
        UseDecisionResult rerun = useDecisions.evaluateWithReplacements(
                clientId, old.target(), old.use(), Map.of(previous, current));
        return toOutcome(rerun.decision());
    }

    private static ImpactOutcome toOutcome(Decision decision) {
        return decision == Decision.ALLOW ? ImpactOutcome.ALLOW : ImpactOutcome.DENY;
    }

    private String toJson(ImpactResult result) {
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not store impact analysis", ex);
        }
    }

    private ImpactResult fromJson(String json) {
        try {
            return objectMapper.readValue(json, ImpactResult.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read stored impact analysis", ex);
        }
    }
}