package com.editorial.ai.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RawArticleRow {
    private long id;
    private long authorAccountId;

    private String title;
    private String content;
    private String coverObjectKey;
    private int imagesCount;

    private String status;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant publishedAt;
    private Instant moderatedAt;

    private long positiveCount;
    private long dislikeCount;
    private long commentsCount;
}
