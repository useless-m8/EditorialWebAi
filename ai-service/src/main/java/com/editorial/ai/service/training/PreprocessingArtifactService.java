package com.editorial.ai.service.training;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class PreprocessingArtifactService {
    private final PipelineConfig pipelineConfig;
    private final TextPreprocessor textPreprocessor;
    private final ArticleFeatureExtractor articleFeatureExtractor;
    private final ObjectMapper objectMapper;

    public void buildAndSave(Path trainJsonPath, Path artifactsDir) {
        if (!Files.exists(trainJsonPath)) {
            throw new IllegalStateException("Dataset file not found: " + trainJsonPath);
        }

        List<DatasetSample> trainSamples = new ArrayList<>();
        try (BufferedReader bufferedReader = Files.newBufferedReader(trainJsonPath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = bufferedReader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }

                trainSamples.add(objectMapper.readValue(line, DatasetSample.class));
            }

        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read file from json:" + trainJsonPath, e);
        }

        if (trainSamples.isEmpty()) {
            throw new IllegalStateException("Train samples is empty");
        }

        Vocabulary vocabulary = Vocabulary.build(trainSamples, textPreprocessor, 2, 20_000);
        vocabulary.save(artifactsDir.resolve("vocab.json"), objectMapper);

        PreprocessingConfig preprocessingConfig = articleFeatureExtractor.fitConfig(trainSamples, pipelineConfig);
        preprocessingConfig.save(artifactsDir.resolve("config.json"), objectMapper);

        List<ParityExample> parityExamples = List.of(
                buildParityExample(
                        "empty_text",
                        "",
                        "   ",
                        null,
                        null,
                        null,
                        null,
                        vocabulary,
                        preprocessingConfig
                ),
                buildParityExample(
                        "html_and_markdown",
                        "# **Привет**, <b>Хабр</b>!",
                        "<p>Читайте [наш гайд](https://example.com)&nbsp;![img](https://a.png) `код`</p>",
                        true,
                        2,
                        0.85,
                        false,
                        vocabulary,
                        preprocessingConfig
                ),
                buildParityExample(
                        "unicode_and_emoji",
                        "Ёжик и Java 21 🚀",
                        "Нормализация е\u0308жика и кириллицы 🔥.",
                        true,
                        1,
                        0.75,
                        false,
                        vocabulary,
                        preprocessingConfig
                ),
                buildParityExample(
                        "unknown_tokens",
                        "Qzxwvt999",
                        "СверхНеизвестноеСлово12345",
                        false,
                        0,
                        0.5,
                        true,
                        vocabulary,
                        preprocessingConfig
                ),
                buildParityExample(
                        "long_text_over_max_len",
                        "слово ".repeat(60),
                        "текст ".repeat(300),
                        true,
                        3,
                        0.9,
                        false,
                        vocabulary,
                        preprocessingConfig
                )
        );

        try {
            Files.createDirectories(artifactsDir);
            String parityJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(parityExamples);
            Files.writeString(artifactsDir.resolve("parity_examples.json"), parityJson, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to save parity_examples.json", e);
        }

        log.info(
                "Saved vocab (size={}), config.json and parity_examples.json to {}",
                vocabulary.size(), artifactsDir.toAbsolutePath()
        );
    }

    private record ParityExample(
            String name,
            String title,
            String content,
            Boolean hasCover,
            Integer imagesCount,
            Double authorApprovalRate,
            Boolean newAuthor,
            String cleanedTitle,
            String cleanedContent,
            List<String> combinedTokens,
            long[] tokenIds,
            float[] attentionMask,
            double[] rawFeatures,
            float[] normalizedFeatures
    ) {}

    private ParityExample buildParityExample(
            String name,
            String title,
            String content,
            Boolean hasCover,
            Integer imagesCount,
            Double authorApprovalRate,
            Boolean newAuthor,
            Vocabulary vocabulary,
            PreprocessingConfig preprocessingConfig
    ) {
        String safeTitle = title != null ? title : preprocessingConfig.getDefaults().getTitle();
        String safeContent = content != null ? content : preprocessingConfig.getDefaults().getContent();
        var tokenized = textPreprocessor.tokenizeArticle(safeTitle, safeContent);
        var encoded = vocabulary.encode(tokenized.combinedTokens());
        double[] raw = articleFeatureExtractor.extractRawFeatures(
                tokenized, hasCover, imagesCount, authorApprovalRate, newAuthor, preprocessingConfig.getDefaults()
        );
        float[] norm = articleFeatureExtractor.transform(raw, preprocessingConfig);
        return new ParityExample(
                name,
                title,
                content,
                hasCover,
                imagesCount,
                authorApprovalRate,
                newAuthor,
                tokenized.cleanedTitle(),
                tokenized.cleanedContent(),
                tokenized.combinedTokens(),
                encoded.tokenIds(),
                encoded.attentionMask(),
                raw,
                norm
        );
    }
}