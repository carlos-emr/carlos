-- SPDX-License-Identifier: GPL-3.0-or-later
-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- Optional historical formInvoice.jsp schema, absent from a fresh Galaxy
-- database. See PROVENANCE.md. Deliberately independent of the CARLOS DDL.
CREATE TABLE formInvoice (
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
);
