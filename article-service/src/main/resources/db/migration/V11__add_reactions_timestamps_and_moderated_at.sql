ALTER TABLE reactions
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    ADD COLUMN updated_at TIMESTAMPTZ;

CREATE INDEX idx_reactions_article_created_at
    ON reactions(article_id, created_at);

ALTER TABLE articles
    ADD COLUMN moderated_at TIMESTAMPTZ;


UPDATE articles
SET moderated_at = published_at
WHERE moderated_at IS NULL
  AND published_at IS NOT NULL;

UPDATE articles
SET moderated_at = COALESCE(updated_at, created_at)
WHERE moderated_at IS NULL
  AND status = 'REJECTED';