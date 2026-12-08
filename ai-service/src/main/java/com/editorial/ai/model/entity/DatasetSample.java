package com.editorial.ai.model.entity;

import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DatasetSample {
    // Метаданные
    private String id;
    private DataSourceType dataSourceType;
    private boolean synthetic;
    private String textHash;
    private Instant snapshotTs;
    private Instant createdAt;

    // Входные данные
    private String title;
    private String content;
    private boolean hasCover;
    private int imagesCount;
    private int titleLength;
    private int contentLength;
    private double authorApprovalRate;
    private boolean newAuthor;

    // Таргеты и маски
    private Integer approvalLabel;
    private boolean hasApprovalTarget;
    private Double engagementScore;
    private EngagementLevel engagementLevel;
    private boolean hasEngagementTarget;
}
