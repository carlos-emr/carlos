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
package io.github.carlos_emr.carlos.report.service;

import java.sql.Date;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;

import io.github.carlos_emr.carlos.report.data.AgeMonthsParser;
import io.github.carlos_emr.carlos.report.data.DemographicReportColumns;
import io.github.carlos_emr.carlos.report.data.RptDemographicColumnNames;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * The SQL of one demographic report. Every value of the form is bound. The names of columns come from fixed lists, and
 * a number of months has been read as a number, because an interval cannot be bound.
 */
final class DemographicReportQuery {

    private static final String BIRTH = "DATE_FORMAT(CONCAT(d.year_of_birth,'-',d.month_of_birth,'-',d.date_of_birth),'%Y-%m-%d')";

    private final RptDemographicReport2Form form;
    private final Map<String, Object> values = new HashMap<>();
    private final List<String> conditions = new ArrayList<>();
    private final String sql;

    /** The patients who are with one of the chosen providers now. */
    static DemographicReportQuery now(RptDemographicReport2Form form) {
        return new DemographicReportQuery(form, false, null);
    }

    /**
     * The patients who are with one of the chosen providers now or were at any time before. Each row ends with the number
     * of the patient, for the check of the history that follows, and the limit is not part of the query, because it is
     * for the patients who pass that check.
     *
     * @param day {@code null} if it could not be read; then no earlier period is left out
     */
    static DemographicReportQuery withHistory(RptDemographicReport2Form form, java.util.Date day) {
        return new DemographicReportQuery(form, true, day == null ? null : new Date(day.getTime()));
    }

    private DemographicReportQuery(RptDemographicReport2Form form, boolean history, Date rosterDay) {
        this.form = form;
        age();
        oneOf("d.roster_status", "rosterStatus", form.getRosterStatus(), UnaryOperator.identity());
        oneOf("d.patient_status", "patientStatus", form.getPatientStatus(), UnaryOperator.identity());
        oneOf("d.provider_no", "provider", form.getProviderNo(),
                history ? current -> nowOrBefore(current, rosterDay) : UnaryOperator.identity());
        startsWith("d.last_name", "lastName", form.getLastName());
        startsWith("d.first_name", "firstName", form.getFirstName());
        sex();
        oneOf("d.demographic_no", "demoId", form.getDemographicIds().toArray(), UnaryOperator.identity());
        this.sql = "select " + columns(history) + " from demographic d" + provider(history)
                + (conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions)) + order()
                + (history ? "" : limit());
    }

    String sql() {
        return sql;
    }

    Map<String, Object> values() {
        return values;
    }

    private String columns(boolean history) {
        List<String> columns = new ArrayList<>();
        for (String key : form.getSelect()) {
            columns.add(DemographicReportColumns.projection(key));
        }
        if (history) {
            columns.add("d.demographic_no");
        }
        return String.join(", ", columns);
    }

    private String provider(boolean history) {
        if (!ArrayUtils.contains(form.getSelect(), "provider_name")) {
            return "";
        }
        return (history ? " left" : " inner") + " join provider p on d.provider_no = p.provider_no";
    }

    private void age() {
        String from = form.getStartYear();
        switch (NumberUtils.toInt(form.getAge())) {
            case 1 -> {
                if (isInMonths(from)) {
                    youngerThanMonths(AgeMonthsParser.parseMonths(from));
                } else {
                    age("1".equals(form.getAgeStyle()), "<", "startYear", from);
                }
            }
            case 2 -> {
                if (isInMonths(from)) {
                    atLeastMonths(AgeMonthsParser.parseMonths(from) + 1);
                } else {
                    age(true, ">", "startYear", from);
                }
            }
            case 3 -> {
                if (isInMonths(from)) {
                    atLeastMonths(AgeMonthsParser.parseMonths(from));
                    youngerThanMonths(AgeMonthsParser.parseMonths(from) + 1);
                } else {
                    age("1".equals(form.getAgeStyle()), "=", "startYear", from);
                }
            }
            case 4 -> between(from, form.getEndYear());
            default -> { }
        }
    }

    /** A first limit in years is left out and one in months is part of the span; the second limit is always left out. */
    private void between(String from, String to) {
        AgeMonthsParser.requireDemographicBounds(form.getAge(), from, to);
        boolean exact = !"2".equals(form.getAgeStyle());
        if (isInMonths(from)) {
            atLeastMonths(AgeMonthsParser.parseMonths(from));
        } else {
            age(exact, ">", "startYear", from);
        }
        if (isInMonths(to)) {
            youngerThanMonths(AgeMonthsParser.parseMonths(to));
        } else {
            age(exact, "<", "endYear", to);
        }
    }

    /** @param exact counts the birthday; otherwise only the years are subtracted */
    private void age(boolean exact, String operator, String name, String years) {
        String day = day();
        String age = "YEAR(" + day + ") - d.year_of_birth";
        if (exact) {
            age = "(YEAR(" + day + ") - YEAR(" + BIRTH + ")) - (RIGHT(" + day + ",5) < RIGHT(" + BIRTH + ",5))";
        }
        values.put(name, years);
        conditions.add("( (" + age + ") " + operator + " :" + name + " )");
    }

    /** Completed months, for both styles of the age: a difference of calendar years has no months. */
    private void atLeastMonths(int months) {
        conditions.add("( " + monthsAgo(months) + " >= " + BIRTH + " )");
    }

    private void youngerThanMonths(int months) {
        conditions.add("( " + monthsAgo(months) + " < " + BIRTH + " )");
    }

    private String monthsAgo(int months) {
        return "date_sub(" + day() + ",interval " + months + " month)";
    }

    /** The day of the form on which the patients have the age, or today. */
    private String day() {
        String day = form.getAsofDate();
        if (StringUtils.isBlank(day) || UtilDateUtilities.getDateFromString(day, "yyyy-MM-dd") == null) {
            return "CURRENT_DATE";
        }
        values.put("asofDate", day);
        return ":asofDate";
    }

    /** Whatever is not a number of years has to be a number of months. */
    private static boolean isInMonths(String limit) {
        if (StringUtils.isBlank(limit)) {
            return false;
        }
        try {
            Integer.parseInt(limit);
            return false;
        } catch (NumberFormatException notYears) {
            return true;
        }
    }

    private void oneOf(String column, String name, Object[] wanted, UnaryOperator<String> widen) {
        if (wanted == null || wanted.length == 0) {
            return;
        }
        List<String> alternatives = new ArrayList<>();
        for (int i = 0; i < wanted.length; i++) {
            values.put(name + i, wanted[i]);
            alternatives.add(widen.apply(column + " = :" + name + i));
        }
        conditions.add("( " + String.join(" or ", alternatives) + " )");
    }

    /**
     * Also a patient whom the provider had in an earlier period of the archive. Without this, a patient who has changed
     * the provider since would be missing. A period that cannot cover the day is left out.
     */
    private String nowOrBefore(String current, Date rosterDay) {
        String period = "";
        if (rosterDay != null) {
            values.put("rosterHistoryDate", rosterDay);
            period = " and da.roster_date <= :rosterHistoryDate"
                    + " and (da.roster_termination_date is null or da.roster_termination_date >= :rosterHistoryDate)";
        }
        return "( " + current + " or d.demographic_no in (select da.demographic_no from demographicArchive da"
                + " where da." + StringUtils.removeStart(current, "d.") + period + ") )";
    }

    private void startsWith(String column, String name, String wanted) {
        if (StringUtils.isNotBlank(wanted)) {
            values.put(name, wanted.trim() + "%");
            conditions.add("( " + column + " like :" + name + " )");
        }
    }

    private void sex() {
        switch (NumberUtils.toInt(StringUtils.trim(form.getSex()))) {
            case 1 -> conditions.add("( d.sex = 'F' )");
            case 2 -> conditions.add("( d.sex = 'M' )");
            default -> { }
        }
    }

    private String order() {
        String order = RptDemographicColumnNames.getOrder(form.getOrderBy());
        return order == null ? "" : " order by " + order;
    }

    private String limit() {
        int most = NumberUtils.toInt(form.getResultNum());
        if (most <= 0) {
            return "";
        }
        values.put("limitValue", most);
        return " limit :limitValue";
    }
}
