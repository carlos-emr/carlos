/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;

import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.report.service.DemographicReportLoader;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Prepared view model for {@code oscarReport/ReportDemographicReport.jsp}, keeping option lists,
 * checkbox state, calendar language allowlisting, and provider-name lookups out of the JSP.
 *
 * @param showScheduleNav      whether schedule-shell top navigation should render
 * @param selectColumns        selectable output column checkboxes
 * @param ageOptions           age comparison dropdown options
 * @param exactAgeChecked      whether exact age radio option is selected
 * @param yearAgeChecked       whether calendar-year age radio option is selected
 * @param rosterStatusOptions  roster status filter checkboxes
 * @param sexOptions           sex filter dropdown options
 * @param providerOptions      provider filter checkboxes with display names
 * @param patientStatusOptions patient status filter checkboxes
 * @param orderByOptions       order-by dropdown options
 * @param resultLimitOptions   result-limit dropdown options
 * @param calendarLanguageFile allowlisted JSCalendar locale script name
 * @param queryName            saved query name input value
 * @param setName              patient set name input value
 * @param startYear            age start input value
 * @param endYear              age end input value
 * @param asofDate             as-of date input value
 * @param firstName            first name filter input value
 * @param lastName             last name filter input value
 * @param demoIds              demographic IDs textarea value
 * @since 2027-01-01
 */
public record DemographicReportViewModel(
        boolean showScheduleNav,
        List<ColumnOption> selectColumns,
        List<SelectOption> ageOptions,
        boolean exactAgeChecked,
        boolean yearAgeChecked,
        List<CheckOption> rosterStatusOptions,
        List<SelectOption> sexOptions,
        List<CheckOption> providerOptions,
        List<CheckOption> patientStatusOptions,
        List<SelectOption> orderByOptions,
        List<SelectOption> resultLimitOptions,
        String calendarLanguageFile,
        String queryName,
        String setName,
        String startYear,
        String endYear,
        String asofDate,
        String firstName,
        String lastName,
        String demoIds) {

    private static final Set<String> ALLOWED_CALENDAR_FILES = Set.of(
            "calendar-en.js", "calendar-es.js", "calendar-fr.js", "calendar-pl.js", "calendar-pt.js");

    private static final List<String> ORDER_BY_VALUES = List.of(
            "Demographic #", "Last Name", "First Name", "Address", "City", "Province",
            "Postal Code", "Phone", "Phone 2", "Year of Birth", "Month of Birth", "Date of Birth",
            "HIN", "Version Code", "Roster Status", "Patient Status", "Date Joined", "Chart #",
            "Provider #", "Sex", "End Date", "Eff. Date", "Pcn indicator", "HC Type",
            "HC Renew Date", "Family Doctor", "Random");

    private static final List<String> RESULT_LIMIT_VALUES = List.of(
            "10", "50", "100", "150", "200", "250", "300");

    public DemographicReportViewModel {
        selectColumns = List.copyOf(selectColumns);
        ageOptions = List.copyOf(ageOptions);
        rosterStatusOptions = List.copyOf(rosterStatusOptions);
        sexOptions = List.copyOf(sexOptions);
        providerOptions = List.copyOf(providerOptions);
        patientStatusOptions = List.copyOf(patientStatusOptions);
        orderByOptions = List.copyOf(orderByOptions);
        resultLimitOptions = List.copyOf(resultLimitOptions);
    }

    /**
     * One selectable output column checkbox with stable DOM id.
     *
     * @param domId   checkbox DOM id
     * @param value   submitted column key
     * @param label   display label
     * @param checked whether the box is checked
     */
    public record ColumnOption(String domId, String value, String label, boolean checked) {
    }

    /**
     * One filter checkbox option.
     *
     * @param value   submitted option value
     * @param label   display label
     * @param checked whether the box is checked
     */
    public record CheckOption(String value, String label, boolean checked) {
    }

    /**
     * One HTML select option.
     *
     * @param value    submitted option value
     * @param label    display label
     * @param selected whether the option is selected
     */
    public record SelectOption(String value, String label, boolean selected) {
    }

    /**
     * Builds the view model from the submitted form, database choices, session provider labels, and locale.
     *
     * @param form            RptDemographicReport2Form current form values
     * @param choices         DemographicReportLoader.Choices available filter choices
     * @param showScheduleNav whether the schedule navigation bar should render
     * @param session         HttpSession current session (may be {@code null})
     * @param locale          Locale response locale (may be {@code null})
     * @return DemographicReportViewModel prepared page model
     */
    public static DemographicReportViewModel build(
            RptDemographicReport2Form form,
            DemographicReportLoader.Choices choices,
            boolean showScheduleNav,
            HttpSession session,
            Locale locale) {
        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        ResourceBundle bundle = LocaleUtils.getBundle(safeLocale);
        String emailLabel = bundle.getString("oscarReport.oscarReportscpbDemo.msgEmail");
        String newsletterLabel = bundle.getString("oscarReport.oscarReportDemoReport.frmNewsletter");
        String calendarLang = bundle.getString("global.javascript.calendar");
        String safeCalendarLang = ALLOWED_CALENDAR_FILES.contains(calendarLang) ? calendarLang : "calendar-en.js";

        String[] selectedColumns = form.getSelect();
        List<ColumnOption> selectColumns = List.of(
                col("select_demographic_no", "demographic_no", "Demographic #", selectedColumns),
                col("select_last_name", "last_name", "Last Name", selectedColumns),
                col("select_first_name", "first_name", "First Name", selectedColumns),
                col("select_address", "address", "Address", selectedColumns),
                col("select_city", "city", "City", selectedColumns),
                col("select_province", "province", "Province", selectedColumns),
                col("select_postal_code", "postal", "Postal Code", selectedColumns),
                col("select_phone", "phone", "Phone", selectedColumns),
                col("select_phone_2", "phone2", "Phone 2", selectedColumns),
                col("select_email", "email", emailLabel, selectedColumns),
                col("select_year_of_birth", "year_of_birth", "Year of Birth", selectedColumns),
                col("select_month_of_birth", "month_of_birth", "Month of Birth", selectedColumns),
                col("select_date_of_birth", "date_of_birth", "Date of Birth", selectedColumns),
                col("select_hin", "hin", "HIN", selectedColumns),
                col("select_ver", "ver", "Version Code", selectedColumns),
                col("select_roster_status", "roster_status", "Roster Status", selectedColumns),
                col("select_patient_status", "patient_status", "Patient Status", selectedColumns),
                col("select_date_joined", "date_joined", "Date Joined", selectedColumns),
                col("select_chart_no", "chart_no", "Chart #", selectedColumns),
                col("select_provider_no", "provider_no", "Provider #", selectedColumns),
                col("select_provider_name", "provider_name", "Provider Name", selectedColumns),
                col("select_sex", "sex", "Sex", selectedColumns),
                col("select_end_date", "end_date", "End Date", selectedColumns),
                col("select_eff_date", "eff_date", "Eff. Date", selectedColumns),
                col("select_pcn_indicator", "pcn_indicator", "Pcn Indicator", selectedColumns),
                col("select_hc_type", "hc_type", "Health Card Type", selectedColumns),
                col("select_hc_renew_date", "hc_renew_date", "HC Renew Date", selectedColumns),
                col("select_family_doctor", "family_doctor", "Family Doctor", selectedColumns),
                col("select_newsletter", "newsletter", newsletterLabel, selectedColumns));

        String age = form.getAge();
        List<SelectOption> ageOptions = List.of(
                new SelectOption("0", "---NO AGE SPECIFIED---", age == null || "0".equals(age)),
                new SelectOption("1", "younger than", "1".equals(age)),
                new SelectOption("2", "older than", "2".equals(age)),
                new SelectOption("3", "equal too", "3".equals(age)),
                new SelectOption("4", "ages between", "4".equals(age)));

        boolean yearAgeChecked = "2".equals(form.getAgeStyle());

        List<CheckOption> rosterOptions = new ArrayList<>();
        if (choices != null && choices.rosterStatuses() != null) {
            for (String status : choices.rosterStatuses()) {
                rosterOptions.add(new CheckOption(status, status, contains(form.getRosterStatus(), status)));
            }
        }

        String sex = form.getSex();
        List<SelectOption> sexOptions = List.of(
                new SelectOption("0", "---NO SEX SPECIFIED---", sex == null || "0".equals(sex)),
                new SelectOption("1", "Female", "1".equals(sex)),
                new SelectOption("2", "Male", "2".equals(sex)));

        Properties providerBean = (session != null && session.getAttribute("providerBean") instanceof Properties props)
                ? props
                : null;
        List<CheckOption> providerOptions = new ArrayList<>();
        if (choices != null && choices.providers() != null) {
            for (String providerNo : choices.providers()) {
                if (providerNo != null && !providerNo.isEmpty()) {
                    String label = providerBean != null ? providerBean.getProperty(providerNo, providerNo) : providerNo;
                    providerOptions.add(new CheckOption(providerNo, label, contains(form.getProviderNo(), providerNo)));
                }
            }
        }

        List<CheckOption> patientStatusOptions = new ArrayList<>();
        if (choices != null && choices.patientStatuses() != null) {
            for (String status : choices.patientStatuses()) {
                patientStatusOptions.add(new CheckOption(status, status, contains(form.getPatientStatus(), status)));
            }
        }

        String orderBy = form.getOrderBy();
        List<SelectOption> orderByOptions = new ArrayList<>(ORDER_BY_VALUES.size() + 1);
        orderByOptions.add(new SelectOption("0", "---NO ORDER---",
                orderBy == null || orderBy.isEmpty() || "0".equals(orderBy)));
        for (String value : ORDER_BY_VALUES) {
            orderByOptions.add(new SelectOption(value, value, value.equals(orderBy)));
        }

        String resultNum = form.getResultNum();
        List<SelectOption> resultLimitOptions = new ArrayList<>(RESULT_LIMIT_VALUES.size() + 1);
        resultLimitOptions.add(new SelectOption("0", "---NO LIMIT---",
                resultNum == null || resultNum.isEmpty() || "0".equals(resultNum)));
        for (String value : RESULT_LIMIT_VALUES) {
            resultLimitOptions.add(new SelectOption(value, value, value.equals(resultNum)));
        }

        return new DemographicReportViewModel(
                showScheduleNav,
                selectColumns,
                ageOptions,
                !yearAgeChecked,
                yearAgeChecked,
                rosterOptions,
                sexOptions,
                providerOptions,
                patientStatusOptions,
                orderByOptions,
                resultLimitOptions,
                safeCalendarLang,
                nullToEmpty(form.getQueryName()),
                nullToEmpty(form.getSetName()),
                nullToEmpty(form.getStartYear()),
                nullToEmpty(form.getEndYear()),
                nullToEmpty(form.getAsofDate()),
                nullToEmpty(form.getFirstName()),
                nullToEmpty(form.getLastName()),
                nullToEmpty(form.getDemoIds()));
    }

    private static ColumnOption col(String domId, String value, String label, String[] selected) {
        return new ColumnOption(domId, value, label, contains(selected, value));
    }

    private static boolean contains(String[] array, String value) {
        if (array == null || value == null) {
            return false;
        }
        for (String entry : array) {
            if (value.equals(entry)) {
                return true;
            }
        }
        return false;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
