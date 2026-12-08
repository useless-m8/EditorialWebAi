package com.editorial.ai.configuration;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "dataset")
public class PipelineConfig {

    private Reactions reactions = new Reactions();
    private Engagement engagement = new Engagement();
    private AuthorHistory authorHistory = new AuthorHistory();
    private Split split = new Split();

    @Data
    public static class Reactions {
        private List<String> positive = new ArrayList<>();
        private List<String> negative = new ArrayList<>();
        private List<String> ignored = new ArrayList<>();
        private String timestampField;
    }

    @Data
    public static class Engagement {
        private int observationWindowHours;
        private Weights weights = new Weights();
        private Thresholds thresholds = new Thresholds();

        @Data
        public static class Weights {
            private double w1Positive;
            private double w2Dislike;
            private double w3Comments;
        }

        @Data
        public static class Thresholds {
            private double mediumMin;
            private double highMin;
        }
    }

    @Data
    public static class AuthorHistory {
        private double defaultNewAuthorApprovalRate;
        private int minDecidedArticles;
    }

    @Data
    public static class Split {
        private long seed;
        private double train;
        private double val;
        private double test;
    }

    @PostConstruct
    void validate() {
        if (reactions.getPositive().isEmpty()) {
            throw new IllegalStateException("Positive reactions can't be empty");
        }

        if (reactions.getTimestampField() == null || reactions.getTimestampField().isBlank()) {
            throw new IllegalStateException("Timestamp field can't be empty or blank");
        }

        if (!(reactions.getTimestampField().equals("updated_at")
                || reactions.getTimestampField().equals("created_at"))) {
            throw new IllegalStateException(
                    "Timestamp field must be updated_at or created_at, not: " + reactions.getTimestampField()
            );
        }

        if (engagement.getObservationWindowHours() <= 0) {
            throw new IllegalStateException("Observation window hours must be positive (> 0)");
        }

        if (engagement.getThresholds().getMediumMin() < 0) {
            throw new IllegalStateException("Medium min threshold must be >= 0");
        }

        if (engagement.getThresholds().getMediumMin() >= engagement.getThresholds().getHighMin()) {
            throw new IllegalStateException("High min threshold must be greater than medium min threshold");
        }

        if (engagement.getWeights().getW1Positive() < 0
                || engagement.getWeights().getW2Dislike() < 0
                || engagement.getWeights().getW3Comments() < 0) {
            throw new IllegalStateException("Weights must be >= 0");
        }

        double defaultRate = authorHistory.getDefaultNewAuthorApprovalRate();
        if (defaultRate < 0.0 || defaultRate > 1.0) {
            throw new IllegalStateException("default_new_author_approval_rate must be in [0.0, 1.0]");
        }

        if (authorHistory.getMinDecidedArticles() < 1) {
            throw new IllegalStateException("min_decided_articles must be >= 1");
        }

        if (split.getTrain() <= 0 || split.getVal() <= 0 || split.getTest() <= 0) {
            throw new IllegalStateException("All split ratios (train, val, test) must be > 0");
        }

        double splitSum = split.getTrain() + split.getVal() + split.getTest();
        if (Math.abs(splitSum - 1.0) > 1e-6) {
            throw new IllegalStateException("Split ratios must sum to 1.0, actual sum: " + splitSum);
        }
    }
}
