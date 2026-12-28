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

import java.util.Collection;
import java.util.Date;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.PartialDate;

public interface PartialDateDao extends AbstractDao<PartialDate>, CdsExportPatientTableReadDao, CdsExportPreventionDataReadDao {
    @Override java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns();

    /** Snapshot reads scoped to the selected allergy and/or medication parent domains. */
    long countCdsExportScopedRows(int patient, java.util.Set<io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory> categories);
    java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportScopedRowsAfter(
            int patient, java.util.Set<io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory> categories, Long afterId, int limit);
    byte[] readCdsExportScopedChunk(int patient, java.util.Set<io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory> categories,
            long rowId, String column, long offset, int length);

    /** Snapshot reads of the date-precision rows of the patient's own Disease Registry entries. */
    long countCdsExportDiseaseRegistryRows(int patient);
    java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportDiseaseRegistryRowsAfter(
            int patient, Long afterId, int limit);
    byte[] readCdsExportDiseaseRegistryChunk(int patient, long rowId, String column, long offset, int length);

    /** Date precision for all prescriptions on the selected charts, ordered oldest marker first. */
    java.util.List<PartialDate> findMedicationDates(java.util.Set<Integer> owners);

    PartialDate getPartialDate(Integer tableName, Integer tableId, Integer fieldName);

    String getDatePartial(Date fieldDate, Integer tableName, Integer tableId, Integer fieldName);

    String getDatePartial(String fieldDate, Integer tableName, Integer tableId, Integer fieldName);

    String getDatePartial(Date partialDate, String format);

    String getDatePartial(String dateString, String format);

    void setPartialDate(String fieldDate, Integer tableName, Integer tableId, Integer fieldName);

    void setPartialDate(Integer tableName, Integer tableId, Integer fieldName, String format);

    String getFormat(Integer tableName, Integer tableId, Integer fieldName);

    /**
     * Batch-loads the latest partial-date format per {@code tableId} for a given table and field,
     * preserving {@link #getFormat(Integer, Integer, Integer)} precedence (highest {@code id} wins).
     *
     * @param tableName Integer the table identifier constant from {@link PartialDate}
     * @param fieldName Integer the field identifier constant from {@link PartialDate}
     * @param tableIds Collection&lt;Integer&gt; row IDs to resolve
     * @return Map&lt;Integer, String&gt; keyed by {@code tableId}; rows without an entry are absent
     */
    Map<Integer, String> findFormatsByTableFieldAndIds(Integer tableName, Integer fieldName, Collection<Integer> tableIds);

    String getFormat(String dateValue);

    String getFullDate(String partialDate);

    Date StringToDate(String partialDate);
}
