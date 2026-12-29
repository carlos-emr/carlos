/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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


/*
 * Created on 2005-7-25
 */
package io.github.carlos_emr.carlos.report.data;

import io.github.carlos_emr.carlos.commn.service.ReportConfigurationService;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Vector;

import jakarta.servlet.ServletRequest;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTableFieldCaptionDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ReportTableFieldCaption;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;


/**
 * @author yilee18
 */
public class RptTableFieldNameCaption {
    private static final String REQUEST_ATTRIBUTE = RptTableFieldNameCaption.class.getName();
    private static final Logger logger = MiscUtils.getLogger();
    private static EncounterFormDao encounterFormDao;
    private ReportTableFieldCaptionDao dao;
    /** Checking every selected field asks for the same table again. An instance serves one request. */
    private final Map<String, List<String>> columnsByTable = new HashMap<>();

    String table_name;
    String name;
    String caption;

    /**
     * Returns the one instance that a settings action and its page share. The action checks the chosen columns
     * before it saves, and the page lists them again. A second read could be refused on a busy server, and the
     * user would be asked to repeat a change that is already saved.
     *
     * @param request ServletRequest the current request, which keeps the instance
     * @return RptTableFieldNameCaption the request's instance, created on first use
     */
    public static RptTableFieldNameCaption forRequest(ServletRequest request) {
        if (request.getAttribute(REQUEST_ATTRIBUTE) instanceof RptTableFieldNameCaption shared) return shared;
        var created = new RptTableFieldNameCaption();
        request.setAttribute(REQUEST_ATTRIBUTE, created);
        return created;
    }

    public boolean insertOrUpdateRecord() {
        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                ReportConfigurationService.class)
                .saveCaption(table_name, name, caption);
        return true;
    }

    // Retain the legacy checked signature for subclasses and callers compiled against this API.
    @SuppressWarnings("java:S1130")
    protected boolean recordExists() throws SQLException {
        return !dao().findByTableNameAndName(table_name, name).isEmpty();
    }


    public boolean insertRecord() {
        ReportTableFieldCaption r = new ReportTableFieldCaption();
        r.setTableName(table_name);
        r.setName(name);
        r.setCaption(caption);
        dao().persist(r);
        return true;
    }

    public boolean updateRecord() {
        io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                ReportConfigurationService.class)
                .updateCaption(table_name, name, caption);
        return true;
    }

    private static EncounterFormDao encounterFormDao() {
        if (encounterFormDao == null) {
            encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        }
        return encounterFormDao;
    }

    private ReportTableFieldCaptionDao dao() {
        if (dao == null) {
            dao = SpringUtils.getBean(ReportTableFieldCaptionDao.class);
        }
        return dao;
    }

    // combine a table meta list and caption from table reportTableFieldCaption
    public Vector getTableNameCaption(String tableName) {
        Vector ret = new Vector();
        Vector vec = getMetaNameList(tableName);
        Properties prop = getNameCaptionProp(tableName);
        String temp = "";
        String tempName = "";
        for (int i = 0; i < vec.size(); i++) {
            tempName = (String) vec.get(i);
            if (tempName.matches(RptTableShadowFieldConst.fieldName)) {

                continue;
            }
            temp = prop.getProperty(tempName, "");
            temp += " |" + tempName;
            ret.add(temp);
        }
        return ret;
    }

    public Properties getNameCaptionProp(String tableName) {
        Properties ret = new Properties();
        try {
            for (ReportTableFieldCaption r : dao().findByTableName(tableName)) {
                ret.setProperty(RptReportConfigData.text(r.getName()), RptReportConfigData.text(r.getCaption()));
            }
        } catch (org.springframework.dao.DataAccessException | jakarta.persistence.PersistenceException e) {
            logger.error("getNameCaptionProp() database read failed", e);
        }
        return ret;
    }

    /**
     * Loads the columns of an allowlisted encounter form without reading patient values.
     *
     * @param tableName configured encounter-form table name
     * @return column names, or an empty vector when the table is not allowlisted
     * @throws IllegalStateException if database metadata cannot be loaded
     */
    public Vector getMetaNameList(String tableName) {
        Vector ret = new Vector();
        String trustedTableName = validateEncounterFormTableName(tableName);
        if (trustedTableName == null) {
            return ret;
        }

        List<String> columns = columnsByTable.get(trustedTableName);
        if (columns == null) {
            try {
                columns = ConfiguredReportQuery.columnNames(metaNameListSql(trustedTableName));
            } catch (SQLException e) {
                if (!ReportBusyNotice.causedBy(e)) {
                    logger.error("getMetaNameList() error for table: {}", LogSafe.sanitize(tableName), e);
                }
                throw new IllegalStateException("Report fields could not be loaded; retry the report", e);
            }
            columnsByTable.put(trustedTableName, columns);
        }
        ret.addAll(columns);
        return ret;
    }

    /**
     * Checks whether {@code tableName} is a bare allowlisted report table ({@code demographic}
     * or an {@link EncounterForm} form table).
     *
     * @param tableName String candidate table name
     * @return boolean true when allowlisted
     */
    public boolean isAllowedTable(String tableName) {
        return validateEncounterFormTableName(tableName) != null;
    }

    /**
     * Checks whether {@code columnName} is an actual column of the allowlisted {@code tableName}.
     *
     * @param tableName  String allowlisted table name
     * @param columnName String candidate column name
     * @return boolean true when tableName is allowlisted and columnName exists in its metadata
     */
    public boolean isAllowedColumn(String tableName, String columnName) {
        if (!isAllowedTable(tableName) || columnName == null || !columnName.matches("^\\w+$")) {
            return false;
        }
        return getMetaNameList(tableName).contains(columnName);
    }

    private String validateEncounterFormTableName(String tableName) {
        // Validate table name to prevent SQL injection.
        // Table names are interpolated as identifiers, so only bare identifier characters are allowed.
        if (tableName == null || !tableName.matches("^\\w+$")) {
            if (logger.isErrorEnabled()) {
                logger.error("Invalid table name: {}", LogSafe.sanitize(tableName));
            }
            return null;
        }
        if ("demographic".equals(tableName)) {
            return tableName;
        }

        // Additional validation: check against known form tables
        List<EncounterForm> forms = encounterFormDao().findAll();
        boolean isValidTable = false;
        for (EncounterForm form : forms) {
            if (tableName.equals(form.getFormTable())) {
                isValidTable = true;
                break;
            }
        }

        if (!isValidTable) {
            if (logger.isErrorEnabled()) {
                logger.error("Table name not found in encounterForm list: {}", LogSafe.sanitize(tableName));
            }
            return null;
        }
        return tableName;
    }

    private String metaNameListSql(String trustedTableName) {
        // Table identifiers cannot be JDBC-bound. trustedTableName has passed
        // validateEncounterFormTableName(), including the bare-identifier check
        // and encounterForm allowlist.
        return "select * from " + trustedTableName + " where 1=0";
    }

    public Vector getFormTableNameList() {

        List<EncounterForm> forms = encounterFormDao().findAll();

        Vector ret = new Vector();
        for (EncounterForm encounterForm : forms) {
            ret.add(encounterForm.getFormName());
            ret.add(encounterForm.getFormTable());
        }

        return ret;
    }

    public String getCaption() {
        return caption;
    }

    public void setCaption(String caption) {
        this.caption = caption;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTable_name() {
        return table_name;
    }

    public void setTable_name(String table_name) {
        this.table_name = table_name;
    }
}
