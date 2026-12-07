package com.editorial.article.model.entity;

import com.editorial.article.model.enums.ReactionType;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

@Entity
@Table(name="reactions")
public class Reaction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Enumerated(EnumType.STRING)
    @Column(name="reaction_type", nullable = false)
    private ReactionType reactionType;

    @Column(name="author_account_id", nullable = false)
    private long authorAccountId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @OnDelete(action = OnDeleteAction.CASCADE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name="article_id", nullable = false)
    private Article article;

    @PrePersist
    protected void onCreated() {
        if (createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    protected Reaction() {}

    public Reaction(ReactionType reactionType, long authorAccountId, Article parentArticle) {
        this.reactionType = reactionType;
        this.authorAccountId = authorAccountId;
        this.article = parentArticle;
    }

    public long getAuthorAccountId() {
        return authorAccountId;
    }

    public Article getParentArticle() {
        return article;
    }

    public long getId() {
        return id;
    }

    public ReactionType getReactionType() {
        return reactionType;
    }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }

    public void setReactionType(ReactionType reactionType) {
        this.reactionType = reactionType;
    }

    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

}
