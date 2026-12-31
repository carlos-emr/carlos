/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;
import java.util.Date;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.EncounterForm;

public interface EncounterFormDao extends AbstractDao<EncounterForm> {

    /** Scalar history from an approved, registry-owned physical form table. */
    record HistoryRow(int id, int demographicNo, Date created, Date edited) { }

    List<HistoryRow> findPatientHistory(String table, String demographicNo, boolean grouped);

    HistoryRow findNewestPatientHistory(String table, String demographicNo);

    /**
     * Returns the single form row resolved by the {@code formId=latest} shortcut
     * ({@code ORDER BY formEdited IS NULL, formEdited DESC, ID DESC LIMIT 1}),
     * excluding the legacy XML {@code form} table.
     *
     * @param table         String registered physical encounter form table name
     * @param demographicNo String patient demographic number
     * @return HistoryRow latest edited row or {@code null} when the patient has none
     * @throws UnknownEncounterFormTableException if the table is invalid or unregistered
     * @throws IllegalArgumentException if the table is the legacy XML {@code form} table
     */
    HistoryRow findShortcutLatestPatientHistory(String table, String demographicNo);

    String findLatestPatientFormId(String table, String demographicNo, String legacyFormName, boolean byEdited);

    /** Raw column values retain SQL NULL and whitespace for uneditable form history. */
    Map<String, String> findPatientRecord(String table, int id, int demographicNo);

    /** Built-in direct routes, eligible only for the clinical XML import path. Never changes chart menus. */
    java.util.Set<String> DIRECT_XML_TABLES = java.util.Set.of(
            "formCounseling", "formInvoice", "formRhImmuneGlobulin", "formSelfAssessment");

    /** Validate the physical schema and compare a candidate with a row at the same patient and edit time. */
    boolean matchesImportedRow(String table, String demographicNo, String edited, Map<String, String> values,
                               boolean explicitNulls, long expectedEpoch);

    boolean importedRowExists(String table, String demographicNo, String edited);

    /** Validates physical column names and binds every archive value; returns the generated ID. */
    long insertImportedRow(String table, String demographicNo, String edited, Map<String, String> values);

    public List<EncounterForm> findAll();

    /**
     * Every form, from the database and locked until the end of the caller's transaction, in the order of the key.
     * Whoever changes the menu of forms reads them this way before anything else.
     */
    List<EncounterForm> findAllForUpdate();

    public List<EncounterForm> findAllNotHidden();

    public List<EncounterForm> findByFormName(String formName);

    public List<EncounterForm> findByFormTable(String formTable);

}
