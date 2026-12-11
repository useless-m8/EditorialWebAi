package com.editorial.ai.service.training;

import tools.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PreprocessingConfig {
    public static final List<String> DEFAULT_FEATURE_ORDER = List.of(
            "title_char_len",
            "content_char_len",
            "title_word_len",
            "content_word_len",
            "has_cover",
            "images_count",
            "author_approval_rate",
            "is_new_author"
    );

    private String schemaVersion = "1.0";
    private TokenizationSpec tokenization = new TokenizationSpec();
    private List<String> featureOrder = new ArrayList<>(DEFAULT_FEATURE_ORDER);
    private Map<String, FeatureSpec> featureSpecs = new LinkedHashMap<>();
    private DefaultsSpec defaults = new DefaultsSpec();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TokenizationSpec {
        private int maxLen = TextPreprocessor.MAX_LEN;
        private int maxTitleTokens = TextPreprocessor.MAX_TITLE_TOKENS;
        private String padToken = TextPreprocessor.PAD_TOKEN;
        private String unkToken = TextPreprocessor.UNK_TOKEN;
        private String sepToken = TextPreprocessor.SEP_TOKEN;
        private int padId = TextPreprocessor.PAD_ID;
        private int unkId = TextPreprocessor.UNK_ID;
        private int sepId = TextPreprocessor.SEP_ID;
        private boolean lowercase = true;
        private String unicodeNormalization = "NFC";
        private boolean stripHtmlAndMarkdown = true;
        private String truncationStrategy = "title_then_content";
        private String paddingSide = "right";
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FeatureSpec {
        private String transform;
        private double mean;
        private double std;
        private double defaultValue;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DefaultsSpec {
        private String title = "";
        private String content = "";
        private boolean hasCover = false;
        private int imagesCount = 0;
        private double authorApprovalRate = 0.5;
        private boolean newAuthor = true;
    }

    public void save(Path path, ObjectMapper objectMapper) {
        try {
            Path pathParent = path.getParent();
            if (pathParent != null) {
                Files.createDirectories(pathParent);
            }

            String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(this);
            Files.writeString(path, json, StandardCharsets.UTF_8);
        }  catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static PreprocessingConfig load(Path path, ObjectMapper objectMapper) {
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            return objectMapper.readValue(json, PreprocessingConfig.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
