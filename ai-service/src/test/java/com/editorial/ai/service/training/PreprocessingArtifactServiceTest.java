package com.editorial.ai.service.training;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PreprocessingArtifactServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void producesDeterministicArtifactsAcrossRepeatedRuns() throws Exception {
        PipelineConfig pipelineConfig = new PipelineConfig();
        pipelineConfig.getAuthorHistory().setDefaultNewAuthorApprovalRate(0.5);

        TextPreprocessor preprocessor = new TextPreprocessor();
        ArticleFeatureExtractor extractor = new ArticleFeatureExtractor(preprocessor);
        ObjectMapper mapper = JsonMapper.builder().build();
        PreprocessingArtifactService service = new PreprocessingArtifactService(
                pipelineConfig, preprocessor, extractor, mapper
        );

        Path trainPath = tempDir.resolve("train.jsonl");
        List<DatasetSample> samples = List.of(
                sample("1", "Архитектура Spring", "Разбор микросервисов на Java и Spring Boot", true, 2, 0.9, false),
                sample("2", "Оптимизация PostgreSQL", "SQL запросы и индексы в PostgreSQL", false, 0, 0.5, true),
                sample("3", "Нейросети на Java", "Обучение моделей в Java и DJL", true, 1, 0.75, false)
        );
        StringBuilder jsonl = new StringBuilder();
        for (DatasetSample s : samples) {
            jsonl.append(mapper.writeValueAsString(s)).append("\n");
        }
        Files.writeString(trainPath, jsonl.toString(), StandardCharsets.UTF_8);

        Path out1 = tempDir.resolve("artifacts1");
        Path out2 = tempDir.resolve("artifacts2");

        service.buildAndSave(trainPath, out1);
        service.buildAndSave(trainPath, out2);

        assertThat(Files.readString(out1.resolve("vocab.json")))
                .isEqualTo(Files.readString(out2.resolve("vocab.json")));
        assertThat(Files.readString(out1.resolve("config.json")))
                .isEqualTo(Files.readString(out2.resolve("config.json")));
        assertThat(Files.readString(out1.resolve("parity_examples.json")))
                .isEqualTo(Files.readString(out2.resolve("parity_examples.json")));
        assertThat(Files.readString(out1.resolve("parity_examples.json")))
                .contains("empty_text", "html_and_markdown", "unicode_and_emoji", "unknown_tokens", "long_text_over_max_len");
    }

    private DatasetSample sample(
            String id, String title, String content, boolean hasCover, int imagesCount, double rate, boolean newAuthor
    ) {
        return DatasetSample.builder()
                .id(id)
                .dataSourceType(DataSourceType.PUBLIC_CORPUS)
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