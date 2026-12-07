package com.editorial.article.service.reaction;

import com.editorial.article.exception.*;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.entity.Reaction;
import com.editorial.article.model.enums.ArticleStatus;
import com.editorial.article.model.enums.ReactionType;
import com.editorial.article.repository.ArticleRepository;
import com.editorial.article.repository.ReactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReactionServiceTest {
    @Mock ReactionRepository reactionRepository;
    @Mock ArticleRepository articleRepository;
    @InjectMocks ReactionService service;

    @ParameterizedTest
    @EnumSource(value = ArticleStatus.class, names = "PUBLISHED", mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectReactionsToUnpublishedArticles(ArticleStatus status) {
        when(articleRepository.findById(5L)).thenReturn(Optional.of(article(status)));

        assertThrows(IncorrectArticleStatusException.class, () -> service.putReaction(2L, 5L, "LIKE"));

        verifyNoInteractions(reactionRepository);
    }

    @ParameterizedTest
    @EnumSource(ReactionType.class)
    void shouldCreateReactionToPublishedArticle(ReactionType type) {
        Article article = article(ArticleStatus.PUBLISHED);
        when(articleRepository.findById(5L)).thenReturn(Optional.of(article));
        when(reactionRepository.findByArticleIdAndAuthorAccountId(5L, 2L)).thenReturn(Optional.empty());

        service.putReaction(2L, 5L, type.name());

        ArgumentCaptor<Reaction> saved = ArgumentCaptor.forClass(Reaction.class);
        verify(reactionRepository).save(saved.capture());
        assertEquals(type, saved.getValue().getReactionType());
        assertEquals(2L, saved.getValue().getAuthorAccountId());
        assertSame(article, saved.getValue().getParentArticle());
    }

    @Test
    void shouldUpdateExistingReactionWithoutCreatingDuplicate() {
        Article article = article(ArticleStatus.PUBLISHED);
        Reaction existing = new Reaction(ReactionType.LIKE, 2L, article);
        when(articleRepository.findById(5L)).thenReturn(Optional.of(article));
        when(reactionRepository.findByArticleIdAndAuthorAccountId(5L, 2L)).thenReturn(Optional.of(existing));

        service.putReaction(2L, 5L, "DISLIKE");

        assertEquals(ReactionType.DISLIKE, existing.getReactionType());
        assertNotNull(existing.getUpdatedAt());
        verify(reactionRepository, never()).save(any());
    }

    @Test
    void shouldNotSetUpdatedAtWhenPuttingSameReactionType() {
        Article article = article(ArticleStatus.PUBLISHED);
        Reaction existing = new Reaction(ReactionType.LIKE, 2L, article);
        when(articleRepository.findById(5L)).thenReturn(Optional.of(article));
        when(reactionRepository.findByArticleIdAndAuthorAccountId(5L, 2L)).thenReturn(Optional.of(existing));

        service.putReaction(2L, 5L, "LIKE");

        assertEquals(ReactionType.LIKE, existing.getReactionType());
        assertNull(existing.getUpdatedAt());
        verify(reactionRepository, never()).save(any());
    }

    @Test
    void shouldRejectUnknownReactionType() {
        when(articleRepository.findById(5L)).thenReturn(Optional.of(article(ArticleStatus.PUBLISHED)));

        assertThrows(UnknownReactionTypeException.class, () -> service.putReaction(2L, 5L, "UNKNOWN"));
        verifyNoInteractions(reactionRepository);
    }

    @Test
    void shouldRejectReactionToMissingArticle() {
        when(articleRepository.findById(5L)).thenReturn(Optional.empty());

        assertThrows(ArticleNotFoundException.class, () -> service.putReaction(2L, 5L, "LIKE"));
        verifyNoInteractions(reactionRepository);
    }

    private Article article(ArticleStatus status) {
        return new Article("Title", "Content", 1L, status);
    }
}
