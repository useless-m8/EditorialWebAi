package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.RawArticleRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AuthorHistoryCalculatorTest {

    private AuthorHistoryCalculator calculator;

    @BeforeEach
    void setUp() {
        PipelineConfig config = new PipelineConfig();
        config.getAuthorHistory().setDefaultNewAuthorApprovalRate(0.5);
        config.getAuthorHistory().setMinDecidedArticles(1);
        calculator = new AuthorHistoryCalculator(config);
    }

    @Test
    void calculatesHistoryStrictlyBeforeArticleCreatedAtWithoutFutureLeakage() {
        Instant t0 = Instant.parse("2026-11-01T10:00:00Z");

        // Статья 1: опубликована в T+2d
        RawArticleRow a1 = article(1L, 100L, "PUBLISHED", t0, t0.plus(2, ChronoUnit.DAYS));
        // Статья 2: создана в T+1d (до решения по статье 1!) -> автор ещё новый!
        RawArticleRow a2 = article(2L, 100L, "REJECTED", t0.plus(1, ChronoUnit.DAYS), t0.plus(3, ChronoUnit.DAYS));
        // Статья 3: создана в T+4d -> до неё уже решены и a1 (PUBLISHED), и a2 (REJECTED) => 1/2 = 0.5
        RawArticleRow a3 = article(3L, 100L, "PUBLISHED", t0.plus(4, ChronoUnit.DAYS), t0.plus(5, ChronoUnit.DAYS));
        // Статья 4 (черновик): создана в T+6d -> учитывает a1 (PUB), a2 (REJ), a3 (PUB) => 2/3
        RawArticleRow a4 = article(4L, 100L, "DRAFT", t0.plus(6, ChronoUnit.DAYS), null);
        // Статья 5: создана в T+10d -> черновик a4 не учитывается в истории => по-прежнему 2/3
        RawArticleRow a5 = article(5L, 100L, "PENDING_REVIEW", t0.plus(10, ChronoUnit.DAYS), null);

        Map<Long, AuthorHistoryCalculator.AuthorStats> result = calculator.calculate(List.of(a1, a2, a3, a4, a5));

        assertThat(result.get(1L).newAuthor()).isTrue();
        assertThat(result.get(1L).authorApprovalRate()).isCloseTo(0.5, within(1e-6));

        // На момент создания a2 (T+1d) решение по a1 (T+2d) ещё не было принято!
        assertThat(result.get(2L).newAuthor()).isTrue();
        assertThat(result.get(2L).authorApprovalRate()).isCloseTo(0.5, within(1e-6));

        assertThat(result.get(3L).newAuthor()).isFalse();
        assertThat(result.get(3L).authorApprovalRate()).isCloseTo(0.5, within(1e-6));

        assertThat(result.get(4L).newAuthor()).isFalse();
        assertThat(result.get(4L).authorApprovalRate()).isCloseTo(2.0 / 3.0, within(1e-6));

        assertThat(result.get(5L).newAuthor()).isFalse();
        assertThat(result.get(5L).authorApprovalRate()).isCloseTo(2.0 / 3.0, within(1e-6));
    }

    @Test
    void excludesDecisionWithExactSameTimestampAsCreatedAt() {
        Instant t0 = Instant.parse("2026-11-10T12:00:00Z");

        RawArticleRow pastSameSecond = article(10L, 200L, "PUBLISHED", t0.minus(1, ChronoUnit.HOURS), t0);
        RawArticleRow current = article(11L, 200L, "PENDING_REVIEW", t0, null);

        Map<Long, AuthorHistoryCalculator.AuthorStats> result = calculator.calculate(List.of(pastSameSecond, current));

        assertThat(result.get(11L).newAuthor()).isTrue();
        assertThat(result.get(11L).authorApprovalRate()).isCloseTo(0.5, within(1e-6));
    }

    private RawArticleRow article(long id, long authorId, String status, Instant createdAt, Instant moderatedAt) {
        return RawArticleRow.builder()
                .id(id)
                .authorAccountId(authorId)
                .title("Title " + id)
                .content("Content " + id)
                .status(status)
                .createdAt(createdAt)
                .updatedAt(createdAt)
                .moderatedAt(moderatedAt)
                .build();
    }
}