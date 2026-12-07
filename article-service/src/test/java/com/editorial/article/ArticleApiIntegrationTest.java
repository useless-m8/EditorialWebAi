package com.editorial.article;

import com.editorial.article.client.UserProfileClient;
import com.editorial.article.dto.article.CreateArticleRequest;
import com.editorial.article.dto.client.UserProfileInfoDto;
import com.editorial.article.model.entity.Article;
import com.editorial.article.model.entity.Reaction;
import com.editorial.article.model.enums.ArticleStatus;
import com.editorial.article.model.enums.ReactionType;
import com.editorial.article.repository.ArticleRepository;
import com.editorial.article.repository.ReactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
public class ArticleApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("JWT_JWK_SET_URI", () -> "http://localhost:8080/.well-known/jwks.json");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ArticleRepository articleRepository;

    @Autowired
    private ReactionRepository reactionRepository;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private UserProfileClient userProfileClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        reactionRepository.deleteAll();
        articleRepository.deleteAll();
        cacheManager.getCacheNames().forEach(name -> {
            var cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        });
    }

    @Test
    void shouldAllowGuestsToReadOnlyPublishedArticles() throws Exception {
        Article published = articleRepository.save(new Article("Public", "Content", 10L, ArticleStatus.PUBLISHED));
        Article draft = articleRepository.save(new Article("Draft", "Private", 10L, ArticleStatus.DRAFT));
        when(userProfileClient.getUserProfileInfo(any())).thenReturn(Map.of());

        mockMvc.perform(get("/api/articles").param("status", "DRAFT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].articleId").value(published.getId()));
        mockMvc.perform(get("/api/articles/" + published.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Public"));
        mockMvc.perform(get("/api/articles/" + draft.getId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldAllowGuestCommentsOnlyForPublishedArticles() throws Exception {
        Article published = articleRepository.save(new Article("Public", "Content", 10L, ArticleStatus.PUBLISHED));
        Article draft = articleRepository.save(new Article("Draft", "Private", 10L, ArticleStatus.DRAFT));
        when(userProfileClient.getUserProfileInfo(any())).thenReturn(Map.of());

        mockMvc.perform(get("/api/articles/" + published.getId() + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
        mockMvc.perform(get("/api/articles/" + published.getId() + "/comments/1/replies"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/articles/" + draft.getId() + "/comments"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/articles/" + draft.getId() + "/comments/1/replies"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldKeepPersonalArticlesAndWritesProtected() throws Exception {
        mockMvc.perform(get("/api/articles/my"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/articles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Title\",\"content\":\"Content\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/articles/1/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Comment\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/editor/articles"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/articles/1/reactions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldCreateArticleAndPersistInDatabase() throws Exception {
        CreateArticleRequest request = new CreateArticleRequest("Integration Article Title", "Integration Article Content");

        mockMvc.perform(post("/api/articles")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "AUTHOR"))
                                .authorities(new SimpleGrantedAuthority("ROLE_AUTHOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.title").value("Integration Article Title"))
                .andExpect(jsonPath("$.authorAccountId").value(42));

        assertFalse(articleRepository.findAll().isEmpty());
    }

    @Test
    void shouldGetArticleById() throws Exception {
        Article article = new Article("Saved Title", "Saved Content", 42L, ArticleStatus.DRAFT);
        Article saved = articleRepository.save(article);

        when(userProfileClient.getUserProfileInfo(any())).thenReturn(Map.of(42L, new UserProfileInfoDto("Author 42", null)));

        mockMvc.perform(get("/api/articles/" + saved.getId())
                        .with(jwt().jwt(builder -> builder.subject("42").claim("role", "AUTHOR"))
                                .authorities(new SimpleGrantedAuthority("ROLE_AUTHOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.articleId").value(saved.getId()))
                .andExpect(jsonPath("$.title").value("Saved Title"))
                .andExpect(jsonPath("$.authorInfo['42'].displayName").value("Author 42"));
    }

    @Test
    void shouldReturnOnlyPublishedArticlesForRegularUser() throws Exception {
        Article published = articleRepository.save(new Article("Published Title", "Published Content", 10L, ArticleStatus.PUBLISHED));
        articleRepository.save(new Article("Draft Title", "Secret Draft Content", 10L, ArticleStatus.DRAFT));

        Article rejected = new Article("Rejected Title", "Secret Rejected Content", 10L, ArticleStatus.REJECTED);
        rejected.setRejectionReason("Private moderator reason");
        articleRepository.save(rejected);

        when(userProfileClient.getUserProfileInfo(any())).thenReturn(Map.of(10L, new UserProfileInfoDto("Author 10", null)));

        var userJwt = jwt().jwt(builder -> builder.subject("99").claim("role", "USER"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));

        mockMvc.perform(get("/api/articles").with(userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].articleId").value(published.getId()))
                .andExpect(jsonPath("$.content[0].status").value("PUBLISHED"));

        mockMvc.perform(get("/api/articles").param("status", "DRAFT").with(userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].articleId").value(published.getId()))
                .andExpect(jsonPath("$.content[0].status").value("PUBLISHED"));

        mockMvc.perform(get("/api/articles").param("status", "REJECTED").with(userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].articleId").value(published.getId()))
                .andExpect(jsonPath("$.content[0].status").value("PUBLISHED"));
    }

    @Test
    void shouldAllowFilteringByStatusForAdminAndEditor() throws Exception {
        articleRepository.save(new Article("Published Title", "Published Content", 10L, ArticleStatus.PUBLISHED));
        Article draft = articleRepository.save(new Article("Draft Title", "Draft Content", 10L, ArticleStatus.DRAFT));

        Article rejected = new Article("Rejected Title", "Rejected Content", 10L, ArticleStatus.REJECTED);
        rejected.setRejectionReason("Needs sources");
        articleRepository.save(rejected);

        when(userProfileClient.getUserProfileInfo(any())).thenReturn(Map.of(10L, new UserProfileInfoDto("Author 10", null)));

        mockMvc.perform(get("/api/articles")
                        .param("status", "DRAFT")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("role", "ADMIN"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].articleId").value(draft.getId()))
                .andExpect(jsonPath("$.content[0].status").value("DRAFT"));

        mockMvc.perform(get("/api/articles")
                        .param("status", "REJECTED")
                        .with(jwt().jwt(builder -> builder.subject("2").claim("role", "EDITOR"))
                                .authorities(new SimpleGrantedAuthority("ROLE_EDITOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].articleId").value(rejected.getId()))
                .andExpect(jsonPath("$.content[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.content[0].rejectionReason").value("Needs sources"));

        mockMvc.perform(get("/api/articles")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("role", "ADMIN"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3));
    }

    @Test
    void shouldReturn400WhenPaginationParamsAreInvalid() throws Exception {
        var userJwt = jwt().jwt(builder -> builder.subject("99").claim("role", "USER"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));

        mockMvc.perform(get("/api/articles")
                        .param("page", "-1")
                        .with(userJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/articles")
                        .param("size", "101")
                        .with(userJwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void shouldCachePublishedArticleAndEvictOnArchive() throws Exception {
        Article published = articleRepository.save(new Article("Cached Title", "Cached Content", 10L, ArticleStatus.PUBLISHED));

        when(userProfileClient.getUserProfileInfo(any())).thenReturn(Map.of(10L, new UserProfileInfoDto("Author 10", null)));

        var userJwt = jwt().jwt(builder -> builder.subject("99").claim("role", "USER"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));

        // First call populates cache
        mockMvc.perform(get("/api/articles/" + published.getId()).with(userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Cached Title"));

        // Second call hits cache -> userProfileClient is still called only once
        mockMvc.perform(get("/api/articles/" + published.getId()).with(userJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Cached Title"));

        verify(userProfileClient, times(1)).getUserProfileInfo(any());

        // Archive evicts cache; subsequent GET for regular USER should be 403 Forbidden
        mockMvc.perform(post("/api/articles/" + published.getId() + "/archive")
                        .with(jwt().jwt(builder -> builder.subject("1").claim("role", "ADMIN"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/articles/" + published.getId()).with(userJwt))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldReturnETagAnd304NotModifiedForUnchangedArticle() throws Exception {
        Article published = articleRepository.save(new Article("ETag Title", "ETag Content", 10L, ArticleStatus.PUBLISHED));

        when(userProfileClient.getUserProfileInfo(any())).thenReturn(Map.of(10L, new UserProfileInfoDto("Author 10", null)));

        var userJwt = jwt().jwt(builder -> builder.subject("99").claim("role", "USER"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));

        String etag = mockMvc.perform(get("/api/articles/" + published.getId()).with(userJwt))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader("ETag");

        org.junit.jupiter.api.Assertions.assertNotNull(etag);

        mockMvc.perform(get("/api/articles/" + published.getId())
                        .header("If-None-Match", etag)
                        .with(userJwt))
                .andExpect(status().isNotModified());
    }

    @Test
    void shouldPersistReactionCreatedAtAndUpdateUpdatedAtOnlyOnTypeChange() throws Exception {
        Article published = articleRepository.save(new Article("Reaction Timestamps", "Content", 10L, ArticleStatus.PUBLISHED));

        var userJwt = jwt().jwt(builder -> builder.subject("77").claim("role", "USER"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));

        mockMvc.perform(put("/api/articles/" + published.getId() + "/reactions")
                        .with(userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reactionType\":\"LIKE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reactionType").value("LIKE"));

        Reaction created = reactionRepository.findByArticleIdAndAuthorAccountId(published.getId(), 77L).orElseThrow();
        Instant createdAt = created.getCreatedAt();
        assertNotNull(createdAt);
        assertNull(created.getUpdatedAt());

        mockMvc.perform(put("/api/articles/" + published.getId() + "/reactions")
                        .with(userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reactionType\":\"LIKE\"}"))
                .andExpect(status().isOk());

        Reaction unchanged = reactionRepository.findByArticleIdAndAuthorAccountId(published.getId(), 77L).orElseThrow();
        assertEquals(createdAt, unchanged.getCreatedAt());
        assertNull(unchanged.getUpdatedAt());

        mockMvc.perform(put("/api/articles/" + published.getId() + "/reactions")
                        .with(userJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reactionType\":\"FIRE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reactionType").value("FIRE"));

        Reaction updated = reactionRepository.findByArticleIdAndAuthorAccountId(published.getId(), 77L).orElseThrow();
        assertEquals(ReactionType.FIRE, updated.getReactionType());
        assertEquals(createdAt, updated.getCreatedAt());
        assertNotNull(updated.getUpdatedAt());
    }

    @Test
    void shouldPersistAndResetModeratedAtAcrossModerationLifecycle() throws Exception {
        Article article = articleRepository.save(new Article("Moderation Lifecycle", "Content", 42L, ArticleStatus.PENDING_REVIEW));

        var authorJwt = jwt().jwt(builder -> builder.subject("42").claim("role", "AUTHOR"))
                .authorities(new SimpleGrantedAuthority("ROLE_AUTHOR"));
        var editorJwt = jwt().jwt(builder -> builder.subject("2").claim("role", "EDITOR"))
                .authorities(new SimpleGrantedAuthority("ROLE_EDITOR"));

        mockMvc.perform(post("/api/editor/articles/" + article.getId() + "/moderate")
                        .param("decision", "REJECTED")
                        .with(editorJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rejectionReason\":\"Add references\"}"))
                .andExpect(status().isNoContent());

        Article rejected = articleRepository.findById(article.getId()).orElseThrow();
        assertEquals(ArticleStatus.REJECTED, rejected.getStatus());
        assertNotNull(rejected.getModeratedAt());
        assertNull(rejected.getPublishedAt());
        assertEquals("Add references", rejected.getRejectionReason());

        mockMvc.perform(post("/api/articles/" + article.getId() + "/submit")
                        .with(authorJwt))
                .andExpect(status().isNoContent());

        Article resubmitted = articleRepository.findById(article.getId()).orElseThrow();
        assertEquals(ArticleStatus.PENDING_REVIEW, resubmitted.getStatus());
        assertNull(resubmitted.getModeratedAt());
        assertEquals("", resubmitted.getRejectionReason());

        mockMvc.perform(post("/api/editor/articles/" + article.getId() + "/moderate")
                        .param("decision", "APPROVED")
                        .with(editorJwt))
                .andExpect(status().isNoContent());

        Article published = articleRepository.findById(article.getId()).orElseThrow();
        assertEquals(ArticleStatus.PUBLISHED, published.getStatus());
        assertNotNull(published.getModeratedAt());
        assertNotNull(published.getPublishedAt());
    }
}
