package com.licensegraph.asset;

import static org.assertj.core.api.Assertions.assertThat;

import com.licensegraph.common.AssetRef;
import com.licensegraph.common.AssetType;
import com.licensegraph.common.PolicyRef;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

/**
 * AI-assisted: Tests for {@link JpaAssetLookup} against in-memory H2 (Module B, tasks B5 and B18).
 *
 * <p>Module C's impact analysis calls {@code findAssetsByPolicy} to find every asset on a replaced
 * policy version, so the empty, many-assets and other-client cases below are part of its contract.
 */
@DataJpaTest
@Import(JpaAssetLookup.class)
class JpaAssetLookupTest {

    private static final AssetRef DATASET_A_V1 = new AssetRef("dataset-A", 1);
    private static final PolicyRef LICENSE_A_V1 = new PolicyRef("license-A", 1);

    @Autowired
    private AssetRepository repository;

    @Autowired
    private AssetLookup lookup;

    @Test
    void findsOwnAssetAsView() {
        repository.saveAndFlush(
                new Asset("client-1", DATASET_A_V1, AssetType.DATASET, LICENSE_A_V1, null));

        assertThat(lookup.findAsset("client-1", DATASET_A_V1))
                .contains(new AssetView(DATASET_A_V1, AssetType.DATASET, LICENSE_A_V1));
    }

    @Test
    void missingAssetOrVersionIsEmpty() {
        repository.saveAndFlush(
                new Asset("client-1", DATASET_A_V1, AssetType.DATASET, LICENSE_A_V1, null));

        assertThat(lookup.findAsset("client-1", new AssetRef("dataset-A", 2))).isEmpty();
        assertThat(lookup.findAsset("client-1", new AssetRef("model-B", 1))).isEmpty();
    }

    @Test
    void anotherClientsAssetIsEmpty() {
        repository.saveAndFlush(
                new Asset("client-1", DATASET_A_V1, AssetType.DATASET, LICENSE_A_V1, null));

        assertThat(lookup.findAsset("client-2", DATASET_A_V1)).isEmpty();
    }

    @Test
    void findsAssetsByExactPolicyVersionForCallerOnlyInOrder() {
        AssetRef modelB = new AssetRef("model-B", 1);
        AssetRef datasetAv2 = new AssetRef("dataset-A", 2);
        repository.saveAndFlush(new Asset("client-1", modelB, AssetType.MODEL, LICENSE_A_V1, null));
        repository.saveAndFlush(
                new Asset("client-1", datasetAv2, AssetType.DATASET, LICENSE_A_V1, null));
        repository.saveAndFlush(
                new Asset("client-1", DATASET_A_V1, AssetType.DATASET, LICENSE_A_V1, null));
        repository.saveAndFlush(new Asset("client-1", new AssetRef("code-D", 1), AssetType.CODE,
                new PolicyRef("license-A", 2), null));
        repository.saveAndFlush(
                new Asset("client-2", DATASET_A_V1, AssetType.DATASET, LICENSE_A_V1, null));

        assertThat(lookup.findAssetsByPolicy("client-1", LICENSE_A_V1))
                .extracting(AssetView::ref)
                .containsExactly(DATASET_A_V1, datasetAv2, modelB);
    }

    @Test
    void findAssetsByPolicyWithNoAssetsAtAllIsEmpty() {
        assertThat(lookup.findAssetsByPolicy("client-1", LICENSE_A_V1)).isEmpty();
    }

    @Test
    void findAssetsByPolicyWithOnlyOtherPolicyVersionsIsEmpty() {
        repository.saveAndFlush(new Asset("client-1", DATASET_A_V1, AssetType.DATASET,
                new PolicyRef("license-A", 2), null));
        repository.saveAndFlush(new Asset("client-1", new AssetRef("model-B", 1), AssetType.MODEL,
                new PolicyRef("license-B", 1), null));

        assertThat(lookup.findAssetsByPolicy("client-1", LICENSE_A_V1)).isEmpty();
    }

    @Test
    void findAssetsByPolicyIgnoresAnotherClientsAssets() {
        repository.saveAndFlush(
                new Asset("client-2", DATASET_A_V1, AssetType.DATASET, LICENSE_A_V1, null));
        repository.saveAndFlush(new Asset("client-2", new AssetRef("model-B", 1), AssetType.MODEL,
                LICENSE_A_V1, null));

        assertThat(lookup.findAssetsByPolicy("client-1", LICENSE_A_V1)).isEmpty();
        assertThat(lookup.findAssetsByPolicy("client-2", LICENSE_A_V1)).hasSize(2);
    }

    @Test
    void findAssetsByPolicyReturnsManyAssetsSortedByIdThenNumericVersion() {
        // 40 assets on license-A:v1: model-00..model-19, each at versions 1 and 10. Versions are
        // compared as numbers, so v10 comes after v1, not between v1 and v2 as text would sort.
        List<AssetRef> expected = IntStream.range(0, 20)
                .mapToObj(i -> String.format("model-%02d", i))
                .flatMap(id -> List.of(new AssetRef(id, 1), new AssetRef(id, 10)).stream())
                .toList();
        for (int i = expected.size() - 1; i >= 0; i--) {
            repository.save(new Asset("client-1", expected.get(i), AssetType.MODEL,
                    LICENSE_A_V1, null));
        }
        repository.saveAndFlush(new Asset("client-1", new AssetRef("model-99", 1), AssetType.MODEL,
                new PolicyRef("license-A", 2), null));

        List<AssetView> found = lookup.findAssetsByPolicy("client-1", LICENSE_A_V1);

        assertThat(found).hasSize(40)
                .extracting(AssetView::ref)
                .containsExactlyElementsOf(expected);
        assertThat(found).allSatisfy(view -> assertThat(view.policy()).isEqualTo(LICENSE_A_V1));
    }
}
