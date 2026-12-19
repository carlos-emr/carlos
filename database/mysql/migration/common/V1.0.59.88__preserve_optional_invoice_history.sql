-- SPDX-License-Identifier: AGPL-3.0-only
-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- Preserve the native personal Invoice table when an OSCAR installation supplied it.
-- Do not change an existing site's columns, clinical answers or menu registrations.
-- Do not hide a site's existing copy behind a new case-sensitive table.
DROP PROCEDURE IF EXISTS carlos_check_invoice_88;
DELIMITER $$
CREATE PROCEDURE carlos_check_invoice_88()
SQL SECURITY INVOKER
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = 'forminvoice'
           AND (TABLE_TYPE <> 'BASE TABLE' OR
                (@@lower_case_table_names = 0 AND BINARY TABLE_NAME <> BINARY 'formInvoice'))
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review the conflicting formInvoice name or view before migration';
    END IF;
END$$
DELIMITER ;
CALL carlos_check_invoice_88();
DROP PROCEDURE carlos_check_invoice_88;

CREATE TABLE IF NOT EXISTS formInvoice (
    ID int(10) NOT NULL AUTO_INCREMENT,
    demographic_no int(10) NOT NULL DEFAULT 0,
    provider_no int(10) DEFAULT NULL,
    formCreated date DEFAULT NULL,
    formEdited timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    patientName varchar(80),
    c_address varchar(80),
    c_address2 varchar(80),
    c_phone varchar(60),
    dateOfBirth varchar(10),
    patientSex varchar(6),
    c_phn varchar(20),
    date_invoice date,
    invoiceTo varchar(80),
    invoiceRef varchar(80),
    date_service date,
    serviceType varchar(80),
    amountBilled varchar(10),
    comments text,
    signature varchar(60),
    date_signature date,
    PRIMARY KEY (ID),
    INDEX idx_invoice_patient (demographic_no, ID)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
