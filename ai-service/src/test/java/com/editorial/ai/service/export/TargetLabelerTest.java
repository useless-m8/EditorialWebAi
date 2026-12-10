package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.entity.RawArticleRow;
import com.editorial.ai.model.enums.EngagementLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TargetLabelerTest {

    private TargetLabeler targetLabeler;

    @BeforeEach
    void setUp() {
        PipelineConfig config = new PipelineConfig();
        config.getEngagement().setObservationWindowHours(168);
        config.getEngagement().getWeights().setW1Positive(1.0);
        config.getEngagement().getWeights().setW2Dislike(1.5);
        config.getEngagement().getWeights().setW3Comments(2.0);
        config.getEngagement().getThresholds().setMediumMin(5.0);
        config.getEngagement().getThresholds().setHighMin(25.0);
        config.getAuthorHistory().setDefaultNewAuthorApprovalRate(0.5);
        targetLabeler = new TargetLabeler(config);
    }

    @Test
    void labelsMaturePublishedArticleAndComputesScoreAndLevel() {
        Instant snapshot = Instant.parse("2026-12-09T12:00:00Z");
        Instant publishedAt = snapshot.minus(200, ChronoUnit.HOURS); // > 168h

        RawArticleRow row = RawArticleRow.builder()
                .id(1L)
                .authorAccountId(10L)
                .title("Valid Title")
                .content("Valid Content")
                .status("PUBLISHED")
                .coverObjectKey("cover.png")
                .imagesCount(2)
                .createdAt(publishedAt.minus(1, ChronoUnit.HOURS))
                .publishedAt(publishedAt)
                .positiveCount(10)
                .dislikeCount(2)
                .commentsCount(4)
                .build();

        // score = 1.0*10 - 1.5*2 + 2.0*4 = 10 - 3 + 8 = 15.0 -> MEDIUM
        DatasetSample sample = targetLabeler.toDatasetSample(
                row, new AuthorHistoryCalculator.AuthorStats(0.8, false), snapshot
        );

        assertThat(sample.getApprovalLabel()).isEqualTo(1);
        assertThat(sample.isHasApprovalTarget()).isTrue();
        assertThat(sample.isHasEngagementTarget()).isTrue();
        assertThat(sample.getEngagementScore()).isCloseTo(15.0, within(1e-6));
        assertThat(sample.getEngagementLevel()).isEqualTo(EngagementLevel.MEDIUM);
        assertThat(sample.isHasCover()).isTrue();
    }

    @Test
    void masksEngagementTargetForImmaturePublishedArticleWithoutSubstitutingLow() {
        Instant snapshot = Instant.parse("2026-12-09T12:00:00Z");
        Instant publishedAt = snapshot.minus(100, ChronoUnit.HOURS); // < 168h

        RawArticleRow row = RawArticleRow.builder()
                .id(2L)
                .authorAccountId(10L)
                .title("Fresh Article")
                .content("Content")
                .status("PUBLISHED")
                .createdAt(publishedAt.minus(1, ChronoUnit.HOURS))
                .publishedAt(publishedAt)
                .positiveCount(1)
                .dislikeCount(0)
                .commentsCount(0)
                .build();

        DatasetSample sample = targetLabeler.toDatasetSample(
                row, new AuthorHistoryCalculator.AuthorStats(0.5, true), snapshot
        );

        assertThat(sample.getApprovalLabel()).isEqualTo(1);
        assertThat(sample.isHasApprovalTarget()).isTrue();
        assertThat(sample.isHasEngagementTarget()).isFalse();
        assertThat(sample.getEngagementScore()).isNull();
        assertThat(sample.getEngagementLevel()).isNull();
    }

    @Test
    void masksEngagementTargetForRejectedAndDraftArticles() {
        Instant snapshot = Instant.parse("2026-12-09T12:00:00Z");

        RawArticleRow rejected = RawArticleRow.builder()
                .id(3L)
                .authorAccountId(10L)
                .title("Spam")
                .content("Bad text")
                .status("REJECTED")
                .createdAt(snapshot.minus(300, ChronoUnit.HOURS))
                .positiveCount(0)
                .dislikeCount(0)
                .commentsCount(0)
                .build();

        DatasetSample rejectedSample = targetLabeler.toDatasetSample(
                rejected, new AuthorHistoryCalculator.AuthorStats(0.2, false), snapshot
        );

        assertThat(rejectedSample.getApprovalLabel()).isEqualTo(0);
        assertThat(rejectedSample.isHasApprovalTarget()).isTrue();
        assertThat(rejectedSample.isHasEngagementTarget()).isFalse();
        assertThat(rejectedSample.getEngagementScore()).isNull();
        assertThat(rejectedSample.getEngagementLevel()).isNull();

        RawArticleRow draft = RawArticleRow.builder()
                .id(4L)
                .authorAccountId(10L)
                .title("Draft")
                .content("WIP")
                .status("DRAFT")
                .createdAt(snapshot.minus(10, ChronoUnit.HOURS))
                .build();

        DatasetSample draftSample = targetLabeler.toDatasetSample(
                draft, new AuthorHistoryCalculator.AuthorStats(0.5, true), snapshot
        );

        assertThat(draftSample.getApprovalLabel()).isNull();
        assertThat(draftSample.isHasApprovalTarget()).isFalse();
        assertThat(draftSample.isHasEngagementTarget()).isFalse();
        assertThat(draftSample.getEngagementLevel()).isNull();
    }
}