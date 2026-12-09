-- Appointment reminders (#5887, #6160): one row per booking and channel that staff asked to remind.
--
-- The Email Reminder box on Add and Edit Appointment records the choice here; the reminder job
-- reads it, sends one message per visit and records what happened. Email is the first channel;
-- SMS (#884) uses the same table (channel = 'SMS', last_sms_transaction_id), so it needs no second
-- reminder migration. The entity is commn.model.AppointmentReminder.
--
-- Why a table of its own, not columns on `appointment`: the choice, the claim a running job holds
-- and the delivery history are written by different actors at different times (staff, the job), and
-- appointment/appointmentArchive are copied wholesale into the chart archive. A reminder row also has
-- to outlive the booking it was sent for: a booking that is deleted after its reminder went out keeps
-- covering a later booking for the same visit (sent_for, sent_for_demographic_no), so there is no
-- foreign key on appointment_no, and nothing here is cascaded from `appointment`.
--
-- Columns:
--   requested / requested_by / requested_at   the staff choice (unticking sets requested = 0 and keeps the row)
--   updated_by / updated_at                   the last writer: a provider number, or '-1' for the job
--   sent_for / sent_for_demographic_no        the start time and the patient a send was for
--   last_status / last_attempt_at / attempts  AppointmentReminderStatus (SENDING, SENT, FAILED, UNCONFIRMED
--                                             and the refusals), the time of the last attempt, and the
--                                             number of attempts for the same start and patient
--   last_email_log_id                         the emailLog row an email reminder produced (emailLog.id is BIGINT)
--   last_sms_transaction_id                   the sms_transaction row an SMS reminder produced; null for email
--   claim_token / claimed_at                  the lease a running job holds on a row (stale after 15 minutes)
--   version                                   JPA @Version, so two writers cannot silently overwrite each other
--
-- Keys: one row per (appointment_no, channel); and (channel, last_status) for the job's recovery of
-- abandoned sends. The job's due query reads by channel and requested and joins appointment on its
-- primary key.
--
-- Also grants the system provider '-1' (the user the job runs as) _edoc write, which the outbound email
-- archive requires (OutboundEmailArchiveService: "_edoc w"), so that the reminder email reaches the
-- patient's chart. The row is inserted only when the system provider has none for _edoc; an existing row that
-- holds only read or update is raised to write (write also gives that user read on e-docs); a row with any
-- other right (write, delete, own, all) is left as the operator set it. Rights can also be stored
-- pipe-delimited ('|r|u|') on an upgraded install, so those spellings are raised too.
--
-- Idempotent: CREATE TABLE IF NOT EXISTS, a guarded INSERT, and an UPDATE that matches nothing once the row is
-- raised, so a re-run (the devcontainer re-applies migrations over demo data) changes nothing.

CREATE TABLE IF NOT EXISTS appointment_reminder (
  id BIGINT NOT NULL AUTO_INCREMENT,
  appointment_no INT NOT NULL,
  channel VARCHAR(16) NOT NULL,
  requested TINYINT(1) NOT NULL DEFAULT 0,
  requested_by VARCHAR(6) NULL,
  requested_at DATETIME NULL,
  updated_by VARCHAR(6) NULL,
  updated_at DATETIME NOT NULL,
  sent_for DATETIME NULL,
  sent_for_demographic_no INT NULL,
  last_status VARCHAR(32) NULL,
  last_attempt_at DATETIME NULL,
  attempts INT NOT NULL DEFAULT 0,
  last_email_log_id BIGINT NULL,
  last_sms_transaction_id BIGINT NULL,
  claim_token VARCHAR(64) NULL,
  claimed_at DATETIME NULL,
  version BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY appointment_reminder_appointment_channel_uidx (appointment_no, channel),
  KEY appointment_reminder_channel_status_idx (channel, last_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

INSERT INTO `secObjPrivilege` (`roleUserGroup`, `objectName`, `privilege`, `priority`, `provider_no`)
SELECT '-1', '_edoc', 'w', 0, NULL
  FROM DUAL
 WHERE NOT EXISTS (
   SELECT 1 FROM `secObjPrivilege`
    WHERE `roleUserGroup` = '-1' AND `objectName` = '_edoc'
 );

-- A row for the system provider that already exists with a lower right (read or update only) is raised to write,
-- which the archive needs; 'w' also gives the system user read on e-docs. Any other row (write, delete, own or all rights) is left as the operator set it.
UPDATE `secObjPrivilege`
   SET `privilege` = 'w'
 WHERE `roleUserGroup` = '-1' AND `objectName` = '_edoc' AND `privilege` IN ('r', 'u', '|r|', '|u|', '|r|u|', '|u|r|');
