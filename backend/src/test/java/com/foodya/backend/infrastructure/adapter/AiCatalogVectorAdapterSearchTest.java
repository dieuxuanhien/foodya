package com.foodya.backend.infrastructure.adapter;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.foodya.backend.application.dto.AiCatalogSearchQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The vector adapter owns filtering in SQL. These tests pin the contract that the search
 * query's every filter is applied in the generated SQL BEFORE ordering by vector distance,
 * and that the in-memory cosine fallback is a logged, degraded path — never silent.
 */
class AiCatalogVectorAdapterSearchTest {

    private JdbcTemplate jdbcTemplate;
    private AiCatalogVectorAdapter adapter;

    private final Logger adapterLogger =
            (Logger) LoggerFactory.getLogger(AiCatalogVectorAdapter.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        adapter = new AiCatalogVectorAdapter(jdbcTemplate);
        // isReady() and hasVectorColumn() both count rows from information_schema.
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class), any(Object[].class))).thenReturn(1);
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class))).thenReturn(1);
        logs.start();
        adapterLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        adapterLogger.detachAppender(logs);
    }

    @Test
    void searchAppliesEveryFilterInSqlBeforeOrderingByDistance() {
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class))).thenReturn(1);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        adapter.search(AiCatalogSearchQuery.active(
                List.of(0.1, 0.2),
                40,
                Set.of("8928308280fffff"),
                new BigDecimal("80000"),
                new BigDecimal("4.5"),
                Set.of("vietnamese"),
                Set.of("peanut")));

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), any(RowMapper.class), any(Object[].class));
        String sql = sqlCaptor.getValue().toLowerCase();

        int orderBy = sql.indexOf("order by");
        assertThat(orderBy).isPositive();

        // availability and active state, on both the item and its restaurant
        assertThat(sql).contains("mi.is_active").contains("mi.is_available");
        assertThat(sql.indexOf("mi.is_active")).isLessThan(orderBy);
        // restaurant approval and active state
        assertThat(sql).contains("r.status");
        assertThat(sql.indexOf("r.status")).isLessThan(orderBy);
        // delivery radius by H3 cell membership
        assertThat(sql).contains("h3_index_res9");
        assertThat(sql.indexOf("h3_index_res9")).isLessThan(orderBy);
        // price ceiling
        assertThat(sql).contains("price").contains("<=");
        assertThat(sql.indexOf("price")).isLessThan(orderBy);
        // rating floor
        assertThat(sql).contains("avg_rating").contains(">=");
        assertThat(sql.indexOf("avg_rating")).isLessThan(orderBy);
        // cuisine membership
        assertThat(sql).contains("cuisine_type");
        assertThat(sql.indexOf("cuisine_type")).isLessThan(orderBy);
        // allergen exclusion via the metadata JSON
        assertThat(sql).contains("allergens");
        assertThat(sql.indexOf("allergens")).isLessThan(orderBy);
        // distance ordering comes last
        assertThat(sql.substring(orderBy)).contains("embedding <=>");
        assertThat(sql).contains("limit");
    }

    @Test
    void searchBindsEveryFilterParameter() {
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class))).thenReturn(1);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        adapter.search(AiCatalogSearchQuery.active(
                List.of(0.1),
                20,
                Set.of("cell-a", "cell-b"),
                new BigDecimal("50000"),
                new BigDecimal("4.0"),
                Set.of("vietnamese"),
                Set.of("peanut")));

        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).query(anyString(), any(RowMapper.class), argsCaptor.capture());
        Object[] args = argsCaptor.getValue();
        assertThat(args).contains("cell-a", "cell-b", new BigDecimal("50000"),
                new BigDecimal("4.0"), "vietnamese", "peanut", 20);
    }

    @Test
    void allergenExclusionTreatsUnknownOrEmptyAllergenDataAsUnsafeInSql() {
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class))).thenReturn(1);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        adapter.search(AiCatalogSearchQuery.active(
                List.of(0.1), 20, Set.of(), null, null, Set.of(), Set.of("peanut")));

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), any(RowMapper.class), any(Object[].class));
        String sql = sqlCaptor.getValue().toLowerCase();

        // A positive allergen list is required, a non-empty list is required, and the explicit
        // 'unknown' marker excludes the item — unknown is never safe.
        assertThat(sql).contains("jsonb_typeof");
        assertThat(sql).contains("jsonb_array_length");
        assertThat(sql).contains("> 0");
        assertThat(sql).contains("'unknown'");
    }

    @Test
    void searchSkipsTheQueryWhenTheEmbeddingIsMissing() {
        assertThat(adapter.search(AiCatalogSearchQuery.active(
                List.of(), 20, Set.of(), null, null, Set.of(), Set.of()))).isEmpty();
        assertThat(adapter.search(AiCatalogSearchQuery.active(
                null, 20, Set.of(), null, null, Set.of(), Set.of()))).isEmpty();
    }

    @Test
    void searchLogsAndReturnsEmptyWhenTheVectorQueryFails() {
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class))).thenReturn(1);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenThrow(new DataAccessResourceFailureException("pgvector gone"));

        List<com.foodya.backend.application.dto.AiCatalogVectorHit> hits = adapter.search(
                AiCatalogSearchQuery.active(List.of(0.1), 20, Set.of(), null, null, Set.of(), Set.of()));

        assertThat(hits).isEmpty();
        assertThat(logs.list)
                .anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getFormattedMessage().toLowerCase()).contains("fallback");
                });
    }

    @Test
    void searchWarnsWhenTheVectorColumnIsAbsentAndFallsBackExplicitly() {
        // isReady() sees the table, hasVectorColumn() does not see the embedding column.
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class))).thenReturn(0);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        adapter.search(AiCatalogSearchQuery.active(
                List.of(0.1), 20, Set.of(), null, null, Set.of(), Set.of()));

        assertThat(logs.list)
                .anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getFormattedMessage().toLowerCase()).contains("embedding");
                });
    }

    @Test
    void searchReturnsHitsWithoutFilteringAnythingInJava() {
        when(jdbcTemplate.queryForObject(anyString(), any(Class.class))).thenReturn(1);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(invocation -> {
                    RowMapper<?> mapper = invocation.getArgument(1);
                    java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
                    when(rs.getString("menu_item_id"))
                            .thenReturn("11111111-1111-1111-1111-111111111111");
                    when(rs.getString("restaurant_id"))
                            .thenReturn("22222222-2222-2222-2222-222222222222");
                    when(rs.getString("chunk_text")).thenReturn("chunk");
                    when(rs.getDouble("similarity")).thenReturn(0.9);
                    return List.of(mapper.mapRow(rs, 0));
                });

        var hits = adapter.search(AiCatalogSearchQuery.active(
                List.of(0.1), 20, Set.of(), null, null, Set.of(), Set.of()));

        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).similarity()).isEqualTo(0.9);
    }
}
