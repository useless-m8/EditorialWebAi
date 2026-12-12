package com.editorial.ai.runner;

import com.editorial.ai.service.training.PreprocessingArtifactService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

@Component
@Profile("preprocess")
@RequiredArgsConstructor
@Slf4j
public class PreprocessRunner implements CommandLineRunner {
    @Value("${dataset.processed-dir:data/processed}") private String processedDir;
    @Value("${ai.artifacts-dir:artifacts}") private String artifactsDir;

    private final PreprocessingArtifactService preprocessingArtifactService;

    @Override
    public void run(String... args) {
        preprocessingArtifactService.buildAndSave(Path.of(processedDir, "train.jsonl"), Path.of(artifactsDir));
    }
}
