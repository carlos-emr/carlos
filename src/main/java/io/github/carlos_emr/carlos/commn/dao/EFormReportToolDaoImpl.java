/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

import jakarta.persistence.Query;

import org.apache.commons.lang3.time.DateFormatUtils;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import org.springframework.stereotype.Repository;

@Repository
public class EFormReportToolDaoImpl extends AbstractDaoImpl<EFormReportTool> implements EFormReportToolDao {

    private static final Pattern VALID_IDENTIFIER_PATTERN = Pattern.compile("^[A-Za-z0-9_]+$");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String TABLE_NAME_PREFIX = "ERT_";
    private static final int TABLE_NAME_RANDOM_SUFFIX_LENGTH = 8;
    /** The longest name MariaDB takes for a column. */
    private static final int COLUMN_NAME_MAX_LENGTH = 64;
    /** Field names were stored cut at this length when older report tables were made. */
    private static final int OLDER_COLUMN_NAME_LENGTH = 30;
    private static final String SHARED_COLUMN_SEPARATOR = "; ";
    /** The seven metadata columns every dynamic report table always creates and populates directly. */
    private static final Set<String> FIXED_METADATA_COLUMNS = fixedMetadataColumns();

    private static Set<String> fixedMetadataColumns() {
        Set<String> columns = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        columns.addAll(List.of("id", "fdid", "demographicNo", "dateFormCreated", "providerNo", "eft_latest", "dateCreated"));
        return Collections.unmodifiableSet(columns);
    }

    public EFormReportToolDaoImpl() {
        super(EFormReportTool.class);
    }

    static String validateIdentifier(String identifier, String description) {
        if (identifier == null || !VALID_IDENTIFIER_PATTERN.matcher(identifier).matches()) {
            throw new IllegalArgumentException(
                    "Invalid " + description + ": only letters, digits, and underscores are allowed.");
        }
        return identifier;
    }

    private static String columnName(String fieldName, int maxLength) {
        String column = validateIdentifier(fieldName, "eForm field name");
        return column.length() <= maxLength ? column : column.substring(0, maxLength);
    }

    /**
     * Puts each answer into the column of its field: the whole field name, or in an older table the short
     * one. Fields whose names were cut to the same column share it, so it then holds all their answers;
     * keeping only one would show the answer of one field as that of the other. Fixed metadata columns
     * and fields absent from the report table are skipped so they never collide with metadata or fail INSERT.
     */
    private static Map<String, String> answersByColumn(Set<String> tableColumns, List<EFormValue> values) {
        Set<String> availableColumns = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (tableColumns != null) {
            availableColumns.addAll(tableColumns);
        }
        Map<String, String> answers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (EFormValue value : values) {
            String column = columnName(value.getVarName(), COLUMN_NAME_MAX_LENGTH);
            if (!availableColumns.contains(column)) {
                column = columnName(value.getVarName(), OLDER_COLUMN_NAME_LENGTH);
            }
            if (FIXED_METADATA_COLUMNS.contains(column) || !availableColumns.contains(column)) {
                continue;
            }
            String shared = answers.get(column);
            String answer = value.getVarValue();
            answers.put(column, shared == null ? answer
                    : answer == null ? shared : shared + SHARED_COLUMN_SEPARATOR + answer);
        }
        return answers;
    }

    private static String getValidatedTableName(EFormReportTool eformReportTool) {
        String table = validateIdentifier(eformReportTool.getTableName(), "report tool table name");
        String prefix = TABLE_NAME_PREFIX + validateIdentifier(eformReportTool.getName(), "report tool name");
        if (!table.startsWith(prefix) || table.length() != prefix.length() + TABLE_NAME_RANDOM_SUFFIX_LENGTH
                || !table.substring(prefix.length()).matches("[0-7]+")) {
            throw new IllegalArgumentException("Invalid report tool table name for this report");
        }
        return table;
    }

    private static String buildTableName(String reportToolName) {
        String safeReportToolName = validateIdentifier(reportToolName, "report tool name");
        String randomSuffix = new BigInteger(130, SECURE_RANDOM)
                .toString(8)
                .substring(0, TABLE_NAME_RANDOM_SUFFIX_LENGTH);

        return validateIdentifier(TABLE_NAME_PREFIX + safeReportToolName + randomSuffix, "report tool table name");
    }

    private static String normalizeProviderNoForReportTable(String providerNo) {
        // Preserve the legacy sentinel written by the old SQL builder so historical rows with a null
        // source provider number do not violate the dynamic report table's NOT NULL constraint.
        return providerNo == null ? "null" : providerNo;
    }

    /** SQL identifiers cannot be bound. Derive all four statements from the same checked report name. */
    private record LatestQueries(String reset, String patients, String latestId, String mark) {
        static LatestQueries forReport(EFormReportTool report) {
            String table = "`" + getValidatedTableName(report) + "`";
            return new LatestQueries(
                    "update " + table + " set eft_latest=0",
                    "select distinct demographicNo from " + table,
                    "select id from " + table + " where demographicNo = ?1 order by dateFormCreated desc,fdid desc,id desc",
                    "update " + table + " set eft_latest=1 where id = ?1");
        }
    }

    public void markLatest(Integer eformReportToolId) {
        EFormReportTool eft = find(eformReportToolId);
        if (eft != null) {
            LatestQueries sql = LatestQueries.forReport(eft);
            entityManager.createNativeQuery(sql.reset()).executeUpdate();
            List<?> patients = entityManager.createNativeQuery(sql.patients()).getResultList();
            Query latest = entityManager.createNativeQuery(sql.latestId()).setMaxResults(1);
            Query mark = entityManager.createNativeQuery(sql.mark());
            for (Object patient : patients) {
                List<?> identifiers = latest.setParameter(1, patient).getResultList();
                if (!identifiers.isEmpty()) {
                    mark.setParameter(1, identifiers.getFirst()).executeUpdate();
                }
            }

            eft.setLatestMarked(true);
            merge(eft);
        }
    }

    public void addNew(EFormReportTool eformReportTool, EForm eform, List<String> fields, String providerNo) {
        // The database compares column names without regard to case, and the seven metadata columns already exist.
        Set<String> named = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        named.addAll(FIXED_METADATA_COLUMNS);
        List<String> columns = fields.stream().map(field -> columnName(field, COLUMN_NAME_MAX_LENGTH))
                .filter(named::add).toList();
        //generate the create table statement
        String tableName = buildTableName(eformReportTool.getName());
        StringBuilder sql = new StringBuilder("CREATE TABLE " + tableName + " (");
        sql.append("id int (10) NOT NULL auto_increment primary key,");
        sql.append("fdid int (10) NOT NULL, ");
        sql.append("demographicNo int (10) NOT NULL, ");
        sql.append("dateFormCreated datetime NOT NULL, ");
        sql.append("providerNo varchar(6) NOT NULL, ");
        sql.append("eft_latest tinyint(1) NOT NULL, ");
        sql.append("dateCreated timestamp NOT NULL ");
        for (String column : columns) {
            sql.append(",`").append(column).append("` text");
        }
        sql.append(")");

        //logger.debug("sql=" + sql);

        //commit the table
        Query q = entityManager.createNativeQuery(sql.toString());
        q.executeUpdate();

        //save the EformReportTool
        eformReportTool.setDateLastPopulated(null);
        eformReportTool.setId(null);
        eformReportTool.setTableName(tableName);
        eformReportTool.setProviderNo(providerNo);
        eformReportTool.setLatestMarked(false);
        persist(eformReportTool);

    }

    public Set<String> getColumnNames(EFormReportTool eft) {
        List<?> columns = entityManager.createNativeQuery("show columns from " + getValidatedTableName(eft)).getResultList(); // NOSONAR java:S2077 - the table name has only letters, digits and "_"
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Object column : columns) {
            names.add(String.valueOf(((Object[]) column)[0]));
        }
        return names;
    }

    public void populateReportTableItem(EFormReportTool eft, Set<String> tableColumns, List<EFormValue> values, Integer fdid, Integer demographicNo, Date dateFormCreated, String providerNo) {
        String tableName = getValidatedTableName(eft);
        String persistedProviderNo = normalizeProviderNoForReportTable(providerNo);
        Map<String, String> answers = answersByColumn(tableColumns, values);

        StringBuilder columnFragment = new StringBuilder();
        StringBuilder placeholderFragment = new StringBuilder();
        int parameter = 5;
        for (String column : answers.keySet()) {
            columnFragment.append(", `").append(column).append("`");
            placeholderFragment.append(", ?").append(parameter++);
        }

        String sql = String.format("INSERT INTO %s (fdid, demographicNo, dateFormCreated, providerNo, eft_latest, dateCreated%s) VALUES (?1, ?2, ?3, ?4, 0, now()%s)", tableName, columnFragment.toString(), placeholderFragment.toString());

        Query q = entityManager.createNativeQuery(sql);
        q.setParameter(1, fdid);
        q.setParameter(2, demographicNo);
        q.setParameter(3, DateFormatUtils.format(dateFormCreated, "yyyy-MM-dd HH:mm:ss"));
        q.setParameter(4, persistedProviderNo);
        parameter = 5;
        for (String answer : answers.values()) {
            q.setParameter(parameter++, answer);
        }
        q.executeUpdate();
    }

    public void deleteAllData(EFormReportTool eft) {
        if (eft != null) {
            String tableName = getValidatedTableName(eft);
            Query q = entityManager.createNativeQuery("delete from " + tableName);
            q.executeUpdate();
        }
    }

    public void drop(EFormReportTool eft) {
        if (eft != null) {
            String tableName = getValidatedTableName(eft);
            Query q = entityManager.createNativeQuery("drop table " + tableName);
            q.executeUpdate();
        }
    }

    public Integer getNumRecords(EFormReportTool eformReportTool) {
        if (eformReportTool != null) {
            String tableName = getValidatedTableName(eformReportTool);
            Query q = entityManager.createNativeQuery("select count(*) from " + tableName);
            List<?> results = q.getResultList();
            if (!results.isEmpty()) {
                return ((Number) results.get(0)).intValue();
            }
        }
        return null;
    }

}
