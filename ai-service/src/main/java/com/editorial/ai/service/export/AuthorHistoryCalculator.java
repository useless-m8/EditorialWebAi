package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.RawArticleRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthorHistoryCalculator {
    private final PipelineConfig pipelineConfig;

    public record AuthorStats(double authorApprovalRate, boolean newAuthor) {}

    public Map<Long, AuthorStats> calculate(List<RawArticleRow> rows) {
        Map<Long, List<RawArticleRow>> decidedByAuthor = new HashMap<>();

        for (RawArticleRow row : rows) {
            if ("PUBLISHED".equals(row.getStatus()) || "REJECTED".equals(row.getStatus())) {
                decidedByAuthor.computeIfAbsent(row.getAuthorAccountId(), id -> new ArrayList<>()).add(row);
            }
        }

        Map<Long, AuthorStats> result = new HashMap<>();
        for (RawArticleRow row : rows) {
            List<RawArticleRow> authorDecided = decidedByAuthor.getOrDefault(row.getAuthorAccountId(), List.of());

            int totalDecided = 0;
            int approvedCount = 0;

            for (RawArticleRow past : authorDecided) {
                Instant decisionTime = resolveDecisionTime(past);

                if (decisionTime != null && row.getCreatedAt() != null && decisionTime.isBefore(row.getCreatedAt())) {
                    totalDecided++;

                    if ("PUBLISHED".equals(past.getStatus())) {
                        approvedCount++;
                    }
                }
            }

            if (totalDecided < pipelineConfig.getAuthorHistory().getMinDecidedArticles()) {
                result.put(row.getId(), new AuthorStats(pipelineConfig.getAuthorHistory().getDefaultNewAuthorApprovalRate(), true));
            }
            else {
                result.put(row.getId(), new AuthorStats((double) approvedCount / totalDecided, false));
            }
        }

        return result;
    }

    private Instant resolveDecisionTime(RawArticleRow row) {
        if (row.getModeratedAt() != null) {
            return row.getModeratedAt();
        }

        if (row.getPublishedAt() != null) {
            return row.getPublishedAt();
        }

        if (row.getUpdatedAt() != null) {
            return row.getUpdatedAt();
        }

        return row.getCreatedAt();
    }
}
