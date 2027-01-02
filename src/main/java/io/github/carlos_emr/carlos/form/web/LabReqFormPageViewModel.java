/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

/**
 * Immutable view model for the Ontario laboratory requisition pages ({@code formlabreq},
 * {@code formlabreq07}, and {@code formlabreq10}).
 *
 * @param formClass            form class name ({@code LabReq}, {@code LabReq07}, or {@code LabReq10})
 * @param link                 target JSP filename returned to after saving
 * @param demoNo               patient demographic ID
 * @param formId               saved form revision ID, or {@code 0} for a new requisition
 * @param provNo               provider number from request parameter {@code provNo}
 * @param readOnly             whether save actions are suppressed
 * @param viewOnly             whether the page renders in view mode
 * @param labType              optional preset {@code labType} request parameter
 * @param showPhoWarning       whether to display the Public Health Ontario forms reminder banner
 * @param values               immutable map of prepared form values keyed by column name
 * @param warnings             immutable list of clinician review warning messages
 * @param coverageConflict     whether a reopened requisition has a blocking payment-coverage conflict
 * @param birthDateMissing     whether the patient birth date is missing or incomplete
 * @param patientLastName      parsed surname portion of {@code patientName}
 * @param patientFirstName     parsed given-name portion of {@code patientName}
 * @param patientBirthYear     parsed birth year component
 * @param patientBirthMth      parsed birth month component
 * @param patientBirthDay      parsed birth day component
 * @param showFamilyPhysician  whether the family physician block is displayed
 * @param familyPhysicianLabel display heading for the family physician block
 * @param additionalInfo       prepared value for the {@code aci} textarea
 * @param chartNoHiddenValue   hidden {@code patientChartNo} input value including label when enabled
 * @param defaultDateSigned    stored {@code b_dateSigned} or today's date in {@code yyyy-MM-dd}
 * @param defaultClinic        default clinic letterhead details for {@code formlabreq10}
 * @param letterheadOptions    ordered provider/program letterhead options for {@code formlabreq10}
 * @param letterhead           JSON-serializable letterhead lookup payload for {@code carlosLabReqForm.js}
 * @since 2027-01-01
 */
public record LabReqFormPageViewModel(
        String formClass,
        String link,
        int demoNo,
        int formId,
        String provNo,
        boolean readOnly,
        boolean viewOnly,
        String labType,
        boolean showPhoWarning,
        Map<String, String> values,
        List<String> warnings,
        boolean coverageConflict,
        boolean birthDateMissing,
        String patientLastName,
        String patientFirstName,
        String patientBirthYear,
        String patientBirthMth,
        String patientBirthDay,
        boolean showFamilyPhysician,
        String familyPhysicianLabel,
        String additionalInfo,
        String chartNoHiddenValue,
        String defaultDateSigned,
        ClinicInfo defaultClinic,
        List<LetterheadOption> letterheadOptions,
        LetterheadConfig letterhead) {

    public LabReqFormPageViewModel {
        formClass = StringUtils.defaultString(formClass);
        link = StringUtils.defaultString(link);
        provNo = StringUtils.defaultString(provNo);
        labType = StringUtils.defaultString(labType);
        values = values == null ? Map.of() : Map.copyOf(values);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        patientLastName = StringUtils.defaultString(patientLastName);
        patientFirstName = StringUtils.defaultString(patientFirstName);
        patientBirthYear = StringUtils.defaultString(patientBirthYear);
        patientBirthMth = StringUtils.defaultString(patientBirthMth);
        patientBirthDay = StringUtils.defaultString(patientBirthDay);
        familyPhysicianLabel = StringUtils.defaultString(familyPhysicianLabel);
        additionalInfo = StringUtils.defaultString(additionalInfo);
        chartNoHiddenValue = StringUtils.defaultString(chartNoHiddenValue);
        defaultDateSigned = StringUtils.defaultString(defaultDateSigned);
        defaultClinic = defaultClinic == null ? ClinicInfo.EMPTY : defaultClinic;
        letterheadOptions = letterheadOptions == null ? List.of() : List.copyOf(letterheadOptions);
        letterhead = letterhead == null ? LetterheadConfig.EMPTY : letterhead;
    }

    /**
     * Returns {@code "checked"} when the stored checkbox column is checked, otherwise {@code ""}.
     *
     * @param column String column key
     * @return String {@code "checked"} or {@code ""}
     */
    public String checked(String column) {
        return FormPageAssemblerSupport.checkedAttr(values, column);
    }

    /**
     * Clinic metadata displayed for the default letterhead option on {@code formlabreq10}.
     *
     * @param name     clinic display name
     * @param address  street address
     * @param city     city name
     * @param province province code/name
     * @param postal   postal code
     */
    public record ClinicInfo(String name, String address, String city, String province, String postal) {
        public static final ClinicInfo EMPTY = new ClinicInfo("", "", "", "", "");

        public ClinicInfo {
            name = StringUtils.defaultString(name);
            address = StringUtils.defaultString(address);
            city = StringUtils.defaultString(city);
            province = StringUtils.defaultString(province);
            postal = StringUtils.defaultString(postal);
        }
    }

    /**
     * Address entry placed in the {@code formlabreq10} client-side letterhead lookup table.
     *
     * @param address  street or formatted program address
     * @param city     city name
     * @param province province code/name
     * @param postal   postal code
     */
    public record LetterheadAddress(String address, String city, String province, String postal) {
        public LetterheadAddress {
            address = StringUtils.defaultString(address);
            city = StringUtils.defaultString(city);
            province = StringUtils.defaultString(province);
            postal = StringUtils.defaultString(postal);
        }
    }

    /**
     * Single option rendered inside the {@code formlabreq10} letterhead selector.
     *
     * @param value    submitted option value (provider number or {@code prog_<id>})
     * @param label    display label
     * @param selected whether this option is preselected
     */
    public record LetterheadOption(String value, String label, boolean selected) {
        public LetterheadOption {
            value = StringUtils.defaultString(value);
            label = StringUtils.defaultString(label);
        }
    }

    /**
     * Client-side JSON payload serialized onto the {@code formlabreq10} form element.
     *
     * @param clinic  default clinic letterhead details
     * @param entries address lookup map keyed by {@code prov_<providerNo>} or {@code prog_<id>}
     */
    public record LetterheadConfig(ClinicInfo clinic, Map<String, LetterheadAddress> entries) {
        public static final LetterheadConfig EMPTY = new LetterheadConfig(ClinicInfo.EMPTY, Map.of());

        public LetterheadConfig {
            clinic = clinic == null ? ClinicInfo.EMPTY : clinic;
            entries = entries == null ? Map.of() : Map.copyOf(entries);
        }
    }
}
