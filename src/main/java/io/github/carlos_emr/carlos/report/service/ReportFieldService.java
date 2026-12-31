/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.service;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTableFieldCaptionDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.data.RptTableShadowFieldConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.PersistenceException;

/**
 * The fields that a configured report can show: the columns of the patient table and of the tables of the encounter
 * forms, with the captions that the clinic gave them. The name of a table becomes part of an SQL statement, so only these
 * tables are ever read.
 */
@Service
public class ReportFieldService {

    /** The table with the fields of the patient, which every report can use. */
    public static final String PATIENT_TABLE = "demographic";

    private static final Logger logger = MiscUtils.getLogger();

    private final EncounterFormDao encounterForms;
    private final ReportTableFieldCaptionDao captions;

    public ReportFieldService(EncounterFormDao encounterForms, ReportTableFieldCaptionDao captions) {
        this.encounterForms = encounterForms;
        this.captions = captions;
    }

    /** A column with its caption, which is empty if it has none. */
    public record Field(String name, String caption) { }

    /** The forms whose table a report can use. */
    public List<EncounterForm> forms() {
        return encounterForms.findAll();
    }

    /** Whether this is the patient table or the table of a form. */
    public boolean isReportTable(String table) {
        if (table == null || !table.matches("\\w+")) {
            return false;
        }
        return PATIENT_TABLE.equals(table) || forms().stream().anyMatch(form -> table.equals(form.getFormTable()));
    }

    /**
     * The fields of a table without the technical ones, such as the number of the patient. Empty if a report cannot use it.
     *
     * @throws IllegalStateException if the database does not tell the columns of the table
     */
    public List<Field> fields(String table) {
        List<String> columns = columns(table);
        Map<String, String> captionsByColumn = columns.isEmpty() ? Map.of() : captions(table);
        return columns.stream().filter(column -> !column.matches(RptTableShadowFieldConst.fieldName))
                .map(column -> new Field(column, captionsByColumn.getOrDefault(column, ""))).toList();
    }

    /** The names of all columns. The statement asks for them only and never reads a row. */
    List<String> columns(String table) {
        if (!isReportTable(table)) {
            logger.error("Not a table for a report: {}", LogSafe.sanitize(table));
            return List.of();
        }
        try {
            return ConfiguredReportQuery.columnNames("select * from " + table + " where 1=0");
        } catch (SQLException failure) {
            if (!ReportBusyNotice.causedBy(failure)) {
                logger.error("The columns of the table {} could not be read: {}", LogSafe.sanitize(table), LogSafe.exceptionTrace(failure));
            }
            throw new IllegalStateException("Report fields could not be loaded; retry the report", failure);
        }
    }

    /** The captions by the name of the column. Without them a report still shows its fields, so a failure is only logged. */
    Map<String, String> captions(String table) {
        try {
            return captions.findByTableName(table).stream().collect(Collectors.toMap(
                    each -> StringUtils.trimToEmpty(each.getName()), each -> StringUtils.trimToEmpty(each.getCaption()),
                    (earlier, later) -> later));
        } catch (DataAccessException | PersistenceException failure) {
            logger.error("The captions of the fields could not be read: {}", LogSafe.exceptionTrace(failure));
            return Map.of();
        }
    }
}
