/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/add-form-personal.jsp, add-form-clinical.jsp,
 * edit-form-personal.jsp, and edit-form-clinical.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.ListIterator;
import java.util.Locale;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.commn.Gender;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.demographic.DemographicCustomFieldSelect;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;

/**
 * Shared immutable option and custom-field builders for the Master Record add and edit view models.
 *
 * @since 2027-01-01
 */
public final class DemographicFormSupport {

    private static final int REF_DOC_SHORT_LEN = 20;

    private static final String[][] DEFAULT_PROVINCES = {
            {"AB", "AB-Alberta"},
            {"BC", "BC-British Columbia"},
            {"MB", "MB-Manitoba"},
            {"NB", "NB-New Brunswick"},
            {"NL", "NL-Newfoundland & Labrador"},
            {"NT", "NT-Northwest Territory"},
            {"NS", "NS-Nova Scotia"},
            {"NU", "NU-Nunavut"},
            {"ON", "ON-Ontario"},
            {"PE", "PE-Prince Edward Island"},
            {"QC", "QC-Quebec"},
            {"SK", "SK-Saskatchewan"},
            {"YT", "YT-Yukon"},
            {"US", "US resident"},
            {"US-AK", "US-AK-Alaska"},
            {"US-AL", "US-AL-Alabama"},
            {"US-AR", "US-AR-Arkansas"},
            {"US-AZ", "US-AZ-Arizona"},
            {"US-CA", "US-CA-California"},
            {"US-CO", "US-CO-Colorado"},
            {"US-CT", "US-CT-Connecticut"},
            {"US-CZ", "US-CZ-Canal Zone"},
            {"US-DC", "US-DC-District Of Columbia"},
            {"US-DE", "US-DE-Delaware"},
            {"US-FL", "US-FL-Florida"},
            {"US-GA", "US-GA-Georgia"},
            {"US-GU", "US-GU-Guam"},
            {"US-HI", "US-HI-Hawaii"},
            {"US-IA", "US-IA-Iowa"},
            {"US-ID", "US-ID-Idaho"},
            {"US-IL", "US-IL-Illinois"},
            {"US-IN", "US-IN-Indiana"},
            {"US-KS", "US-KS-Kansas"},
            {"US-KY", "US-KY-Kentucky"},
            {"US-LA", "US-LA-Louisiana"},
            {"US-MA", "US-MA-Massachusetts"},
            {"US-MD", "US-MD-Maryland"},
            {"US-ME", "US-ME-Maine"},
            {"US-MI", "US-MI-Michigan"},
            {"US-MN", "US-MN-Minnesota"},
            {"US-MO", "US-MO-Missouri"},
            {"US-MS", "US-MS-Mississippi"},
            {"US-MT", "US-MT-Montana"},
            {"US-NC", "US-NC-North Carolina"},
            {"US-ND", "US-ND-North Dakota"},
            {"US-NE", "US-NE-Nebraska"},
            {"US-NH", "US-NH-New Hampshire"},
            {"US-NJ", "US-NJ-New Jersey"},
            {"US-NM", "US-NM-New Mexico"},
            {"US-NU", "US-NU-Nunavut"},
            {"US-NV", "US-NV-Nevada"},
            {"US-NY", "US-NY-New York"},
            {"US-OH", "US-OH-Ohio"},
            {"US-OK", "US-OK-Oklahoma"},
            {"US-OR", "US-OR-Oregon"},
            {"US-PA", "US-PA-Pennsylvania"},
            {"US-PR", "US-PR-Puerto Rico"},
            {"US-RI", "US-RI-Rhode Island"},
            {"US-SC", "US-SC-South Carolina"},
            {"US-SD", "US-SD-South Dakota"},
            {"US-TN", "US-TN-Tennessee"},
            {"US-TX", "US-TX-Texas"},
            {"US-UT", "US-UT-Utah"},
            {"US-VA", "US-VA-Virginia"},
            {"US-VI", "US-VI-Virgin Islands"},
            {"US-VT", "US-VT-Vermont"},
            {"US-WA", "US-WA-Washington"},
            {"US-WI", "US-WI-Wisconsin"},
            {"US-WV", "US-WV-West Virginia"},
            {"US-WY", "US-WY-Wyoming"}
    };

    private DemographicFormSupport() {
    }

    /** One option in a standard HTML select list. */
    public record SelectOption(String value, String label, boolean selected) {
    }

    /** One referral doctor option with its billing number metadata. */
    public record ReferralDoctorOption(String value, String label, String referralNo, boolean selected) {
    }

    /** One split date triplet (empty strings when unset). */
    public record DateParts(String year, String month, String day) {
        /** Empty date triplet. */
        public static final DateParts EMPTY = new DateParts("", "", "");
    }

    /** One rendered option inside a structured custom-field select control. */
    public record CustomOption(String value, String label, boolean hasValueAttr, boolean selected, boolean disabled) {
    }

    /** One option group (or ungrouped run) inside a structured custom-field select control. */
    public record CustomOptionGroup(String label, boolean grouped, List<CustomOption> options) {
        /** Copies option list for immutability. */
        public CustomOptionGroup {
            options = List.copyOf(options);
        }
    }

    /** Structured representation of one custom-field HTML control from {@code demographicExtForm}. */
    public record CustomControl(
            String kind,
            String name,
            String id,
            String cssClass,
            String inputType,
            String value,
            String title,
            String placeholder,
            String size,
            String maxlength,
            String rows,
            String cols,
            boolean multiple,
            boolean disabled,
            boolean readonly,
            boolean required,
            boolean checked,
            List<CustomOptionGroup> groups) {
        /** Copies option groups for immutability. */
        public CustomControl {
            groups = List.copyOf(groups);
        }
    }

    /** One configured custom extension field cell. */
    public record CustomField(
            String label,
            String key,
            String savedValue,
            boolean templateMode,
            List<CustomControl> controls) {
        /** Copies controls for immutability. */
        public CustomField {
            controls = List.copyOf(controls);
        }
    }

    /** One row pairing up to two configured custom extension fields. */
    public record CustomFieldRow(CustomField first, CustomField second, boolean hasSecond) {
    }

    /** Builds province or health card options from {@link ProvinceNames} or built-in defaults. */
    public static List<SelectOption> provinceOptions(ProvinceNames provinceNames, String selectedCode) {
        String target = StringUtils.defaultString(selectedCode);
        List<SelectOption> options = new ArrayList<>();
        if (provinceNames != null && provinceNames.isDefined()) {
            ListIterator<?> iterator = provinceNames.listIterator();
            while (iterator.hasNext()) {
                String code = String.valueOf(iterator.next());
                String label = iterator.hasNext() ? String.valueOf(iterator.next()) : code;
                options.add(new SelectOption(code, label, code.equals(target)));
            }
        } else {
            for (String[] entry : DEFAULT_PROVINCES) {
                options.add(new SelectOption(entry[0], entry[1], entry[0].equals(target)));
            }
        }
        return options;
    }

    /** Builds localized sex dropdown options matching {@link Gender#values()}. */
    public static List<SelectOption> genderOptions(Locale locale, String selectedSex) {
        String target = StringUtils.defaultString(selectedSex).toUpperCase(Locale.ROOT);
        List<SelectOption> options = new ArrayList<>();
        for (Gender gender : Gender.values()) {
            String name = gender.name();
            String label = DemographicEditHelper.getGenderDisplayText(locale, name);
            options.add(new SelectOption(name, label, name.equals(target)));
        }
        return options;
    }

    /** Builds referral doctor dropdown options from specialists with non-empty referral numbers. */
    public static List<ReferralDoctorOption> referralDoctorOptions(
            List<ProfessionalSpecialist> specialists,
            String selectedReferralNo,
            boolean shortenLabel) {
        List<ReferralDoctorOption> options = new ArrayList<>();
        if (specialists == null) {
            return options;
        }
        for (ProfessionalSpecialist specialist : specialists) {
            if (specialist == null || StringUtils.isEmpty(specialist.getReferralNo())) {
                continue;
            }
            String full = specialist.getLastName() + "," + specialist.getFirstName();
            String label = shortenLabel ? Misc.getShortStr(full, "", REF_DOC_SHORT_LEN) : full;
            options.add(new ReferralDoctorOption(
                    full,
                    label,
                    specialist.getReferralNo(),
                    specialist.getReferralNo().equals(selectedReferralNo)));
        }
        return options;
    }

    /** Formats a {@link Date} into zero-padded year, month, and day strings. */
    public static DateParts dateParts(Date date) {
        if (date == null) {
            return DateParts.EMPTY;
        }
        GregorianCalendar cal = new GregorianCalendar();
        cal.setTime(date);
        DecimalFormat yearFmt = new DecimalFormat("0000");
        DecimalFormat partFmt = new DecimalFormat("00");
        return new DateParts(
                yearFmt.format(cal.get(Calendar.YEAR)),
                partFmt.format(cal.get(Calendar.MONTH) + 1),
                partFmt.format(cal.get(Calendar.DAY_OF_MONTH)));
    }

    /**
     * Parses pipe-delimited {@code demographicExt} and optional {@code demographicExtForm} templates
     * into structured rows so JSPs render fully encoded form controls with zero raw HTML output.
     *
     * @param extNames String {@code demographicExt} property value
     * @param extForm String {@code demographicExtForm} property value (nullable)
     * @param savedValues Map of saved {@code demographicExt} values (nullable for registration)
     * @return List of paired custom-field rows
     */
    public static List<CustomFieldRow> customFieldRows(
            String extNames,
            String extForm,
            Map<String, String> savedValues) {
        if (StringUtils.isBlank(extNames)) {
            return List.of();
        }
        String[] labels = extNames.split("\\|");
        boolean hasTemplates = extForm != null;
        String[] templates = hasTemplates ? extForm.split("\\|") : null;
        List<CustomFieldRow> rows = new ArrayList<>();
        for (int i = 0; i < labels.length; i += 2) {
            CustomField first = buildCustomField(
                    labels[i],
                    hasTemplates && i < templates.length ? templates[i] : null,
                    hasTemplates,
                    savedValues);
            boolean hasSecond = (i + 1) < labels.length;
            CustomField second = hasSecond
                    ? buildCustomField(
                            labels[i + 1],
                            hasTemplates && (i + 1) < templates.length ? templates[i + 1] : null,
                            hasTemplates,
                            savedValues)
                    : null;
            rows.add(new CustomFieldRow(first, second, hasSecond));
        }
        return rows;
    }

    private static CustomField buildCustomField(
            String label,
            String template,
            boolean hasTemplates,
            Map<String, String> savedValues) {
        String key = label.replace(' ', '_');
        String rawSaved = savedValues == null ? null : savedValues.get(key);
        String saved = StringUtils.trimToEmpty(rawSaved);
        if (!hasTemplates || template == null) {
            return new CustomField(label, key, saved, false, List.of());
        }
        String marked = DemographicCustomFieldSelect.containsSelect(template)
                ? DemographicCustomFieldSelect.markSaved(template, rawSaved)
                : template;
        Document doc = Parser.htmlParser().parseInput(marked, "");
        List<CustomControl> controls = new ArrayList<>();
        for (Element element : doc.body().children()) {
            controls.add(toControl(element, rawSaved));
        }
        if (controls.isEmpty() && StringUtils.isNotBlank(doc.body().text())) {
            controls.add(new CustomControl("text", "", "", "", "", doc.body().text(), "", "", "", "", "", "",
                    false, false, false, false, false, List.of()));
        }
        return new CustomField(label, key, saved, true, controls);
    }

    private static CustomControl toControl(Element element, String rawSaved) {
        String tag = element.normalName();
        String saved = StringUtils.trimToEmpty(rawSaved);
        if ("select".equals(tag)) {
            return new CustomControl(
                    "select",
                    element.attr("name"),
                    element.attr("id"),
                    element.attr("class"),
                    "",
                    "",
                    element.attr("title"),
                    "",
                    element.attr("size"),
                    "",
                    "",
                    "",
                    element.hasAttr("multiple"),
                    element.hasAttr("disabled"),
                    false,
                    element.hasAttr("required"),
                    false,
                    readGroups(element));
        }
        if ("input".equals(tag)) {
            String value = element.hasAttr("value") ? element.attr("value") : "";
            if (rawSaved != null && value.isEmpty() && !"checkbox".equalsIgnoreCase(element.attr("type"))
                    && !"radio".equalsIgnoreCase(element.attr("type"))) {
                value = saved;
            }
            return new CustomControl(
                    "input",
                    element.attr("name"),
                    element.attr("id"),
                    element.attr("class"),
                    element.attr("type"),
                    value,
                    element.attr("title"),
                    element.attr("placeholder"),
                    element.attr("size"),
                    element.attr("maxlength"),
                    "",
                    "",
                    false,
                    element.hasAttr("disabled"),
                    element.hasAttr("readonly"),
                    element.hasAttr("required"),
                    element.hasAttr("checked"),
                    List.of());
        }
        if ("textarea".equals(tag)) {
            String content = element.text();
            if (rawSaved != null && content.isEmpty()) {
                content = saved;
            }
            return new CustomControl(
                    "textarea",
                    element.attr("name"),
                    element.attr("id"),
                    element.attr("class"),
                    "",
                    content,
                    element.attr("title"),
                    element.attr("placeholder"),
                    "",
                    element.attr("maxlength"),
                    element.attr("rows"),
                    element.attr("cols"),
                    false,
                    element.hasAttr("disabled"),
                    element.hasAttr("readonly"),
                    element.hasAttr("required"),
                    false,
                    List.of());
        }
        return new CustomControl("text", "", "", "", "", element.text(), "", "", "", "", "", "",
                false, false, false, false, false, List.of());
    }

    private static List<CustomOptionGroup> readGroups(Element select) {
        List<CustomOptionGroup> groups = new ArrayList<>();
        List<CustomOption> ungrouped = new ArrayList<>();
        for (Element child : select.children()) {
            if ("optgroup".equals(child.normalName())) {
                if (!ungrouped.isEmpty()) {
                    groups.add(new CustomOptionGroup("", false, ungrouped));
                    ungrouped = new ArrayList<>();
                }
                List<CustomOption> groupOptions = new ArrayList<>();
                for (Element opt : child.select("> option")) {
                    groupOptions.add(toOption(opt));
                }
                groups.add(new CustomOptionGroup(child.attr("label"), true, groupOptions));
            } else if ("option".equals(child.normalName())) {
                ungrouped.add(toOption(child));
            }
        }
        if (!ungrouped.isEmpty()) {
            groups.add(new CustomOptionGroup("", false, ungrouped));
        }
        return groups;
    }

    private static CustomOption toOption(Element opt) {
        return new CustomOption(
                opt.attr("value"),
                opt.text(),
                opt.hasAttr("value"),
                opt.hasAttr("selected"),
                opt.hasAttr("disabled"));
    }
}
