package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.entity.RawArticleRow;
import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class TargetLabeler {

    private final PipelineConfig pipelineConfig;

    public List<DatasetSample> toDatasetSamples(
            List<RawArticleRow> rows,
            Map<Long, AuthorHistoryCalculator.AuthorStats> historyMap,
            Instant snapshotTs
    ) {
        List<DatasetSample> samples = new ArrayList<>(rows.size());
        AuthorHistoryCalculator.AuthorStats fallbackStats = new AuthorHistoryCalculator.AuthorStats(
                pipelineConfig.getAuthorHistory().getDefaultNewAuthorApprovalRate(),
                true
        );

        for (RawArticleRow row : rows) {
            AuthorHistoryCalculator.AuthorStats stats = historyMap.getOrDefault(row.getId(), fallbackStats);
            samples.add(toDatasetSample(row, stats, snapshotTs));
        }

        return samples;
    }

    public DatasetSample toDatasetSample(
            RawArticleRow row,
            AuthorHistoryCalculator.AuthorStats authorStats,
            Instant snapshotTs
    ) {
        String title = row.getTitle() != null ? row.getTitle() : "";
        String content = row.getContent() != null ? row.getContent() : "";
        boolean hasCover = row.getCoverObjectKey() != null && !row.getCoverObjectKey().isBlank();

        Integer approvalLabel = null;
        boolean hasApprovalTarget = false;
        if ("PUBLISHED".equals(row.getStatus())) {
            approvalLabel = 1;
            hasApprovalTarget = true;
        } else if ("REJECTED".equals(row.getStatus())) {
            approvalLabel = 0;
            hasApprovalTarget = true;
        }

        int windowHours = pipelineConfig.getEngagement().getObservationWindowHours();
        Instant windowEnd = row.getPublishedAt() != null
                ? row.getPublishedAt().plus(Duration.ofHours(windowHours))
                : null;

        boolean hasEngagementTarget = "PUBLISHED".equals(row.getStatus())
                && windowEnd != null
                && !windowEnd.isAfter(snapshotTs);

        Double engagementScore = null;
        EngagementLevel engagementLevel = null;

        if (hasEngagementTarget) {
            PipelineConfig.Engagement.Weights weights = pipelineConfig.getEngagement().getWeights();
            double score = weights.getW1Positive() * row.getPositiveCount()
                    - weights.getW2Dislike() * row.getDislikeCount()
                    + weights.getW3Comments() * row.getCommentsCount();

            engagementScore = score;
            engagementLevel = classifyEngagement(score);
        }

        return DatasetSample.builder()
                .id("pg_" + row.getId())
                .dataSourceType(DataSourceType.REAL_POSTGRES)
                .synthetic(false)
                .textHash(null) // Единообразно заполняется в DatasetSplitter для всех 3 слоёв данных
                .snapshotTs(snapshotTs)
                .createdAt(row.getCreatedAt())
                .title(title)
                .content(content)
                .hasCover(hasCover)
                .imagesCount(row.getImagesCount())
                .titleLength(title.length())
                .contentLength(content.length())
                .authorApprovalRate(authorStats.authorApprovalRate())
                .newAuthor(authorStats.newAuthor())
                .approvalLabel(approvalLabel)
                .hasApprovalTarget(hasApprovalTarget)
                .engagementScore(engagementScore)
                .engagementLevel(engagementLevel)
                .hasEngagementTarget(hasEngagementTarget)
                .build();
    }

    private EngagementLevel classifyEngagement(double score) {
        PipelineConfig.Engagement.Thresholds thresholds = pipelineConfig.getEngagement().getThresholds();
        if (score < thresholds.getMediumMin()) {
            return EngagementLevel.LOW;
        }
        if (score < thresholds.getHighMin()) {
            return EngagementLevel.MEDIUM;
        }
        return EngagementLevel.HIGH;
    }
}