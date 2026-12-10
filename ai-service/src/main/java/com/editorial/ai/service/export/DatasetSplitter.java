package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class DatasetSplitter {

    private final PipelineConfig pipelineConfig;
    private final ObjectMapper objectMapper;

    @Value("${dataset.processed-dir:data/processed}")
    private String processedDir;

    public void splitAndSave(List<DatasetSample> allSamples, Instant snapshotTs) {
        if (allSamples == null || allSamples.isEmpty()) {
            throw new IllegalStateException("Cannot split and save an empty dataset");
        }

        // 1. Единый SHA-256 textHash для всех сэмплов из всех 3 слоёв
        for (DatasetSample sample : allSamples) {
            String normalized = normalizeText(sample.getTitle(), sample.getContent());
            sample.setTextHash(sha256(normalized));
        }

        // 2. Сортируем по приоритету источника и дедуплицируем по textHash
        List<DatasetSample> prioritized = new ArrayList<>(allSamples);
        prioritized.sort(Comparator.comparingInt(s -> sourcePriority(s.getDataSourceType())));

        Map<String, DatasetSample> uniqueByHash = new LinkedHashMap<>();
        for (DatasetSample sample : prioritized) {
            uniqueByHash.putIfAbsent(sample.getTextHash(), sample);
        }

        List<DatasetSample> deduplicated = new ArrayList<>(uniqueByHash.values());
        int duplicatesRemoved = allSamples.size() - deduplicated.size();

        // 3. Отделяем синтетику (никогда не попадает в val/test!)
        List<DatasetSample> nonSynthetic = new ArrayList<>();
        List<DatasetSample> synthetic = new ArrayList<>();
        for (DatasetSample sample : deduplicated) {
            if (sample.isSynthetic()) {
                synthetic.add(sample);
            } else {
                nonSynthetic.add(sample);
            }
        }

        // 4. Стратифицированный сплит 70/15/15 для nonSynthetic
        Random random = new Random(pipelineConfig.getSplit().getSeed());
        List<DatasetSample> train = new ArrayList<>();
        List<DatasetSample> val = new ArrayList<>();
        List<DatasetSample> test = new ArrayList<>();

        Map<String, List<DatasetSample>> strata = new LinkedHashMap<>();
        for (DatasetSample sample : nonSynthetic) {
            String key = sample.getApprovalLabel() + "_" + sample.getEngagementLevel();
            strata.computeIfAbsent(key, k -> new ArrayList<>()).add(sample);
        }

        double valRatio = pipelineConfig.getSplit().getVal();
        double testRatio = pipelineConfig.getSplit().getTest();

        for (List<DatasetSample> group : strata.values()) {
            Collections.shuffle(group, random);
            int n = group.size();
            if (n == 1) {
                train.add(group.getFirst());
                continue;
            }

            int valCount = (int) Math.round(n * valRatio);
            int testCount = (int) Math.round(n * testRatio);
            if (n >= 4) {
                valCount = Math.max(1, valCount);
                testCount = Math.max(1, testCount);
            }
            while (valCount + testCount >= n) {
                if (testCount > valCount && testCount > 0) {
                    testCount--;
                } else if (valCount > 0) {
                    valCount--;
                } else {
                    break;
                }
            }

            int trainCount = n - valCount - testCount;
            train.addAll(group.subList(0, trainCount));
            val.addAll(group.subList(trainCount, trainCount + valCount));
            test.addAll(group.subList(trainCount + valCount, n));
        }

        train.addAll(synthetic);
        Collections.shuffle(train, random);
        Collections.shuffle(val, random);
        Collections.shuffle(test, random);

        // 5. Проверка отсутствия утечек между сплитами и синтетики в val/test
        verifyInvariants(train, val, test);

        // 6. Сохранение JSONL и dataset_manifest.json
        Path outDir = Path.of(processedDir);
        try {
            Files.createDirectories(outDir);
            writeJsonl(outDir.resolve("train.jsonl"), train);
            writeJsonl(outDir.resolve("val.jsonl"), val);
            writeJsonl(outDir.resolve("test.jsonl"), test);

            Map<String, Object> manifest = buildManifest(
                    snapshotTs, allSamples.size(), duplicatesRemoved, deduplicated.size(), train, val, test
            );
            String manifestJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(manifest);
            Files.writeString(outDir.resolve("dataset_manifest.json"), manifestJson, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write processed dataset files to " + outDir, e);
        }

        log.info(
                "Saved dataset to {} -> train={}, val={}, test={} (duplicatesRemoved={})",
                outDir.toAbsolutePath(), train.size(), val.size(), test.size(), duplicatesRemoved
        );
    }

    private void verifyInvariants(List<DatasetSample> train, List<DatasetSample> val, List<DatasetSample> test) {
        if (val.stream().anyMatch(DatasetSample::isSynthetic) || test.stream().anyMatch(DatasetSample::isSynthetic)) {
            throw new IllegalStateException("Synthetic samples must never appear in val or test splits");
        }

        Set<String> trainHashes = extractHashes(train);
        Set<String> valHashes = extractHashes(val);
        Set<String> testHashes = extractHashes(test);

        if (!Collections.disjoint(trainHashes, valHashes)
                || !Collections.disjoint(trainHashes, testHashes)
                || !Collections.disjoint(valHashes, testHashes)) {
            throw new IllegalStateException("Data leakage detected: overlapping textHash between splits");
        }
    }

    private Set<String> extractHashes(List<DatasetSample> samples) {
        Set<String> hashes = new HashSet<>(samples.size());
        for (DatasetSample sample : samples) {
            hashes.add(sample.getTextHash());
        }
        return hashes;
    }

    private void writeJsonl(Path path, List<DatasetSample> samples) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            for (DatasetSample sample : samples) {
                writer.write(objectMapper.writeValueAsString(sample));
                writer.newLine();
            }
        }
    }

    private Map<String, Object> buildManifest(
            Instant snapshotTs,
            int totalBeforeDedup,
            int duplicatesRemoved,
            int totalAfterDedup,
            List<DatasetSample> train,
            List<DatasetSample> val,
            List<DatasetSample> test
    ) {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("schemaVersion", "1.0");
        manifest.put("snapshotTs", snapshotTs.toString());
        manifest.put("seed", pipelineConfig.getSplit().getSeed());
        manifest.put("splitRatios", Map.of(
                "train", pipelineConfig.getSplit().getTrain(),
                "val", pipelineConfig.getSplit().getVal(),
                "test", pipelineConfig.getSplit().getTest()
        ));
        manifest.put("engagementConfig", Map.of(
                "observationWindowHours", pipelineConfig.getEngagement().getObservationWindowHours(),
                "weights", Map.of(
                        "w1Positive", pipelineConfig.getEngagement().getWeights().getW1Positive(),
                        "w2Dislike", pipelineConfig.getEngagement().getWeights().getW2Dislike(),
                        "w3Comments", pipelineConfig.getEngagement().getWeights().getW3Comments()
                ),
                "thresholds", Map.of(
                        "mediumMin", pipelineConfig.getEngagement().getThresholds().getMediumMin(),
                        "highMin", pipelineConfig.getEngagement().getThresholds().getHighMin()
                )
        ));
        manifest.put("schema", Map.of(
                "metadataFields", List.of("id", "dataSourceType", "synthetic", "textHash", "snapshotTs", "createdAt"),
                "featureFields", List.of("title", "content", "hasCover", "imagesCount", "titleLength", "contentLength", "authorApprovalRate", "newAuthor"),
                "targetFields", List.of("approvalLabel", "hasApprovalTarget", "engagementScore", "engagementLevel", "hasEngagementTarget")
        ));
        manifest.put("totalBeforeDedup", totalBeforeDedup);
        manifest.put("duplicatesRemoved", duplicatesRemoved);
        manifest.put("totalAfterDedup", totalAfterDedup);
        manifest.put("splits", Map.of(
                "train", summarizeSplit(train),
                "val", summarizeSplit(val),
                "test", summarizeSplit(test)
        ));
        manifest.put("sourcesMetadata", buildSourcesMetadata());
        manifest.put("knownLimitations", List.of(
                "Articles table has no text version history; exported title/content reflect the latest saved version.",
                "Reactions created before Flyway migration V11 have created_at populated with the migration timestamp.",
                "Engagement thresholds are currently configured statically in pipeline-config.yaml and should be calibrated on real train quantiles once enough real articles accumulate.",
                "SYNTHETIC_DEMO samples (synthetic=true) are restricted strictly to the train split."
        ));
        return manifest;
    }

    private Map<String, Object> buildSourcesMetadata() {
        Map<String, Object> sources = new LinkedHashMap<>();

        sources.put(DataSourceType.REAL_POSTGRES.name(), Map.of(
                "origin", "PostgreSQL editorial_articles (tables: articles, article_images, reactions, comments)",
                "allowedUsage", List.of("train", "val", "test"),
                "usableForEvaluation", true,
                "qualityLimitations", "No historical text snapshots before moderation; reactions created prior to Flyway V11 share migration timestamp."
        ));

        sources.put(DataSourceType.PUBLIC_CORPUS.name(), Map.of(
                "origin", "External public article corpus file (data/raw/public_corpus.jsonl)",
                "allowedUsage", List.of("train", "val", "test"),
                "usableForEvaluation", true,
                "qualityLimitations", "Domain and audience differ from EditorialWeb; author history falls back to default_new_author_approval_rate; approvalLabel or engagement metrics may be missing and masked."
        ));

        sources.put(DataSourceType.SYNTHETIC_DEMO.name(), Map.of(
                "origin", "Deterministic template-based generator (SyntheticDemoGenerator)",
                "allowedUsage", List.of("train"),
                "usableForEvaluation", false,
                "qualityLimitations", "Artificial template texts and simulated distributions for cold-start and smoke testing only; never included in val or test."
        ));

        return sources;
    }

    private Map<String, Object> summarizeSplit(List<DatasetSample> samples) {
        Map<String, Long> bySource = new LinkedHashMap<>();
        Map<String, Long> byApproval = new LinkedHashMap<>();
        Map<String, Long> byEngagement = new LinkedHashMap<>();
        long missingApprovalCount = 0;
        long missingEngagementCount = 0;

        for (DatasetSample s : samples) {
            bySource.merge(String.valueOf(s.getDataSourceType()), 1L, Long::sum);
            byApproval.merge(String.valueOf(s.getApprovalLabel()), 1L, Long::sum);
            byEngagement.merge(String.valueOf(s.getEngagementLevel()), 1L, Long::sum);

            if (!s.isHasApprovalTarget()) {
                missingApprovalCount++;
            }
            if (!s.isHasEngagementTarget()) {
                missingEngagementCount++;
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("count", samples.size());
        summary.put("byDataSource", bySource);
        summary.put("byApprovalLabel", byApproval);
        summary.put("byEngagementLevel", byEngagement);
        summary.put("missingTargets", Map.of(
                "missingApprovalCount", missingApprovalCount,
                "missingEngagementCount", missingEngagementCount
        ));
        return summary;
    }

    private int sourcePriority(DataSourceType type) {
        if (type == null) {
            return 99;
        }
        return switch (type) {
            case REAL_POSTGRES -> 0;
            case PUBLIC_CORPUS -> 1;
            case SYNTHETIC_DEMO -> 2;
        };
    }

    private String normalizeText(String title, String content) {
        String safeTitle = title != null ? title : "";
        String safeContent = content != null ? content : "";
        return (safeTitle + "\n" + safeContent)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .strip();
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not found", e);
        }
    }
}