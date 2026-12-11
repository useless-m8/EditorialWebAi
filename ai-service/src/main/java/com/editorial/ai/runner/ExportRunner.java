package com.editorial.ai.runner;

import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.entity.RawArticleRow;
import com.editorial.ai.service.export.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
@Profile("export")
@RequiredArgsConstructor
@Slf4j
public class ExportRunner implements CommandLineRunner {

    private static final String SNAPSHOT_ARG_PREFIX = "--snapshot=";

    private final PostgresExporter postgresExporter;
    private final AuthorHistoryCalculator authorHistoryCalculator;
    private final TargetLabeler targetLabeler;
    private final PublicCorpusAdapter publicCorpusAdapter;
    private final SyntheticDemoGenerator syntheticDemoGenerator;
    private final DatasetSplitter datasetSplitter;

    @Override
    public void run(String... args) {
        Instant snapshotTs = resolveSnapshotTs(args);
        log.info("Starting dataset export at snapshotTs={}", snapshotTs);

        List<RawArticleRow> rawRows = postgresExporter.exportArticles(snapshotTs);
        var history = authorHistoryCalculator.calculate(rawRows);
        List<DatasetSample> realSamples = targetLabeler.toDatasetSamples(rawRows, history, snapshotTs);
        List<DatasetSample> publicSamples = publicCorpusAdapter.load(snapshotTs);
        List<DatasetSample> syntheticSamples = syntheticDemoGenerator.generate(snapshotTs, 5000);

        List<DatasetSample> allSamples = new ArrayList<>(
                realSamples.size() + publicSamples.size() + syntheticSamples.size()
        );
        allSamples.addAll(realSamples);
        allSamples.addAll(publicSamples);
        allSamples.addAll(syntheticSamples);

        datasetSplitter.splitAndSave(allSamples, snapshotTs);
        log.info("Export pipeline finished successfully.");
    }

    private Instant resolveSnapshotTs(String... args) {
        if (args != null) {
            for (String arg : args) {
                if (arg != null && arg.startsWith(SNAPSHOT_ARG_PREFIX)) {
                    String value = arg.substring(SNAPSHOT_ARG_PREFIX.length()).strip();
                    return Instant.parse(value);
                }
            }
        }
        return Instant.now();
    }
}