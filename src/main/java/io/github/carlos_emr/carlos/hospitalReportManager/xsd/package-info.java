/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

/**
 * JAXB classes for OntarioMD Hospital Report Manager (HRM) report files, generated from the HRM
 * XML schema 1.1.2 that CARLOS bundles in {@code src/main/resources/xsd/hrm/1.1.2/}. The two
 * bundled files are the schema OntarioMD publishes with the HRM 4.3 specification
 * ({@code report_manager.xsd} and {@code report_manager_dt.xsd}) under other names. Apart from
 * the names and line endings, they differ only in the import that names the data-type file and
 * in three patterns that write a hyphen as {@code \-}, which matches the same characters.
 *
 * <p>CARLOS uses these classes only to read HRM files; nothing in CARLOS writes them.
 * {@code HRMReportParser} checks a file against the bundled schema before it unmarshals it into an
 * {@link OmdCds}, and every reader but one goes through it: the HRM ingest
 * ({@code HrmSchemaValidator}), the report viewer and the CDS export of stored reports
 * ({@code CdsExportHospitalReportMessage}). The exception is {@code ReadHRMFile}, used by the
 * older demographic export, which reads stored reports without the schema.
 *
 * <p>Of the classes here, 29 describe what an HRM file can contain. The other 26 are named types
 * of the shared data-type schema ({@code ontariomd_hrm_dt.xsd}) that an HRM file never uses; xjc
 * generates a class for every named type of a schema it reads.
 *
 * <p>The code is the output of the Eclipse Implementation of JAXB xjc 4.0.9, run from the
 * repository root as:
 * <pre>
 * xjc -no-header -encoding UTF-8 -p io.github.carlos_emr.carlos.hospitalReportManager.xsd \
 *     -d src/main/java src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm.xsd
 * </pre>
 * The licence headers and comments were written for CARLOS and replace xjc's own. Do not edit the
 * code by hand: run xjc again, then put these headers and comments back. A run of the same xjc
 * version on the same schema changes no code.
 */
@jakarta.xml.bind.annotation.XmlSchema(namespace = "cds_dt", elementFormDefault = jakarta.xml.bind.annotation.XmlNsForm.QUALIFIED)
package io.github.carlos_emr.carlos.hospitalReportManager.xsd;
