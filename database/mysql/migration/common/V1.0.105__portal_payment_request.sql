-- Patient portal payment requests (billing through the portal, Phase 0).
--
--   _portal.payment_request -> portal.payment.manage
--
-- Staff ask a patient, through the portal, to pay an Ontario invoice; the portal shows the amount
-- and the clinic's own payment instructions, and CARLOS marks the request paid when the invoice's
-- balance reaches zero in the third-party payment screen. The portal only ever receives an opaque
-- random invoice_ref per request. This table is the only place that says which invoice it stands
-- for, and what became of it.
--
-- invoice_ref: random UUID sent to the portal, never the invoice number
-- operation_id: random UUID, CARLOS's stable id for the send (the portal answers a repeat with the
--               original request)
-- amount_cents / tax_cents: whole cents read from the invoice when the request was sent
-- status: pending / open / paid / withdrawn / expired / withdraw_needed / replacing / replaced
-- portal_expires_at: the configured expiry returned by the portal on confirmation
-- withdraw_retry_until: a missed withdrawal may race an in-flight create for up to one day
-- portal_synced: 0 while a paid request still has to be reported to the portal
--
-- Idempotent: CREATE TABLE IF NOT EXISTS and INSERT IGNORE, so a re-run (the devcontainer
-- re-applies migrations over demo data) changes nothing.
--
-- Renumber before merge: take the next free version above the highest in BOTH develop and
-- release/2026.08 at merge time.
CREATE TABLE IF NOT EXISTS portal_payment_request (
  id               BIGINT      NOT NULL AUTO_INCREMENT,
  invoice_ref      VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
  operation_id     VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
  billing_no       INT         NOT NULL,
  demographic_no   INT         NOT NULL,
  amount_cents     BIGINT      NOT NULL,
  tax_cents        BIGINT      NOT NULL,
  category         VARCHAR(32) NOT NULL,
  due_on           DATE        NOT NULL,
  status           VARCHAR(16) NOT NULL,
  portal_request_id BIGINT     DEFAULT NULL,
  portal_synced    TINYINT(1)  NOT NULL DEFAULT 0,
  created_by       VARCHAR(6)  NOT NULL,
  created_at       DATETIME    NOT NULL,
  paid_at          DATETIME    DEFAULT NULL,
  portal_expires_at DATETIME(3) DEFAULT NULL,
  withdraw_retry_until DATETIME(3) DEFAULT NULL,
  lastUpdateUser   VARCHAR(100) NOT NULL,
  lastUpdateDate   DATETIME(3) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_portal_payment_request_invoice_ref (invoice_ref),
  UNIQUE KEY uq_portal_payment_request_operation (operation_id),
  KEY idx_portal_payment_request_billing (billing_no, status),
  KEY idx_portal_payment_request_demographic (demographic_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_general_ci;

INSERT IGNORE INTO secObjectName (objectName, description, orgapplicable) VALUES
    ('_portal.payment_request', 'Ask patients through the portal to pay an invoice', '0');

-- Meant for the front desk, providers and billing: admin, receptionist, and the doctor and nursing
-- roles the baseline data ships in every province. The key is (roleUserGroup, objectName), so a
-- role that already has a _portal.payment_request row keeps the clinic's own setting. Sending and
-- withdrawing a request also need _billing write; listing needs _billing read.
INSERT IGNORE INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) VALUES
    ('admin', '_portal.payment_request', 'x', 0, '999998'),
    ('receptionist', '_portal.payment_request', 'x', 0, '999998'),
    ('doctor', '_portal.payment_request', 'x', 0, '999998'),
    ('locum', '_portal.payment_request', 'x', 0, '999998'),
    ('psychiatrist', '_portal.payment_request', 'x', 0, '999998'),
    ('nurse', '_portal.payment_request', 'x', 0, '999998'),
    ('Nurse Manager', '_portal.payment_request', 'x', 0, '999998'),
    ('RN', '_portal.payment_request', 'x', 0, '999998'),
    ('RPN', '_portal.payment_request', 'x', 0, '999998');
