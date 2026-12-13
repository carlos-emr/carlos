-- CARLOS Mobile. No bootstrap credentials or automatic client activation.
-- Absolute UTC epoch seconds avoid clinic time zone and DST ambiguity.
CREATE TABLE IF NOT EXISTS mobile_client (
    client_id VARCHAR(64) NOT NULL PRIMARY KEY,
    issuer VARCHAR(512) NOT NULL,
    redirect_uri VARCHAR(512) NOT NULL,
    audience VARCHAR(536) NOT NULL,
    scopes VARCHAR(160) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 0,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=ascii COLLATE=ascii_bin;

-- Exact login, provider and facility are checked against the live CARLOS rows.
-- No FK to security: account deletion and audit retention have independent lifetimes.
CREATE TABLE IF NOT EXISTS mobile_device (
    jkt CHAR(43) NOT NULL PRIMARY KEY,
    assignment_id CHAR(43) NOT NULL UNIQUE,
    client_id VARCHAR(64) NOT NULL,
    security_no INT NOT NULL,
    provider_no VARCHAR(6) NOT NULL,
    facility_id INT NOT NULL,
    approved_by INT NOT NULL,
    approved_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    activated_at BIGINT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY mobile_login (security_no),
    KEY mobile_provider (provider_no),
    KEY mobile_device_expiry (expires_at),
    CONSTRAINT mobile_device_client FOREIGN KEY (client_id) REFERENCES mobile_client (client_id)
) ENGINE=InnoDB DEFAULT CHARSET=ascii COLLATE=ascii_bin;

-- A pending request becomes a single-use code, then one grant. Each transition
-- replaces the previous lookup material. Consent belongs to this specific flow.
CREATE TABLE IF NOT EXISTS mobile_authorization (
    flow_id CHAR(43) NOT NULL PRIMARY KEY,
    jkt CHAR(43) NOT NULL,
    state_value VARCHAR(512) NULL,
    challenge CHAR(43) NULL,
    scopes VARCHAR(160) NOT NULL,
    consent_at BIGINT NULL,
    code_hash CHAR(43) NULL UNIQUE,
    token_hash CHAR(43) NULL UNIQUE,
    issued_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY mobile_expiry (expires_at),
    KEY mobile_assignment (jkt),
    CONSTRAINT mobile_authorization_device FOREIGN KEY (jkt) REFERENCES mobile_device (jkt) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=ascii COLLATE=ascii_bin;

CREATE TABLE IF NOT EXISTS mobile_proof (
    proof_hash CHAR(43) NOT NULL PRIMARY KEY,
    expires_at BIGINT NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY mobile_proof_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=ascii COLLATE=ascii_bin;

-- Delivery and deletion share one transaction with the OscarLog insert.
CREATE TABLE IF NOT EXISTS mobile_revocation (
    event_id CHAR(43) NOT NULL PRIMARY KEY,
    actor VARCHAR(32) NOT NULL,
    operation VARCHAR(32) NOT NULL,
    subject_ref VARCHAR(64) NOT NULL,
    facility_id INT NULL,
    occurred_at BIGINT NOT NULL,
    lastUpdateUser VARCHAR(100) NOT NULL,
    lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY mobile_delivery (occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=ascii COLLATE=ascii_bin;

-- Index appointmentArchive by appointment_no so imported-visit clock checks avoid full archive scans.
CREATE INDEX IF NOT EXISTS idx_appointmentArchive_appointment_no ON appointmentArchive (appointment_no);
