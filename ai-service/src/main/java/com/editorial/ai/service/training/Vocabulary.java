package com.editorial.ai.service.training;

import com.editorial.ai.model.entity.DatasetSample;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Vocabulary {
    public record EncodedSequence(long[] tokenIds, float[] attentionMask) {}

    private String schemaVersion = "1.0";
    private int maxLen = TextPreprocessor.MAX_LEN;
    private int maxTitleTokens = TextPreprocessor.MAX_TITLE_TOKENS;
    private int minFreq;
    private int maxSize;
    private Map<String, Integer> tokenToId = new LinkedHashMap<>();

    public static Vocabulary build(
            List<DatasetSample> trainSamples,
            TextPreprocessor preprocessor,
            int minFreq,
            int maxSize
    ) {
        if (maxSize < 3) throw new IllegalArgumentException("maxSize must be >= 3");

        Map<String, Integer> freq = new HashMap<>();

        for (DatasetSample sample : trainSamples) {
            TextPreprocessor.TokenizedArticle tokenizedArticle = preprocessor.tokenizeArticle(sample.getTitle(), sample.getContent());

            for (String token : tokenizedArticle.titleTokens()) {
                if (token.equals(TextPreprocessor.PAD_TOKEN) || token.equals(TextPreprocessor.SEP_TOKEN) || token.equals(TextPreprocessor.UNK_TOKEN)) continue;
                freq.merge(token, 1, Integer::sum);
            }

            for (String token : tokenizedArticle.contentTokens()) {
                if (token.equals(TextPreprocessor.PAD_TOKEN) || token.equals(TextPreprocessor.SEP_TOKEN) || token.equals(TextPreprocessor.UNK_TOKEN)) continue;
                freq.merge(token, 1, Integer::sum);
            }
        }

        Map<String, Integer> map = new LinkedHashMap<>();

        map.put(TextPreprocessor.PAD_TOKEN, TextPreprocessor.PAD_ID);
        map.put(TextPreprocessor.UNK_TOKEN, TextPreprocessor.UNK_ID);
        map.put(TextPreprocessor.SEP_TOKEN, TextPreprocessor.SEP_ID);

        List<Map.Entry<String, Integer>> entries = freq.entrySet().stream()
                .filter(entry -> entry.getValue() >= minFreq)
                .sorted(Map.Entry.<String, Integer> comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .toList();

        for (Map.Entry<String, Integer> entry : entries) {
            if (map.size() >= maxSize) break;
            map.put(entry.getKey(), map.size());
        }

        Vocabulary vocab = new Vocabulary();

        vocab.setMinFreq(minFreq);
        vocab.setMaxSize(maxSize);
        vocab.setTokenToId(map);

        return vocab;
    }

    public EncodedSequence encode(List<String> combinedTokens) {
        long[] ids = new long[maxLen];
        float[] mask = new float[maxLen];

        int limit = combinedTokens == null ? 0 : Math.min(combinedTokens.size(), maxLen);
        for (int i = 0; i < limit; i++) {
            ids[i] = tokenToId.getOrDefault(combinedTokens.get(i), TextPreprocessor.UNK_ID);
            mask[i] = 1.0f;
        }

        return new EncodedSequence(ids, mask);
    }

    public int size() {
        return tokenToId.size();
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

    public static Vocabulary load(Path path, ObjectMapper objectMapper) {
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            return objectMapper.readValue(json, Vocabulary.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
