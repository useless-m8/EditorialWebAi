package com.editorial.ai.service.training;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class VocabularyAndFeatureExtractorTest {

    @TempDir
    Path tempDir;

    private final TextPreprocessor preprocessor = new TextPreprocessor();
    private final ArticleFeatureExtractor extractor = new ArticleFeatureExtractor(preprocessor);
    private final ObjectMapper mapper = JsonMapper.builder().build();

    @Test
    void buildsDeterministicVocabularyMapsUnknownAndPadsWithMask() {
        List<DatasetSample> train = List.of(
                sample("1", "Java Spring", "Java микросервисы Spring Boot", true, 2, 0.8, false),
                sample("2", "Java DJL", "Java нейросети DJL", false, 0, 0.5, true)
        );

        Vocabulary v1 = Vocabulary.build(train, preprocessor, 2, 100);
        Vocabulary v2 = Vocabulary.build(train, preprocessor, 2, 100);

        assertThat(v1.getTokenToId()).containsExactlyEntriesOf(v2.getTokenToId());
        assertThat(v1.getTokenToId().get(TextPreprocessor.PAD_TOKEN)).isEqualTo(0);
        assertThat(v1.getTokenToId().get(TextPreprocessor.UNK_TOKEN)).isEqualTo(1);
        assertThat(v1.getTokenToId().get(TextPreprocessor.SEP_TOKEN)).isEqualTo(2);
        // Частота >= 2 только у java (4), spring (2), djl (2) -> остальные (микросервисы, boot, нейросети) отсеяны
        assertThat(v1.size()).isEqualTo(6);

        var tokenized = preprocessor.tokenizeArticle("Java неизвестное", "Spring");
        Vocabulary.EncodedSequence encoded = v1.encode(tokenized.combinedTokens());

        assertThat(encoded.tokenIds()).hasSize(TextPreprocessor.MAX_LEN);
        assertThat(encoded.attentionMask()).hasSize(TextPreprocessor.MAX_LEN);
        assertThat(encoded.tokenIds()[0]).isEqualTo(v1.getTokenToId().get("java").longValue());
        assertThat(encoded.tokenIds()[1]).isEqualTo((long) TextPreprocessor.UNK_ID); // неизвестное
        assertThat(encoded.tokenIds()[2]).isEqualTo((long) TextPreprocessor.SEP_ID);
        assertThat(encoded.tokenIds()[3]).isEqualTo(v1.getTokenToId().get("spring").longValue());
        assertThat(encoded.tokenIds()[4]).isEqualTo((long) TextPreprocessor.PAD_ID);
        assertThat(encoded.attentionMask()[3]).isEqualTo(1.0f);
        assertThat(encoded.attentionMask()[4]).isEqualTo(0.0f);

        Path vocabFile = tempDir.resolve("vocab.json");
        v1.save(vocabFile, mapper);
        Vocabulary loaded = Vocabulary.load(vocabFile, mapper);
        assertThat(loaded.getTokenToId()).containsExactlyEntriesOf(v1.getTokenToId());
    }

    @Test
    void extractsFeaturesInFixedOrderFitsTrainOnlyStatsAndPreservesDefaults() {
        PipelineConfig pipelineConfig = new PipelineConfig();
        pipelineConfig.getAuthorHistory().setDefaultNewAuthorApprovalRate(0.5);

        List<DatasetSample> train = List.of(
                sample("1", "Короткий", "Один два три", true, 1, 0.8, false),
                sample("2", "Более длинный заголовок", "Текст статьи из нескольких разных слов подряд", false, 3, 0.4, true)
        );

        PreprocessingConfig config = extractor.fitConfig(train, pipelineConfig);
        assertThat(config.getFeatureOrder()).containsExactlyElementsOf(PreprocessingConfig.DEFAULT_FEATURE_ORDER);
        assertThat(config.getFeatureSpecs()).containsKeys(PreprocessingConfig.DEFAULT_FEATURE_ORDER.toArray(String[]::new));

        // Проверка дефолтов и неизменяемости defaults при null входах
        double[] raw = extractor.extractRawFeatures(null, null, null, -5, Double.NaN, null, config.getDefaults());
        assertThat(raw).containsExactly(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 1.0);
        assertThat(config.getDefaults().getAuthorApprovalRate()).isCloseTo(0.5, within(1e-6));

        float[] norm = extractor.transform(raw, config);
        assertThat(norm).hasSize(8);
        for (float val : norm) {
            assertThat(Float.isFinite(val)).isTrue();
        }

        Path cfgFile = tempDir.resolve("config.json");
        config.save(cfgFile, mapper);
        PreprocessingConfig loaded = PreprocessingConfig.load(cfgFile, mapper);
        assertThat(loaded.getFeatureOrder()).isEqualTo(config.getFeatureOrder());
        assertThat(loaded.getFeatureSpecs().get("content_char_len").getMean())
                .isCloseTo(config.getFeatureSpecs().get("content_char_len").getMean(), within(1e-9));
    }

    private DatasetSample sample(
            String id, String title, String content, boolean hasCover, int imagesCount, double rate, boolean newAuthor
    ) {
        return DatasetSample.builder()
                .id(id)
                .dataSourceType(DataSourceType.REAL_POSTGRES)
                .synthetic(false)
                .snapshotTs(Instant.now())
                .createdAt(Instant.now())
                .title(title)
                .content(content)
                .hasCover(hasCover)
                .imagesCount(imagesCount)
                .titleLength(title.length())
                .contentLength(content.length())
                .authorApprovalRate(rate)
                .newAuthor(newAuthor)
                .build();
    }
}