package com.editorial.ai.service.training;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class TextPreprocessor {

    public static final String PAD_TOKEN = "<pad>";
    public static final String UNK_TOKEN = "<unk>";
    public static final String SEP_TOKEN = "<sep>";

    public static final int PAD_ID = 0;
    public static final int UNK_ID = 1;
    public static final int SEP_ID = 2;

    public static final int MAX_LEN = 256;
    public static final int MAX_TITLE_TOKENS = 48;

    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    private static final Pattern HTML_COMMENT_PATTERN = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern MD_IMAGE_PATTERN = Pattern.compile("!\\[[^\\]]*\\]\\([^)]*\\)");
    private static final Pattern MD_LINK_PATTERN = Pattern.compile("\\[([^\\]]+)\\]\\([^)]*\\)");
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern HTML_ENTITY_PATTERN = Pattern.compile("&[a-zA-Z0-9#]+;");
    private static final Pattern URL_PATTERN = Pattern.compile("https?://\\S+");
    private static final Pattern MD_SYNTAX_PATTERN = Pattern.compile("[`#*_~>|]+");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{L}\\p{N}]+");

    public record TokenizedArticle(
            String cleanedTitle,
            String cleanedContent,
            List<String> titleTokens,
            List<String> contentTokens,
            List<String> combinedTokens
    ) {}

    public String cleanText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }

        String text = Normalizer.normalize(raw, Normalizer.Form.NFC);
        text = SCRIPT_STYLE_PATTERN.matcher(text).replaceAll(" ");
        text = HTML_COMMENT_PATTERN.matcher(text).replaceAll(" ");
        text = MD_IMAGE_PATTERN.matcher(text).replaceAll(" ");
        text = MD_LINK_PATTERN.matcher(text).replaceAll(" $1 ");
        text = HTML_TAG_PATTERN.matcher(text).replaceAll(" ");
        text = HTML_ENTITY_PATTERN.matcher(text).replaceAll(" ");
        text = URL_PATTERN.matcher(text).replaceAll(" ");
        text = MD_SYNTAX_PATTERN.matcher(text).replaceAll(" ");

        text = text.toLowerCase(Locale.ROOT);
        text = WHITESPACE_PATTERN.matcher(text).replaceAll(" ").strip();
        return text;
    }

    public List<String> tokenizeText(String cleanedText) {
        if (cleanedText == null || cleanedText.isBlank()) {
            return List.of();
        }

        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN_PATTERN.matcher(cleanedText);
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return List.copyOf(tokens);
    }

    public TokenizedArticle tokenizeArticle(String rawTitle, String rawContent) {
        String cleanedTitle = cleanText(rawTitle);
        String cleanedContent = cleanText(rawContent);

        List<String> titleTokens = tokenizeText(cleanedTitle);
        List<String> contentTokens = tokenizeText(cleanedContent);

        List<String> combined = new ArrayList<>(MAX_LEN);
        int titleLimit = Math.min(titleTokens.size(), MAX_TITLE_TOKENS);
        combined.addAll(titleTokens.subList(0, titleLimit));
        combined.add(SEP_TOKEN);

        int remaining = MAX_LEN - combined.size();
        int contentLimit = Math.min(contentTokens.size(), remaining);
        combined.addAll(contentTokens.subList(0, contentLimit));

        return new TokenizedArticle(
                cleanedTitle,
                cleanedContent,
                titleTokens,
                contentTokens,
                List.copyOf(combined)
        );
    }
}