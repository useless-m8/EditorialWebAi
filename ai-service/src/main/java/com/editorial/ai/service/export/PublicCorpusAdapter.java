package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PublicCorpusAdapter {

    @Value("${dataset.public-corpus-path:data/raw/public_corpus.jsonl}")
    private String publicCorpusPath;

    private final PipelineConfig pipelineConfig;
    private final ObjectMapper objectMapper;

    public List<DatasetSample> load(Instant snapshotTs) {
        Path path = Path.of(publicCorpusPath);
        if (!Files.exists(path)) {
            log.warn("Public corpus file not found at {}, skipping layer 2.", path);
            return List.of();
        }

        List<DatasetSample> res = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(path)) {
            String line;
            int index = 0;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }

                PublicArticleRecord record = objectMapper.readValue(line, PublicArticleRecord.class);
                if (record.title() == null || record.title().isBlank()
                        || record.content() == null || record.content().isBlank()) {
                    continue;
                }

                res.add(toDatasetSample(record, ++index, snapshotTs));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read public corpus: " + path, e);
        }

        log.info("Loaded {} samples from public corpus {}", res.size(), path);
        return res;
    }

    private DatasetSample toDatasetSample(PublicArticleRecord rec, int index, Instant snapshotTs) {
        String title = rec.title().strip();
        String content = rec.content().strip();

        Integer approvalLabel = null;
        boolean hasApprovalTarget = false;
        if (rec.approvalLabel() != null && (rec.approvalLabel() == 0 || rec.approvalLabel() == 1)) {
            approvalLabel = rec.approvalLabel();
            hasApprovalTarget = true;
        }

        boolean hasMetrics = rec.likes() != null || rec.dislikes() != null || rec.comments() != null;
        Double engagementScore = null;
        EngagementLevel engagementLevel = null;
        boolean hasEngagementTarget = false;

        if (hasMetrics) {
            long likes = rec.likes() != null ? rec.likes() : 0L;
            long dislikes = rec.dislikes() != null ? rec.dislikes() : 0L;
            long comments = rec.comments() != null ? rec.comments() : 0L;

            PipelineConfig.Engagement.Weights weights = pipelineConfig.getEngagement().getWeights();
            double score = weights.getW1Positive() * likes
                    - weights.getW2Dislike() * dislikes
                    + weights.getW3Comments() * comments;

            engagementScore = score;
            engagementLevel = classifyEngagement(score);
            hasEngagementTarget = true;
        }

        int safeImagesCount = rec.imagesCount() != null ? Math.max(0, rec.imagesCount()) : 0;

        return DatasetSample.builder()
                .id("pub_" + index)
                .dataSourceType(DataSourceType.PUBLIC_CORPUS)
                .synthetic(false)
                .textHash(null)
                .snapshotTs(snapshotTs)
                .createdAt(snapshotTs)
                .title(title)
                .content(content)
                .hasCover(Boolean.TRUE.equals(rec.hasCover()))
                .imagesCount(safeImagesCount)
                .titleLength(title.length())
                .contentLength(content.length())
                .authorApprovalRate(pipelineConfig.getAuthorHistory().getDefaultNewAuthorApprovalRate())
                .newAuthor(true)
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

    private record PublicArticleRecord(
            String title,
            String content,
            Boolean hasCover,
            Integer imagesCount,
            Long likes,
            Long dislikes,
            Long comments,
            Integer approvalLabel
    ) {}
}