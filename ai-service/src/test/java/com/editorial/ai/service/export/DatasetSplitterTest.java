package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DatasetSplitterTest {

    @TempDir
    Path tempDir;

    @Test
    void deduplicatesPrefersRealDataKeepsSyntheticOutOfValTestAndPreventsHashOverlap() throws Exception {
        PipelineConfig config = new PipelineConfig();
        config.getSplit().setSeed(42L);
        config.getSplit().setTrain(0.70);
        config.getSplit().setVal(0.15);
        config.getSplit().setTest(0.15);

        ObjectMapper mapper = JsonMapper.builder().build();
        DatasetSplitter splitter = new DatasetSplitter(config, mapper);
        ReflectionTestUtils.setField(splitter, "processedDir", tempDir.toString());

        Instant snapshot = Instant.parse("2026-12-09T20:00:00Z");
        List<DatasetSample> all = new ArrayList<>();

        // 20 уникальных PUBLIC_CORPUS + 20 REAL_POSTGRES
        for (int i = 0; i < 20; i++) {
            all.add(sample("pub_" + i, DataSourceType.PUBLIC_CORPUS, false, "Public Title " + i, "Public Content " + i, 1, EngagementLevel.MEDIUM, snapshot));
            all.add(sample("pg_" + i, DataSourceType.REAL_POSTGRES, false, "Real Title " + i, "Real Content " + i, 0, null, snapshot));
        }

        // Дубликат реальной статьи pg_0 в слое PUBLIC_CORPUS с другим регистром и пробелами -> должен победить pg_0!
        all.add(sample("pub_dup", DataSourceType.PUBLIC_CORPUS, false, "  REAL   TITLE 0 ", "real content 0  ", 0, null, snapshot));

        // 30 синтетических сэмплов -> только в train!
        for (int i = 0; i < 30; i++) {
            all.add(sample("syn_" + i, DataSourceType.SYNTHETIC_DEMO, true, "Syn Title " + i, "Syn Content " + i, 1, EngagementLevel.HIGH, snapshot));
        }

        splitter.splitAndSave(all, snapshot);

        List<DatasetSample> train = readJsonl(tempDir.resolve("train.jsonl"), mapper);
        List<DatasetSample> val = readJsonl(tempDir.resolve("val.jsonl"), mapper);
        List<DatasetSample> test = readJsonl(tempDir.resolve("test.jsonl"), mapper);

        assertThat(train.size() + val.size() + test.size()).isEqualTo(70); // 71 - 1 дубликат
        assertThat(val).noneMatch(DatasetSample::isSynthetic);
        assertThat(test).noneMatch(DatasetSample::isSynthetic);
        assertThat(val).isNotEmpty();
        assertThat(test).isNotEmpty();

        // Проверяем, что дубликат "pub_dup" отброшен, а реальный "pg_0" остался
        List<DatasetSample> merged = new ArrayList<>();
        merged.addAll(train);
        merged.addAll(val);
        merged.addAll(test);
        assertThat(merged).noneMatch(s -> s.getId().equals("pub_dup"));
        assertThat(merged).anyMatch(s -> s.getId().equals("pg_0"));

        // Проверяем отсутствие пересечений textHash между сплитами
        Set<String> trainHashes = train.stream().map(DatasetSample::getTextHash).collect(Collectors.toSet());
        Set<String> valHashes = val.stream().map(DatasetSample::getTextHash).collect(Collectors.toSet());
        Set<String> testHashes = test.stream().map(DatasetSample::getTextHash).collect(Collectors.toSet());

        assertThat(Collections.disjoint(trainHashes, valHashes)).isTrue();
        assertThat(Collections.disjoint(trainHashes, testHashes)).isTrue();
        assertThat(Collections.disjoint(valHashes, testHashes)).isTrue();

        // Проверяем наличие manifest
        Path manifestPath = tempDir.resolve("dataset_manifest.json");
        assertThat(Files.exists(manifestPath)).isTrue();
        String manifestText = Files.readString(manifestPath);
        assertThat(manifestText).contains("sourcesMetadata", "knownLimitations", "missingTargets", "schemaVersion");
    }

    private List<DatasetSample> readJsonl(Path path, ObjectMapper mapper) throws Exception {
        List<DatasetSample> list = new ArrayList<>();
        for (String line : Files.readAllLines(path)) {
            if (!line.isBlank()) {
                list.add(mapper.readValue(line, DatasetSample.class));
            }
        }
        return list;
    }

    private DatasetSample sample(
            String id,
            DataSourceType source,
            boolean synthetic,
            String title,
            String content,
            Integer approval,
            EngagementLevel level,
            Instant snapshot
    ) {
        return DatasetSample.builder()
                .id(id)
                .dataSourceType(source)
                .synthetic(synthetic)
                .snapshotTs(snapshot)
                .createdAt(snapshot)
                .title(title)
                .content(content)
                .hasCover(true)
                .imagesCount(1)
                .titleLength(title.length())
                .contentLength(content.length())
                .authorApprovalRate(0.5)
                .newAuthor(true)
                .approvalLabel(approval)
                .hasApprovalTarget(approval != null)
                .engagementScore(level != null ? 10.0 : null)
                .engagementLevel(level)
                .hasEngagementTarget(level != null)
                .build();
    }
}