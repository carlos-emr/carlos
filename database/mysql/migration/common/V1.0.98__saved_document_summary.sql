-- Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
-- Saved AI summaries of single documents (background summaries, S2). A row is "current" only for
-- its exact key: the document's original bytes (source_sha256) and everything about the pipeline
-- that could change what the model writes (pipeline, prompt, model, notice language). A new
-- version of the document or of the pipeline makes older rows stale; they are never shown as
-- current.
--
-- The summary text is never stored in the clear: sealed_draft and sealed_reviewed are AES-256-GCM
-- envelopes (version | key id | IV | ciphertext+tag) whose associated data binds summary_id,
-- document_no, source_sha256 and the column name, so a value copied to another row, document,
-- document version or column fails its integrity check. trace_counts holds rule names and whole
-- numbers only.
--
-- Withdrawal (the document is deleted or moved, or the patient opts out) HARD-deletes rows.
-- Collation pinned as in V1.0.89 (the reading aid approval); identifier, hash and enum-like columns
-- compare case-sensitively, so the CHECK constraints below cannot be satisfied by 'interactive' in
-- another case. Provider columns are VARCHAR(6), the width of provider.provider_no (V1.0.89's
-- VARCHAR(20) is wider than any provider number can be).
--
-- The number is provisional: if a lower-numbered migration has not merged first, the later of the
-- two renumbers above develop's highest before merge (Flyway here runs no out-of-order migrations).
CREATE TABLE IF NOT EXISTS clinical_saved_summary (
    summary_id CHAR(36) COLLATE utf8mb4_bin NOT NULL,
    document_no INT NOT NULL,
    demographic_no INT NOT NULL,
    source_sha256 CHAR(64) COLLATE utf8mb4_bin NOT NULL,
    pipeline_version VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    prompt_version CHAR(64) COLLATE utf8mb4_bin NOT NULL,
    model_identity VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    notice_language VARCHAR(32) COLLATE utf8mb4_bin NOT NULL,
    origin VARCHAR(16) COLLATE utf8mb4_bin NOT NULL,
    requested_by_provider_no VARCHAR(6) NULL,
    sealed_draft MEDIUMBLOB NOT NULL,
    sealed_reviewed MEDIUMBLOB NULL,
    reviewed_by_provider_no VARCHAR(6) NULL,
    reviewed_at_epoch BIGINT NULL,
    trace_counts VARCHAR(4096) COLLATE utf8mb4_bin NOT NULL DEFAULT '{}',
    created_at_epoch BIGINT NOT NULL,
    row_version INT NOT NULL DEFAULT 0,
    PRIMARY KEY (summary_id),
    UNIQUE KEY saved_summary_key (document_no, source_sha256, pipeline_version, prompt_version, model_identity,
        notice_language),
    KEY saved_summary_patient (demographic_no),
    CONSTRAINT saved_summary_origin CHECK (
        (origin = 'INTERACTIVE' AND requested_by_provider_no IS NOT NULL)
        OR (origin = 'SCHEDULED' AND requested_by_provider_no IS NULL)),
    CONSTRAINT saved_summary_trace_counts CHECK (JSON_VALID(trace_counts)),
    CONSTRAINT saved_summary_review CHECK (
        (sealed_reviewed IS NULL AND reviewed_by_provider_no IS NULL AND reviewed_at_epoch IS NULL)
        OR (sealed_reviewed IS NOT NULL AND reviewed_by_provider_no IS NOT NULL AND reviewed_at_epoch IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- A patient who opted out of saved summaries: none are saved or kept for them. Setting the opt-out
-- deletes their rows in the same transaction.
CREATE TABLE IF NOT EXISTS clinical_saved_summary_opt_out (
    demographic_no INT NOT NULL,
    set_by_provider_no VARCHAR(6) NOT NULL,
    set_at_epoch BIGINT NOT NULL,
    PRIMARY KEY (demographic_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
