-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-or-later
-- The native personal Invoice is absent from the stock ON and BC schemas.
-- For a NEW installation of this package only. Do not replace an existing
-- table. Abort on conflict and review its definition with the site first.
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
