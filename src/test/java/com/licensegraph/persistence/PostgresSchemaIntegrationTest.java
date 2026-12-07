package com.licensegraph.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI-assisted: External integration test of every module's tables against a real PostgreSQL
 * database (Module B, task B15).
 *
 * <p><b>Integrates with:</b> PostgreSQL through the {@code postgres} profile (JDBC driver,
 * Hibernate {@code ddl-auto: update}) and the tables built from every module's entities:
 * {@code license_policies} (A), {@code assets} (B), {@code derivation_edge} and
 * {@code derivation_edge_conflict} (C), {@code impact_analysis} (C, Operation 5),
 * {@code decision_audit} (D) and {@code api_clients} (E).
 *
 * <p>Rows are written with plain SQL so the database constraints are tested on their own, not
 * the services' checks in front of them. Each test runs in a transaction that is rolled back, and
 * uses a fresh client id, so it leaves nothing behind in a shared database.
 *
 * <p>Runs only when {@code DB_URL} is set: in CI, against the PostgreSQL service container;
 * locally, see the README's Database section.
 */
@SpringBootTest
@ActiveProfiles("postgres")
@EnabledIfEnvironmentVariable(named = "DB_URL", matches = ".+")
@Transactional
class PostgresSchemaIntegrationTest {

    private static final Timestamp NOW = Timestamp.from(Instant.now());

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Environment environment;

    private String client;

    @BeforeEach
    void freshClient() {
        client = "pg-it-" + UUID.randomUUID().toString().substring(0, 8);
    }

    // ---- postgres profile settings ----

    @Test
    void postgresProfileConnectsToPostgresAndKeepsData() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
        }
        assertThat(environment.getActiveProfiles()).containsExactly("postgres");
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:postgresql:");
        // update keeps existing rows at startup; create-drop would wipe the demo data.
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("update");
        assertThat(environment.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
    }

    @Test
    void postgresProfileTakesCredentialsFromTheEnvironmentOnly() throws IOException {
        String profile = new ClassPathResource("application-postgres.yml")
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(profile).contains("${DB_URL}", "${DB_USER}", "${DB_PASSWORD}");
        assertThat(profile).doesNotContain("jdbc:postgresql://");
    }

    // ---- tables and constraints ----

    @Test
    void everyModuleTableExists() {
        List<String> tables = jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema = 'public'",
                String.class);

        assertThat(tables).contains("license_policies", "assets", "derivation_edge",
                "derivation_edge_conflict", "impact_analysis", "decision_audit", "api_clients");
    }

    @Test
    void uniqueConstraintsCoverTheDocumentedColumns() {
        Map<String, String> columnsByConstraint = new HashMap<>();
        jdbc.query("""
                select c.conname, string_agg(a.attname, ',' order by k.ord) as cols
                from pg_constraint c
                cross join lateral unnest(c.conkey) with ordinality as k(attnum, ord)
                join pg_attribute a on a.attrelid = c.conrelid and a.attnum = k.attnum
                where c.contype = 'u' and c.connamespace = 'public'::regnamespace
                group by c.conname
                """, row -> {
                    columnsByConstraint.put(row.getString("conname"), row.getString("cols"));
                });

        assertThat(columnsByConstraint)
                .containsEntry("uk_policy_client_policy_version", "client_id,policy_id,version")
                .containsEntry("uk_assets_client_asset_version", "client_id,asset_id,version")
                .containsEntry("uk_derivation_edge", "client_id,input_asset_id,input_version,"
                        + "output_asset_id,output_version,relation")
                .containsEntry("uk_api_clients_key_hash", "key_hash");
    }

    @Test
    void policyVersionIsUniquePerClient() {
        String insert = "insert into license_policies (client_id, policy_id, version,"
                + " commercial_use, redistribution, derivatives, ai_training,"
                + " attribution_required, share_alike)"
                + " values (?, 'license-A', 1, false, true, true, true, true, false)";
        jdbc.update(insert, client);
        jdbc.update(insert, client + "-other");

        assertThatThrownBy(() -> jdbc.update(insert, client))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_policy_client_policy_version");
    }

    @Test
    void assetVersionIsUniquePerClient() {
        String insert = "insert into assets (client_id, asset_id, version, type, policy_id,"
                + " policy_version, created_at) values (?, 'dataset-A', 1, 'DATASET',"
                + " 'license-A', 1, ?)";
        jdbc.update(insert, client, NOW);
        jdbc.update(insert, client + "-other", NOW);

        assertThatThrownBy(() -> jdbc.update(insert, client, NOW))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_assets_client_asset_version");
    }

    @Test
    void assetTypeIsLimitedToTheFourKnownTypes() {
        assertThatThrownBy(() -> jdbc.update("insert into assets (client_id, asset_id, version,"
                + " type, policy_id, policy_version, created_at) values (?, 'sheet-A', 1,"
                + " 'SPREADSHEET', 'license-A', 1, ?)", client, NOW))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("assets_type_check");
    }

    @Test
    void derivationEdgeIsUniquePerClientAndRelation() {
        String insert = "insert into derivation_edge (client_id, input_asset_id, input_version,"
                + " output_asset_id, output_version, relation, created_at)"
                + " values (?, 'dataset-A', 1, 'model-B', 1, ?, ?)";
        jdbc.update(insert, client, "TRAINED_ON", NOW);
        // Same assets with another relation is a different edge.
        jdbc.update(insert, client, "DERIVED_FROM", NOW);

        assertThatThrownBy(() -> jdbc.update(insert, client, "TRAINED_ON", NOW))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_derivation_edge");
    }

    @Test
    void edgeRelationIsLimitedToTheFiveKnownRelations() {
        assertThatThrownBy(() -> jdbc.update("insert into derivation_edge (client_id,"
                + " input_asset_id, input_version, output_asset_id, output_version, relation,"
                + " created_at) values (?, 'dataset-A', 1, 'model-B', 1, 'COPIED_FROM', ?)",
                client, NOW))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("derivation_edge_relation_check");
    }

    @Test
    void edgeConflictMustBelongToStoredEdge() {
        assertThatThrownBy(() -> jdbc.update("insert into derivation_edge_conflict (edge_id,"
                + " source_asset_id, source_version, policy_id, policy_version, conflict_field)"
                + " values (-1, 'dataset-A', 1, 'license-A', 1, 'derivatives')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void decisionIdIsUnique() {
        String insert = "insert into decision_audit (decision_id, client_id, asset_id,"
                + " asset_version, evaluated_at, result_json) values (?, ?, 'model-C', 1, ?, '{}')";
        String decisionId = UUID.randomUUID().toString();
        jdbc.update(insert, decisionId, client, NOW);

        assertThatThrownBy(() -> jdbc.update(insert, decisionId, client, NOW))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void impactAnalysisIdIsUniqueAndLookedUpByClient() {
        String insert = "insert into impact_analysis (impact_id, client_id, created_at,"
                + " result_json) values (?, ?, ?, '{}')";
        String impactId = UUID.randomUUID().toString();
        jdbc.update(insert, impactId, client, NOW);
        // GET /api/impact-analyses/{impactId} filters by client and id through this index.
        assertThat(jdbc.queryForObject("select indexdef from pg_indexes"
                + " where indexname = 'ix_impact_by_client'", String.class))
                .contains("client_id", "impact_id");

        // The id is the primary key, so a second client cannot reuse it either. This is last:
        // PostgreSQL rejects every later statement in a transaction after a failed one.
        assertThatThrownBy(() -> jdbc.update(insert, impactId, client + "-other", NOW))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void impactAnalysisNeedsClient() {
        assertThatThrownBy(() -> jdbc.update("insert into impact_analysis (impact_id,"
                + " client_id, created_at, result_json) values (?, null, ?, '{}')",
                UUID.randomUUID().toString(), NOW))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void impactAnalysisNeedsResult() {
        assertThatThrownBy(() -> jdbc.update("insert into impact_analysis (impact_id,"
                + " client_id, created_at, result_json) values (?, ?, ?, null)",
                UUID.randomUUID().toString(), client, NOW))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void apiKeyHashBelongsToOneClientOnly() {
        String insert = "insert into api_clients (client_id, key_hash, created_at) "
                + "values (?, ?, ?)";
        String hash = "%064d".formatted(Math.abs(client.hashCode()));
        jdbc.update(insert, UUID.randomUUID().toString(), hash, NOW);

        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID().toString(), hash, NOW))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_api_clients_key_hash");
    }
}
