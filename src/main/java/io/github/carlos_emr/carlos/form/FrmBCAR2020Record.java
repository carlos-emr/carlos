/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.form;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.owasp.encoder.Encode;
import io.github.carlos_emr.SxmlMisc;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.util.UtilMisc;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class FrmBCAR2020Record extends FrmRecord {

    public FrmBCAR2020Record() {
        this.dateFormat = "yyyy/MM/dd";
    }

    //List of global fields that eixst on all pages
    private static List<String> globalFields = Arrays.asList("t_patientSurname", "t_patientGivenName", "t_patientAddress", "t_patientCity", "t_patientProvince", "t_patientPostal", "t_patientPhone", "t_patientHIN",
            "t_patientPhoneWork", "t_patientPhoneCell", "d_confirmedEDD");

    /**
     * The native host needs the chart fields only. Reading the raw date parts avoids
     * GregorianCalendar rolling a partial or impossible imported date into another day.
     * The BC-AR snapshot validates this display text before any age calculation.
     */
    public Properties getChartProperties(LoggedInInfo actor, int demographicNo) {
        setDemographic(actor, demographicNo);
        var props = new Properties();
        props.setProperty("demographic_no", demographic.getDemographicNo().toString());
        String day = StringUtils.trimToEmpty(demographic.getDateOfBirth());
        String month = StringUtils.trimToEmpty(demographic.getMonthOfBirth());
        String year = StringUtils.trimToEmpty(demographic.getYearOfBirth());
        String dob = day.isEmpty() && month.isEmpty() && year.isEmpty() ? ""
                : datePart(day) + "/" + datePart(month) + "/" + year;
        populateChartValues(props, demographicNo, dob);
        return props;
    }

    private static String datePart(String part) {
        return part.matches("[0-9]") ? "0" + part : part;
    }

    private void populateChartValues(Properties props, int demographicNo, String birthDate) {
        //Set custom prop values. Properties refuses null, and these chart fields can be null: NULL in the chart
        //(an imported patient), or a blank province, which Demographic.setProvince turns into null. A missing
        //value is written as "" (issue #4920). getPhone(), getPhone2() and getPronoun() already return "".
        props.setProperty("t_patientSurname", StringUtils.trimToEmpty(demographic.getLastName()));
        props.setProperty("t_patientGivenName", StringUtils.trimToEmpty(demographic.getFirstName()));
        props.setProperty("t_patientHIN", StringUtils.defaultString(demographic.getHin()));
        props.setProperty("t_patientDOB", birthDate);
        Provider p = demographic.getProvider();
        String providerName = "";
        if (p != null) {
            providerName = p.getFormattedName();
        }
        props.setProperty("t_primaryCareProvider", providerName);
        String fd = SxmlMisc.getXmlContent(demographic.getFamilyPhysician(), "fd");
        fd = fd != null ? fd : "";
        props.setProperty("t_familyPhysician", fd);
        props.setProperty("t_patientAddress", StringUtils.defaultString(demographic.getAddress()));
        props.setProperty("t_patientCity", StringUtils.defaultString(demographic.getCity()));
        props.setProperty("t_patientProvince", StringUtils.defaultString(demographic.getProvince()));
        props.setProperty("t_patientPostal", StringUtils.defaultString(demographic.getPostal()));
        props.setProperty("t_patientPhone", demographic.getPhone());
        props.setProperty("t_patientPreferredName", preferredName(demographic.getPrefName(), demographic.getPronoun()));
        props.setProperty("t_patientPhoneWork", demographic.getPhone2());
        String cell = demographicExtDao.getValueForDemoKey(demographicNo, "demo_cell");
        if (cell != null) {
            props.setProperty("t_patientPhoneCell", cell);
        }

        //Currently Unused
        props.setProperty("t_hinVer", StringUtils.defaultString(demographic.getVer()));

        if ("ON".equals(demographic.getHcType())) {
            props.setProperty("t_hinType", "OHIP");
        } else if ("QC".equals(demographic.getHcType())) {
            props.setProperty("t_hinType", "RAMQ");
        } else if ("BC".equals(demographic.getHcType())) {
            props.setProperty("t_hinType", "PHN");
        } else {
            props.setProperty("t_hinType", "OTHER");
        }
    }

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID) throws SQLException {
        return getFormRecord(loggedInInfo, demographicNo, existingID, 1);
    }

    public Properties getFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int existingID, int pageNo) throws SQLException {
        Properties props = new Properties();
        FormBCAR2020DataDao bcar2020DataDao = SpringUtils.getBean(FormBCAR2020DataDao.class);
        FormBCAR2020TextDao bcar2020TextDao = SpringUtils.getBean(FormBCAR2020TextDao.class);
        // Regular data elements are stored as FormBCAR2020Data
        // Large text blobs are stored as FormBCAR2020Text
        List<FormBCAR2020Data> records = new ArrayList<>();
        List<FormBCAR2020Text> textRecords = new ArrayList<>();
        Date dob = null;

        if (existingID <= 0) {
            //Set default prop values
            this.setDemoProperties(loggedInInfo, demographicNo, props);

            populateChartValues(props, demographicNo, UtilDateUtilities.DateToString(date, "dd/MM/yyyy"));

        } else {
            // The pages and print name the patient and the stored form separately.
            requireFormOfPatient(SpringUtils.getBean(FormBCAR2020Dao.class), existingID, demographicNo);
            records.addAll(bcar2020DataDao.findFieldsForPage(existingID, pageNo));
            textRecords.addAll(bcar2020TextDao.findFieldsForPage(existingID, pageNo));
            props = getRecordValuesAsProperties(records, textRecords);

            // Reset certain fields every time, specifically the Patient Surname/GivenName/HIN and DOB 
            // PHSA did not want these to be "editable" and should stay in sync with the master demographic
            this.setDemoProperties(loggedInInfo, demographicNo, props);

            props.setProperty("t_patientSurname", StringUtils.trimToEmpty(demographic.getLastName()));
            props.setProperty("t_patientGivenName", StringUtils.trimToEmpty(demographic.getFirstName()));
            props.setProperty("t_patientHIN", StringUtils.defaultString(demographic.getHin()));
            dob = UtilDateUtilities.calcDate(demographic.getYearOfBirth(), demographic.getMonthOfBirth(), demographic.getDateOfBirth());
            props.setProperty("t_patientDOB", UtilDateUtilities.DateToString(dob, "dd/MM/yyyy"));
        }

        if (props.getProperty("pg" + pageNo + "_formDate") == null) {
            props.setProperty("pg" + pageNo + "_formDate", UtilDateUtilities.DateToString(new Date(), dateFormat));
        }

        return props;
    }

    /** The preferred name and pronoun as "name / pronoun", leaving out whichever is missing (not " / " or "null"). */
    static String preferredName(String prefName, String pronoun) {
        return Stream.of(prefName, pronoun)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.joining(" / "));
    }

    static final String RETIRED_SAVE_MESSAGE =
            "Legacy BCAR 2020 saving is unavailable; reopen the BC Antenatal Record to save.";

    /**
     * Refuses the retired generic save path. BCAR 2020 saves must use
     * {@link FrmBCAR20202Action}, which persists a new form version transactionally.
     *
     * @throws SQLException always, before submitted clinical fields are read or logged
     */
    @Deprecated
    @Override
    public int saveFormRecord(Properties props) throws SQLException {
        throw new SQLException(RETIRED_SAVE_MESSAGE);
    }

    public String findActionValue(String submit) throws SQLException {
        return ((new FrmRecordHelp()).findActionValue(submit));
    }

    public String createActionURL(String where, String action, String demoId, String formId) throws SQLException {
        return ((new FrmRecordHelp()).createActionURL(where, action, demoId, formId));
    }

    private Properties getRecordValuesAsProperties(List<FormBCAR2020Data> records, List<FormBCAR2020Text> textRecords) {
        Properties properties = new Properties();
        if (records != null) {
            for (FormBCAR2020Data record : records) {
                properties.setProperty(record.getField(), record.getValue());
            }
        }
        if (textRecords != null) {
            for (FormBCAR2020Text textRecord : textRecords) {
                properties.setProperty(textRecord.getField(), textRecord.getValue());
            }
        }
        return properties;
    }

    public Boolean isGlobalField(String fieldName) {
        return isGlobalFieldName(fieldName);
    }

    /**
     * Classifies legacy storage names so the native layout can select the correct page coordinate.
     *
     * @param fieldName String legacy field name without a display suffix
     * @return boolean {@code true} when the answer is stored once on page zero and shared across pages
     */
    public static boolean isGlobalFieldName(String fieldName) {
        return globalFields.contains(fieldName);
    }

    public String createToggleOption(Properties props, String fieldName, String description) {
        return createToggleOption(props, fieldName, description, Locale.getDefault());
    }

    public String createToggleOption(Properties props, String fieldName, String description, Locale locale) {
        String resolvedDescription = resolveLabel(description, locale);
        return "<tr><td>\n" +
                "<input type=\"checkbox\" name=\"c_" + fieldName + "No\" " + Encode.forHtmlAttribute(props.getProperty("c_" + fieldName + "No", "").equals("X") ? "checked" : "") + " />\n" +
                "</td><td>\n" +
                "<input type=\"checkbox\" name=\"c_" + fieldName + "Yes\" " + Encode.forHtmlAttribute(props.getProperty("c_" + fieldName + "Yes", "").equals("X") ? "checked" : "") + " />\n" +
                "</td><td>\n" +
                "<div class=\"divFlex\">\n" +
                "" + resolvedDescription + "\n" +
                "<input type=\"text\" name=\"t_" + fieldName + "Details\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_" + fieldName + "Details", "")) + "\" />\n" +
                "</div></td></tr>";
    }

    private String resolveLabel(String keyOrText, Locale locale) {
        if (keyOrText == null || keyOrText.isEmpty()) {
            return "";
        }
        if (!keyOrText.startsWith("form.") && !keyOrText.startsWith("global.")) {
            return keyOrText;
        }
        try {
            return ResourceBundle.getBundle("oscarResources", locale == null ? Locale.getDefault() : locale)
                    .getString(keyOrText);
        } catch (MissingResourceException ex) {
            return keyOrText;
        }
    }

    /**
     * One row of section 17 (prenatal visits) on page 2. The calendar image is addressed relative to the page's
     * {@code <base href="<context>/">}; "../images/cal.gif" resolved outside the application (issue #4919).
     */
    public String createPrenatalVisitRow(Properties props, String rowCount) {
        String row = "<tr>\n" +
                "<td>\n" +
                "    <div class=\"div-center\">\n" +
                "        <input type=\"text\" id=\"d_prenatalVisitDate" + rowCount + "\" name=\"d_prenatalVisitDate" + rowCount + "\" title=\"17. Prenatal Visit Line " + rowCount + " - Visit Date\" size=\"9\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("d_prenatalVisitDate" + rowCount, "")) + "\" />\n" +
                "        <img src=\"images/cal.gif\" id=\"d_prenatalVisitDate" + rowCount + "_cal\">\n" +
                "    </div>\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitGA" + rowCount + "\" title=\"17. Prenatal Visit Line " + rowCount + " - GA\" class=\"calcField\" size=\"8\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitGA" + rowCount, "")) + "\" onDblClick=\"getGAByFieldDate('t_prenatalVisitGA" + rowCount + "', 'd_confirmedEDD', 'd_prenatalVisitDate" + rowCount + "')\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitBP" + rowCount + "\" class=\"text-style\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitBP" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitUrine" + rowCount + "\" class=\"text-style\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitUrine" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" title=\"Enter a value in pounds(lbs) then double click to convert to kilograms(kg)\" name=\"t_prenatalVisitWt" + rowCount + "\" class=\"calcField\" size=\"10\" maxlength=\"150\" onDblClick=\"wtEnglish2Metric(this)\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitWt" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitFundus" + rowCount + "\" class=\"text-style\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitFundus" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitFHR" + rowCount + "\" class=\"text-style\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitFHR" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitFM" + rowCount + "\" class=\"text-style\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitFM" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitPosition" + rowCount + "\" class=\"text-style\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitPosition" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitComments" + rowCount + "\" class=\"text-style\" size=\"30\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitComments" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitNextVisit" + rowCount + "\" class=\"text-style\" size=\"10\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitNextVisit" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "<td>\n" +
                "    <input type=\"text\" name=\"t_prenatalVisitInitials" + rowCount + "\" class=\"text-style\" size=\"3\" maxlength=\"150\" value=\"" + UtilMisc.htmlEscape(props.getProperty("t_prenatalVisitInitials" + rowCount, "")) + "\" />\n" +
                "</td>\n" +
                "</tr>";
        return row;
    }

    /**
     * Refuses a stored BC-AR 2020 form (formId above 0) that is not this patient's; 0 is a new, empty form. Every
     * reader of a stored form goes through it: the pages and print through {@link #getFormRecord}, and save, which
     * copies the earlier version's rows.
     */
    static void requireFormOfPatient(FormBCAR2020Dao formDao, int formId, int demographicNo) {
        if (formId <= 0) {
            return;
        }
        FormBCAR2020 form = formDao.find(formId);
        if (form == null || form.getDemographicNo() == null || form.getDemographicNo() != demographicNo) {
            throw new SecurityException("BC-AR 2020 form is not this patient's");
        }
    }
}
