package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.RawArticleRow;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Service
@Profile("export")
@RequiredArgsConstructor
@Slf4j
public class PostgresExporter {

    private static final String EXPORT_SQL_TEMPLATE = """
            SELECT
                a.id,
                a.author_account_id,
                a.title,
                a.content,
                CAST(a.status AS TEXT) AS status,
                a.cover_object_key,
                a.created_at,
                a.updated_at,
                a.published_at,
                a.moderated_at,
                (
                    SELECT COUNT(*)
                    FROM article_images ai
                    WHERE ai.article_id = a.id
                ) AS images_count,
                (
                    SELECT COUNT(*)
                    FROM reactions r
                    WHERE r.article_id = a.id
                      AND a.published_at IS NOT NULL
                      AND CAST(r.reaction_type AS TEXT) IN (:positiveTypes)
                      AND r.<tsCol> >= a.published_at
                      AND r.<tsCol> <= a.published_at + make_interval(hours => :windowHours)
                      AND r.<tsCol> <= :snapshotTs
                ) AS positive_count,
                (
                    SELECT COUNT(*)
                    FROM reactions r
                    WHERE r.article_id = a.id
                      AND a.published_at IS NOT NULL
                      AND CAST(r.reaction_type AS TEXT) IN (:negativeTypes)
                      AND r.<tsCol> >= a.published_at
                      AND r.<tsCol> <= a.published_at + make_interval(hours => :windowHours)
                      AND r.<tsCol> <= :snapshotTs
                ) AS dislike_count,
                (
                    SELECT COUNT(*)
                    FROM comments c
                    WHERE c.article_id = a.id
                      AND c.is_deleted = FALSE
                      AND a.published_at IS NOT NULL
                      AND c.created_at >= a.published_at
                      AND c.created_at <= a.published_at + make_interval(hours => :windowHours)
                      AND c.created_at <= :snapshotTs
                ) AS comments_count
            FROM articles a
            WHERE a.created_at <= :snapshotTs
            ORDER BY a.created_at ASC, a.id ASC
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final PipelineConfig pipelineConfig;

    public List<RawArticleRow> exportArticles(Instant snapshotTs) {
        String tsCol = switch (pipelineConfig.getReactions().getTimestampField()) {
            case "created_at" -> "created_at";
            case "updated_at" -> "updated_at";
            default -> throw new IllegalStateException(
                    "Unsupported timestamp_field: " + pipelineConfig.getReactions().getTimestampField()
            );
        };

        String sql = EXPORT_SQL_TEMPLATE.replace("<tsCol>", tsCol);

        List<String> positiveTypes = pipelineConfig.getReactions().getPositive();
        List<String> negativeTypes = pipelineConfig.getReactions().getNegative();
        if (negativeTypes == null || negativeTypes.isEmpty()) {
            // Защита от невалидного SQL "IN ()", если список негативных реакций пуст
            negativeTypes = List.of("__NONE__");
        }

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("snapshotTs", Timestamp.from(snapshotTs))
                .addValue("windowHours", pipelineConfig.getEngagement().getObservationWindowHours())
                .addValue("positiveTypes", positiveTypes)
                .addValue("negativeTypes", negativeTypes);

        List<RawArticleRow> rows = jdbcTemplate.query(sql, params, this::mapRow);
        log.info("Exported {} raw articles from PostgreSQL at snapshotTs={}", rows.size(), snapshotTs);
        return rows;
    }

    private RawArticleRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        return RawArticleRow.builder()
                .id(rs.getLong("id"))
                .authorAccountId(rs.getLong("author_account_id"))
                .title(rs.getString("title"))
                .content(rs.getString("content"))
                .status(rs.getString("status"))
                .coverObjectKey(rs.getString("cover_object_key"))
                .imagesCount(rs.getInt("images_count"))
                .createdAt(toInstant(rs, "created_at"))
                .updatedAt(toInstant(rs, "updated_at"))
                .publishedAt(toInstant(rs, "published_at"))
                .moderatedAt(toInstant(rs, "moderated_at"))
                .positiveCount(rs.getLong("positive_count"))
                .dislikeCount(rs.getLong("dislike_count"))
                .commentsCount(rs.getLong("comments_count"))
                .build();
    }

    private Instant toInstant(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column);
        return ts != null ? ts.toInstant() : null;
    }
}