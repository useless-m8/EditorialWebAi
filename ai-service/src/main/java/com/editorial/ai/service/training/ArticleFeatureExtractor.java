package com.editorial.ai.service.training;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class ArticleFeatureExtractor {

    public static final String TRANSFORM_LOG1P_ZSCORE = "log1p_zscore";
    public static final String TRANSFORM_IDENTITY = "identity";

    private static final Set<String> IDENTITY_FEATURES = Set.of(
            "has_cover",
            "author_approval_rate",
            "is_new_author"
    );

    private final TextPreprocessor textPreprocessor;

    public double[] extractRawFeatures(
            TextPreprocessor.TokenizedArticle tokenized,
            Boolean hasCover,
            Integer imagesCount,
            Double authorApprovalRate,
            Boolean isNewAuthor,
            PreprocessingConfig.DefaultsSpec defaults
    ) {
        if (tokenized == null) {
            throw new IllegalArgumentException("tokenized must not be null");
        }
        if (defaults == null) {
            defaults = new PreprocessingConfig.DefaultsSpec();
        }

        boolean effectiveCover = hasCover != null ? hasCover : defaults.isHasCover();
        int effectiveImages = imagesCount != null ? Math.max(0, imagesCount) : defaults.getImagesCount();
        double effectiveRate = (authorApprovalRate != null
                && !Double.isNaN(authorApprovalRate)
                && !Double.isInfinite(authorApprovalRate))
                ? Math.max(0.0, Math.min(1.0, authorApprovalRate))
                : defaults.getAuthorApprovalRate();
        boolean effectiveNewAuthor = isNewAuthor != null ? isNewAuthor : defaults.isNewAuthor();

        return new double[]{
                tokenized.cleanedTitle().length(),
                tokenized.cleanedContent().length(),
                tokenized.titleTokens().size(),
                tokenized.contentTokens().size(),
                effectiveCover ? 1.0 : 0.0,
                effectiveImages,
                effectiveRate,
                effectiveNewAuthor ? 1.0 : 0.0
        };
    }

    public double[] extractRawFeatures(
            String rawTitle,
            String rawContent,
            Boolean hasCover,
            Integer imagesCount,
            Double authorApprovalRate,
            Boolean isNewAuthor,
            PreprocessingConfig.DefaultsSpec defaults
    ) {
        if (defaults == null) {
            defaults = new PreprocessingConfig.DefaultsSpec();
        }
        String safeTitle = rawTitle != null ? rawTitle : defaults.getTitle();
        String safeContent = rawContent != null ? rawContent : defaults.getContent();
        TextPreprocessor.TokenizedArticle tokenized = textPreprocessor.tokenizeArticle(safeTitle, safeContent);

        return extractRawFeatures(tokenized, hasCover, imagesCount, authorApprovalRate, isNewAuthor, defaults);
    }

    public double[] extractRawFeatures(DatasetSample sample, PreprocessingConfig.DefaultsSpec defaults) {
        return extractRawFeatures(
                sample.getTitle(),
                sample.getContent(),
                sample.isHasCover(),
                sample.getImagesCount(),
                sample.getAuthorApprovalRate(),
                sample.isNewAuthor(),
                defaults
        );
    }

    public PreprocessingConfig fitConfig(List<DatasetSample> trainSamples, PipelineConfig pipelineConfig) {
        if (trainSamples == null || trainSamples.isEmpty()) {
            throw new IllegalStateException("Train samples can't be empty or null");
        }

        PreprocessingConfig config = new PreprocessingConfig();
        config.getDefaults().setAuthorApprovalRate(
                pipelineConfig.getAuthorHistory().getDefaultNewAuthorApprovalRate()
        );

        List<double[]> rawRows = new ArrayList<>(trainSamples.size());
        for (DatasetSample sample : trainSamples) {
            rawRows.add(extractRawFeatures(sample, config.getDefaults()));
        }

        for (int col = 0; col < config.getFeatureOrder().size(); col++) {
            String featureName = config.getFeatureOrder().get(col);
            PreprocessingConfig.FeatureSpec spec;

            if (IDENTITY_FEATURES.contains(featureName)) {
                double defaultVal = switch (featureName) {
                    case "has_cover" -> config.getDefaults().isHasCover() ? 1.0 : 0.0;
                    case "author_approval_rate" -> config.getDefaults().getAuthorApprovalRate();
                    case "is_new_author" -> config.getDefaults().isNewAuthor() ? 1.0 : 0.0;
                    default -> 0.0;
                };
                spec = new PreprocessingConfig.FeatureSpec(TRANSFORM_IDENTITY, 0.0, 1.0, defaultVal);
            } else {
                double sum = 0.0;
                for (double[] row : rawRows) {
                    sum += Math.log1p(Math.max(0.0, row[col]));
                }
                double mean = sum / rawRows.size();

                double sqDiff = 0.0;
                for (double[] row : rawRows) {
                    double v = Math.log1p(Math.max(0.0, row[col]));
                    sqDiff += (v - mean) * (v - mean);
                }
                double std = Math.sqrt(sqDiff / rawRows.size());
                if (std < 1e-6) {
                    std = 1.0;
                }

                spec = new PreprocessingConfig.FeatureSpec(TRANSFORM_LOG1P_ZSCORE, mean, std, 0.0);
            }

            config.getFeatureSpecs().put(featureName, spec);
        }

        return config;
    }

    public float[] transform(double[] rawFeatures, PreprocessingConfig config) {
        if (rawFeatures == null || config == null) {
            throw new IllegalArgumentException("rawFeatures and config must not be null");
        }
        List<String> order = config.getFeatureOrder();
        if (rawFeatures.length != order.size()) {
            throw new IllegalArgumentException(
                    "Expected " + order.size() + " features, got " + rawFeatures.length
            );
        }

        float[] result = new float[rawFeatures.length];
        for (int i = 0; i < rawFeatures.length; i++) {
            String featureName = order.get(i);
            PreprocessingConfig.FeatureSpec spec = config.getFeatureSpecs().get(featureName);
            if (spec == null) {
                throw new IllegalStateException("Missing FeatureSpec for feature: " + featureName);
            }

            if (TRANSFORM_LOG1P_ZSCORE.equals(spec.getTransform())) {
                double logVal = Math.log1p(Math.max(0.0, rawFeatures[i]));
                result[i] = (float) ((logVal - spec.getMean()) / spec.getStd());
            } else {
                result[i] = (float) rawFeatures[i];
            }
        }
        return result;
    }
}