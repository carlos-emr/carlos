/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Counts;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Filter;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.Operation;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.PatientCount;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.ReportVisibility;
import io.github.carlos_emr.carlos.util.NativeQueryValues;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inbox pages and inbox totals of the lab types that keep their reports in tables of their own,
 * beside {@code hl7TextInfo}: CML, MDS and PathNet.
 *
 * <p>Both use one selection, so that the inbox never counts a report it does not list. The filters
 * mean what they mean for HL7 labs in {@link Hl7TextInfoDao#findLabAndDocsViaMagic} and
 * {@link InboxCategoryDao}. A page has an offset of its own for each source, like the HL7 labs,
 * documents and hospital reports it is shown with.</p>
 *
 * <p>PathNet's tables are part of the BC schema only, while its setting can be turned on in any
 * province. Without them the source simply has no reports, so that the rest of the inbox still
 * opens.</p>
 *
 * @since 2026-12-25
 */
@Repository
@Transactional(readOnly = true)
public class LegacyLabInboxDao {

    /** One lab type: its code in the routing tables, the setting that turns it on, and its own tables. */
    public enum Source {
        /** {@code labTestResults} has no index on the report, so its flags are read once for the whole query. */
        CML("CML", "CML_LABS",
                "JOIN labPatientPhysicianInfo info ON info.id = plr.lab_no ",
                "info.service_date", DateTimeFormatter.BASIC_ISO_DATE, "info.lastUpdateDate",
                "info.id IN (SELECT t.labPatientPhysicianInfo_id FROM labTestResults t"
                        + " WHERE t.abn = 'A' AND t.labPatientPhysicianInfo_id IS NOT NULL)",
                "info.patient_first_name", "info.patient_last_name", "info.patient_health_num"),
        /** Stores no date of receipt: the message date serves both date modes. */
        MDS("MDS", "MDS_LABS",
                "JOIN mdsMSH msh ON msh.segmentID = plr.lab_no LEFT JOIN mdsPID pid ON pid.segmentID = plr.lab_no ",
                "msh.dateTime", null, "msh.dateTime",
                "COALESCE((SELECT MAX(zfr.abnormalFlag) FROM mdsZFR zfr WHERE zfr.segmentID = plr.lab_no), '0') <> '0'",
                "pid.patientName", "pid.patientName", "pid.healthNumber"),
        PATHNET("BCP", "PATHNET_LABS",
                "JOIN hl7_msh msh ON msh.message_id = plr.lab_no LEFT JOIN hl7_message message ON message.message_id = plr.lab_no "
                        + "LEFT JOIN hl7_pid pid ON pid.message_id = plr.lab_no ",
                "msh.date_time_of_message", null, "message.date_time",
                "plr.lab_no IN (SELECT p.message_id FROM hl7_pid p JOIN hl7_obr obr ON obr.pid_id = p.pid_id"
                        + " JOIN hl7_obx obx ON obx.obr_id = obr.obr_id WHERE obx.abnormal_flags IN ('A', 'AA', 'H', 'HH', 'L', 'LL', '<', '>'))",
                "pid.patient_name", "pid.patient_name", "pid.external_id");

        private final String labType;
        private final String setting;
        private final String tables;
        private final String reportDate;
        private final DateTimeFormatter reportDateText;
        private final String receivedDate;
        private final String abnormal;
        private final String firstName;
        private final String lastName;
        private final String healthNumber;

        /** @param reportDateText the form of {@code reportDate} where that column holds text; otherwise null */
        Source(String labType, String setting, String tables, String reportDate, DateTimeFormatter reportDateText,
               String receivedDate, String abnormal, String firstName, String lastName, String healthNumber) {
            this.labType = labType;
            this.setting = setting;
            this.tables = tables;
            this.reportDate = reportDate;
            this.reportDateText = reportDateText;
            this.receivedDate = receivedDate;
            this.abnormal = abnormal;
            this.firstName = firstName;
            this.lastName = lastName;
            this.healthNumber = healthNumber;
        }

        /** @return the {@code lab_type} of this source's rows in the routing tables */
        public String labType() {
            return labType;
        }

        /** @return the sources this clinic has turned on, which the lab lists read */
        public static List<Source> listed() {
            return Arrays.stream(values())
                    .filter(source -> "yes".equals(StringUtils.trim(CarlosProperties.getInstance().getProperty(source.setting))))
                    .toList();
        }

        private String date(DateSearchType mode) {
            return mode == DateSearchType.RECEIVED_CREATED ? receivedDate : reportDate;
        }

        private Object bound(DateSearchType mode, LocalDate day) {
            return mode != DateSearchType.RECEIVED_CREATED && reportDateText != null
                    ? day.format(reportDateText) : Timestamp.valueOf(day.atStartOfDay());
        }
    }

    /**
     * One report of an inbox page.
     *
     * @param labNo the report's number within its source
     * @param status its routing status
     * @param abnormal whether it holds an abnormal result
     * @param received when CARLOS received it, where the clinic searches by that date; otherwise null
     */
    public record Row(int labNo, String status, boolean abnormal, Date received) { }

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /**
     * Reads one page of a source, newest report first, each report once.
     *
     * @param source a source from {@link Source#listed()}
     * @param filter the search; its {@code patientSearch} looks for the name and health number of the
     *               report's chart, or of the report itself when it has no chart
     * @param demographicNo only this chart; {@code "0"} only reports without a chart; blank for all
     * @param acknowledgedSince only reports whose routing changed at or after this time; null for all
     * @param page page number from 0
     * @param pageSize reports per page
     * @return the page, empty after the last report
     */
    @SuppressWarnings("unchecked")
    public List<Row> findPage(Source source, Filter filter, String demographicNo, Date acknowledgedSince, int page, int pageSize) {
        if (page < 0 || pageSize < 0) {
            throw new IllegalArgumentException("Invalid pagination parameters");
        }
        if (!hasTables(source)) return List.of();
        var selection = new Selection(source, filter,
                acknowledgedSince == null ? filter.acknowledgedSince() : acknowledgedSince.toInstant());
        if (StringUtils.isNotBlank(demographicNo)) {
            int chart = NumberUtils.toInt(demographicNo.trim(), -1);
            if (chart < 0) return List.of();
            if (chart == 0) {
                selection.withoutChart();
            } else {
                selection.inChart(chart);
            }
        } else if (filter.patientSearch()) {
            selection.namedInChartOrReport();
        }
        long offset = (long) page * (long) pageSize;
        if (offset > Integer.MAX_VALUE) {
            return List.of();
        }
        String date = "MAX(" + source.date(filter.dateSearchType()) + ")";
        List<Object[]> rows = selection
                .query("SELECT plr.lab_no, MAX(plr.status), MAX(CASE WHEN " + source.abnormal + " THEN 1 ELSE 0 END), " + date,
                        " GROUP BY plr.lab_no ORDER BY " + date + " DESC, plr.lab_no DESC")
                .setFirstResult((int) offset).setMaxResults(pageSize)
                .getResultList();
        boolean received = filter.dateSearchType() == DateSearchType.RECEIVED_CREATED;
        return rows.stream().map(row -> new Row(((Number) row[0]).intValue(), NativeQueryValues.asString(row[1]),
                ((Number) row[2]).intValue() == 1, received ? NativeQueryValues.asDate(row[3]) : null)).toList();
    }

    /**
     * Counts a source's reports for one lab category of the inbox totals.
     *
     * @param source a source from {@link Source#listed()}
     * @param filter the search, as for {@link InboxCategoryDao#count(Filter, Operation, String)}
     * @param operation {@link Operation#LAB_PATIENT}, {@link Operation#LAB_UNMATCHED},
     *                  {@link Operation#ABNORMAL} or {@link Operation#NORMAL}
     * @param visible optional choice of the reports to count, given chart (0 for none) and report number
     * @return the total, with one summary per chart for {@link Operation#LAB_PATIENT}
     */
    public Counts count(Source source, Filter filter, Operation operation, ReportVisibility visible) {
        return count(source, filter, operation, visible, true);
    }

    /** Count visible matched labs for the collapsed sidebar without loading patient names. */
    public int countVisibleTotal(Source source, Filter filter, ReportVisibility visible) {
        return count(source, filter, Operation.LAB_PATIENT, java.util.Objects.requireNonNull(visible), false).total();
    }

    @SuppressWarnings("unchecked")
    private Counts count(Source source, Filter filter, Operation operation, ReportVisibility visible, boolean includePatients) {
        if (!hasTables(source)) return new Counts(0, List.of());
        var selection = new Selection(source, filter, filter.acknowledgedSince());
        boolean byChart = operation == Operation.LAB_PATIENT;
        switch (operation) {
            case LAB_UNMATCHED -> selection.withoutChart();
            case ABNORMAL, NORMAL -> {
                selection.abnormal(operation == Operation.ABNORMAL);
                if (filter.patientSearch()) selection.namedInChart();
            }
            case LAB_PATIENT -> selection.namedInChart();
            default -> throw new IllegalArgumentException("Not a lab category of the inbox: " + operation);
        }
        List<Object[]> rows = selection.query("SELECT DISTINCT plr.lab_no, "
                + (byChart ? "d.demographic_no" : "0")
                + (byChart && includePatients ? ", d.first_name, d.last_name" : ""), "").getResultList();

        var patients = new LinkedHashMap<Integer, PatientCount>();
        int total = 0;
        for (List<Object[]> batch : com.google.common.collect.Lists.partition(rows, 500)) {
            var allowed = visible == null ? null
                    : visible.prepare(batch.stream().map(row -> ((Number) row[0]).intValue()).distinct().toList());
            for (Object[] row : batch) {
                int report = ((Number) row[0]).intValue();
                int patient = ((Number) row[1]).intValue();
                if (allowed != null && !allowed.test(patient, report)) continue;
                total++;
                if (byChart && includePatients) {
                    patients.merge(patient, new PatientCount(patient, (String) row[2], (String) row[3], 1, 0, 0),
                            (known, one) -> new PatientCount(patient, known.firstName(), known.lastName(), known.labs() + 1, 0, 0));
                }
            }
        }
        return new Counts(total, List.copyOf(patients.values()));
    }

    /** Every schema has the CML and MDS tables; one BC migration creates all of PathNet's together. */
    private boolean hasTables(Source source) {
        return source != Source.PATHNET || hasPathNetTables(entityManager);
    }

    static boolean hasPathNetTables(EntityManager entityManager) {
        return !entityManager.createNativeQuery("SELECT TABLE_NAME FROM information_schema.TABLES "
                + "WHERE TABLE_SCHEMA = SCHEMA() AND LOWER(TABLE_NAME) = 'hl7_msh'").getResultList().isEmpty();
    }

    /** The reports a search selects. Values are bound; the SQL is made of constants only. */
    private final class Selection {
        private final Source source;
        private final Filter filter;
        private final StringBuilder charts = new StringBuilder();
        private final List<String> conditions = new ArrayList<>();
        private final Map<String, Object> values = new LinkedHashMap<>();

        private Selection(Source source, Filter filter, java.time.Instant acknowledgedSince) {
            this.source = source;
            this.filter = filter;
            where("plr.lab_type = :labType", "labType", source.labType);
            if (StringUtils.isEmpty(filter.status())) {
                conditions.add("plr.status IS NOT NULL");
            } else {
                where("plr.status = :status", "status", filter.status());
            }
            if (acknowledgedSince != null) {
                where("plr.timestamp >= :acknowledgedSince", "acknowledgedSince", Timestamp.from(acknowledgedSince));
            }
            if (filter.providerSearch()) {
                where("plr.provider_no = :providerNo", "providerNo", filter.providerNo());
            }
            if ("abnormalOnly".equals(filter.abnormalStatus())) {
                abnormal(true);
            } else if ("normalOnly".equals(filter.abnormalStatus())) {
                abnormal(false);
            }
            LocalDate start = InboxCategoryDao.parseDateBound(filter.startDate());
            if (start != null) {
                where(source.date(filter.dateSearchType()) + " >= :startDate", "startDate", source.bound(filter.dateSearchType(), start));
            }
            LocalDate end = InboxCategoryDao.parseDateBound(filter.endDate());
            if (end != null) {
                where(source.date(filter.dateSearchType()) + " < :endDate", "endDate",
                        source.bound(filter.dateSearchType(), end.plusDays(1)));
            }
        }

        private void where(String condition, String name, Object value) {
            conditions.add(condition);
            values.put(name, value);
        }

        private void abnormal(boolean wanted) {
            conditions.add((wanted ? "(" : "NOT (") + source.abnormal + ")");
        }

        private void withoutChart() {
            charts.append("LEFT JOIN patientLabRouting pat ON pat.lab_no = plr.lab_no AND pat.lab_type = plr.lab_type ");
            conditions.add("(pat.demographic_no IS NULL OR pat.demographic_no = 0)");
        }

        private void inChart(int demographicNo) {
            charts.append("JOIN patientLabRouting pat ON pat.lab_no = plr.lab_no AND pat.lab_type = plr.lab_type ");
            where("pat.demographic_no = :demographicNo", "demographicNo", demographicNo);
        }

        private void namedInChart() {
            charts.append("JOIN patientLabRouting pat ON pat.lab_no = plr.lab_no AND pat.lab_type = plr.lab_type "
                    + "JOIN demographic d ON d.demographic_no = pat.demographic_no ");
            named("d.first_name", "d.last_name", "d.hin");
        }

        private void namedInChartOrReport() {
            charts.append("LEFT JOIN patientLabRouting pat ON pat.lab_no = plr.lab_no AND pat.lab_type = plr.lab_type"
                    + " AND pat.demographic_no <> 0 LEFT JOIN demographic d ON d.demographic_no = pat.demographic_no ");
            named("d.first_name", "d.last_name", "d.hin");
            String chart = conditions.removeLast();
            named(source.firstName, source.lastName, source.healthNumber);
            String report = conditions.removeLast();
            conditions.add("((d.demographic_no IS NOT NULL AND " + chart + ") OR (pat.demographic_no IS NULL AND " + report + "))");
        }

        private void named(String first, String last, String healthNumber) {
            conditions.add("(LOWER(COALESCE(" + first + ", '')) LIKE :firstName AND LOWER(COALESCE(" + last
                    + ", '')) LIKE :lastName AND LOWER(COALESCE(" + healthNumber + ", '')) LIKE :healthNumber)");
            values.put("firstName", fragment(filter.firstName()));
            values.put("lastName", fragment(filter.lastName()));
            values.put("healthNumber", fragment(filter.healthNumber()));
        }

        private static String fragment(String text) {
            return "%" + StringUtils.defaultString(text).toLowerCase(Locale.ROOT) + "%";
        }

        private Query query(String select, String tail) {
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string -- constants of Source and this class only; every value is bound below.
            Query query = entityManager.createNativeQuery(select + " FROM providerLabRouting plr " + source.tables + charts // NOSONAR java:S2077 - only constants of Source and this class; every value is bound
                    + "WHERE " + String.join(" AND ", conditions) + tail);
            values.forEach(query::setParameter);
            return query;
        }
    }
}
