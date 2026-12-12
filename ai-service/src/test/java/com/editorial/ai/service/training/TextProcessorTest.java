package com.editorial.ai.service.training;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextPreprocessorTest {

    private final TextPreprocessor preprocessor = new TextPreprocessor();

    @Test
    void handlesNullAndBlankInputsGracefully() {
        TextPreprocessor.TokenizedArticle res = preprocessor.tokenizeArticle(null, "   \n\t  ");

        assertThat(res.cleanedTitle()).isEmpty();
        assertThat(res.cleanedContent()).isEmpty();
        assertThat(res.titleTokens()).isEmpty();
        assertThat(res.contentTokens()).isEmpty();
        assertThat(res.combinedTokens()).containsExactly(TextPreprocessor.SEP_TOKEN);
    }

    @Test
    void stripsHtmlMarkdownUrlsAndNormalizesUnicode() {
        String title = "# **Привет**, <b>Хабр</b>! Е\u0308жик 🚀";
        String content = """
                <script>alert('xss')</script>
                <!-- comment -->
                <p>Читайте [наш гайд](https://example.com/guide)&nbsp;![img](https://a.png) `Spring_Boot` 🔥</p>
                https://raw.example.com/path
                """;

        TextPreprocessor.TokenizedArticle res = preprocessor.tokenizeArticle(title, content);

        assertThat(res.cleanedTitle()).doesNotContain("#", "*", "<b>", "</b>");
        assertThat(res.cleanedTitle()).contains("ёжик"); // NFD е + \u0308 -> NFC ё
        assertThat(res.cleanedContent()).doesNotContain("alert", "xss", "comment", "https://", "<p>", "&nbsp;");
        assertThat(res.cleanedContent()).contains("читайте", "наш гайд", "spring boot");

        assertThat(res.titleTokens()).containsExactly("привет", "хабр", "ёжик");
        assertThat(res.contentTokens()).containsExactly("читайте", "наш", "гайд", "spring", "boot");
        assertThat(res.combinedTokens()).containsExactly(
                "привет", "хабр", "ёжик", TextPreprocessor.SEP_TOKEN, "читайте", "наш", "гайд", "spring", "boot"
        );
    }

    @Test
    void truncatesTitleToMaxTitleTokensAndCombinedToMaxLenWhileKeepingFullWordCounts() {
        String title = "заголовок ".repeat(60);
        String content = "контент ".repeat(300);

        TextPreprocessor.TokenizedArticle res = preprocessor.tokenizeArticle(title, content);

        assertThat(res.titleTokens()).hasSize(60);
        assertThat(res.contentTokens()).hasSize(300);
        assertThat(res.combinedTokens()).hasSize(TextPreprocessor.MAX_LEN);

        // Первые 48 токенов — заголовок, на индексе 48 — <sep>, далее 207 токенов контента
        List<String> titlePart = res.combinedTokens().subList(0, TextPreprocessor.MAX_TITLE_TOKENS);
        assertThat(titlePart).containsOnly("заголовок");
        assertThat(res.combinedTokens().get(TextPreprocessor.MAX_TITLE_TOKENS)).isEqualTo(TextPreprocessor.SEP_TOKEN);
        List<String> contentPart = res.combinedTokens().subList(TextPreprocessor.MAX_TITLE_TOKENS + 1, TextPreprocessor.MAX_LEN);
        assertThat(contentPart).hasSize(TextPreprocessor.MAX_LEN - TextPreprocessor.MAX_TITLE_TOKENS - 1);
        assertThat(contentPart).containsOnly("контент");
    }
}