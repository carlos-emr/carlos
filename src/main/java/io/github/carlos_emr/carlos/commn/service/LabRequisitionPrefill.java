/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.commn.service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Date;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * Builds the initial properties for a new Ontario laboratory requisition (2007 or 2010 edition)
 * from demographic, clinic, and provider records without depending on legacy {@code FrmLabReq*}
 * record classes.
 *
 * @since 2027-01-02
 */
public final class LabRequisitionPrefill {

    private static final String SPECIALTY_START = "<xml_p_specialty_code>";
    private static final String SPECIALTY_END = "</xml_p_specialty_code>";
    private static final String DEFAULT_SPECIALTY_CODE = "00";
    private static final String PRACTITIONER_PREFIX = "0000-";

    private final DemographicManager demographicManager;
    private final ClinicDAO clinicDao;
    private final ProviderDao providerDao;

    /**
     * Creates a prefill builder backed by the given Spring-managed collaborators.
     *
     * @param demographicManager DemographicManager used to load patient demographics
     * @param clinicDao          ClinicDAO used to load local clinic metadata
     * @param providerDao        ProviderDao used to load ordering and MRP provider details
     */
    public LabRequisitionPrefill(DemographicManager demographicManager, ClinicDAO clinicDao, ProviderDao providerDao) {
        this.demographicManager = demographicManager;
        this.clinicDao = clinicDao;
        this.providerDao = providerDao;
    }

    /**
     * Builds the prefilled property map for a new (unsaved) Ontario lab requisition.
     *
     * @param loggedInInfo  LoggedInInfo current authenticated session context
     * @param demographicNo int patient demographic number
     * @param provNo        String ordering provider number
     * @param of2007        boolean {@code true} for the 2007 edition, {@code false} for the 2010 edition
     * @return Properties prefilled requisition fields, never {@code null}
     */
    public Properties prefill(LoggedInInfo loggedInInfo, int demographicNo, String provNo, boolean of2007) {
        Properties props = new Properties();
        CarlosProperties carlosProps = CarlosProperties.getInstance();

        putDemographicFields(loggedInInfo, demographicNo, of2007, props, carlosProps);
        putClinicFields(props);
        if (of2007) {
            putProviderFields2007(props, provNo, carlosProps);
        } else {
            putProviderFields2010(props, provNo, carlosProps);
        }
        return props;
    }

    private void putDemographicFields(LoggedInInfo loggedInInfo, int demographicNo, boolean of2007,
                                      Properties props, CarlosProperties carlosProps) {
        Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
        if (demographic == null) {
            return;
        }
        Integer id = demographic.getDemographicNo();
        props.setProperty("demographic_no", String.valueOf(id != null ? id : demographicNo));
        props.setProperty("patientName",
                StringUtils.defaultString(demographic.getLastName()) + ", " + StringUtils.defaultString(demographic.getFirstName()));

        String uhipStatus = carlosProps.getProperty("demo_uhip_status", "");
        if (!uhipStatus.isEmpty() && uhipStatus.equals(demographic.getRosterStatus())) {
            props.setProperty("healthNumber",
                    LocaleUtils.getMessage(Locale.getDefault(), "encounter.form.uhipLbl")
                            + StringUtils.trimToEmpty(demographic.getChartNo()));
            props.setProperty("version", "");
        } else {
            props.setProperty("healthNumber", StringUtils.trimToEmpty(demographic.getHin()));
            props.setProperty("version", StringUtils.trimToEmpty(demographic.getVer()));
        }

        props.setProperty("hcType", StringUtils.trimToEmpty(demographic.getHcType()));
        props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
        props.setProperty("birthDate",
                birthDate(demographic.getYearOfBirth(), demographic.getMonthOfBirth(), demographic.getDateOfBirth()));
        props.setProperty("phoneNumber", StringUtils.trimToEmpty(demographic.getPhone()));
        props.setProperty("patientAddress", StringUtils.trimToEmpty(demographic.getAddress()));
        props.setProperty("patientCity", StringUtils.trimToEmpty(demographic.getCity()));
        props.setProperty("patientPC", StringUtils.trimToEmpty(demographic.getPostal()));
        props.setProperty("province", StringUtils.trimToEmpty(demographic.getProvince()));

        String sex = StringUtils.trimToEmpty(demographic.getSex());
        if (!of2007) {
            String marker = sexMarker(sex);
            if (marker != null) {
                props.setProperty(marker, "on");
            }
        }
        props.setProperty("sex", sex);
        props.setProperty("demoProvider", StringUtils.trimToEmpty(demographic.getProviderNo()));
        props.setProperty("patientChartNo", StringUtils.trimToEmpty(demographic.getChartNo()));
    }

    private void putClinicFields(Properties props) {
        Clinic clinic = clinicDao.getClinic();
        if (clinic == null) {
            return;
        }
        props.setProperty("clinicName", StringUtils.defaultString(clinic.getClinicName()));
        props.setProperty("clinicProvince", StringUtils.defaultString(clinic.getClinicProvince()));
        props.setProperty("clinicAddress", StringUtils.defaultString(clinic.getClinicAddress()));
        props.setProperty("clinicCity", StringUtils.defaultString(clinic.getClinicCity()));
        props.setProperty("clinicPC", StringUtils.defaultString(clinic.getClinicPostal()));
    }

    private void putProviderFields2007(Properties props, String provNo, CarlosProperties carlosProps) {
        String demoProvider = props.getProperty("demoProvider", "");
        Provider ordering = provNo == null ? null : providerDao.getProvider(provNo);

        if (demoProvider.equals(provNo)) {
            if (ordering != null) {
                String specialtyCode = extractSpecialtyCode(ordering.getComments());
                String name = formattedName(ordering);
                props.setProperty("reqProvName", name);
                props.setProperty("provName", name);
                props.setProperty("practitionerNo", ohipRequisition(ordering.getOhipNo(), specialtyCode));
            }
        } else {
            String orderingOhip = "";
            if (ordering != null) {
                String specialtyCode = extractSpecialtyCode(ordering.getComments());
                orderingOhip = StringUtils.defaultString(ordering.getOhipNo());
                props.setProperty("reqProvName", formattedName(ordering));
                props.setProperty("practitionerNo", ohipRequisition(orderingOhip, specialtyCode));
            }
            if (!demoProvider.isEmpty()) {
                Provider mrp = providerDao.getProvider(demoProvider);
                if (mrp != null) {
                    if (StringUtils.isBlank(orderingOhip)) {
                        props.setProperty("practitionerNo", ohipRequisition(mrp.getOhipNo(), DEFAULT_SPECIALTY_CODE));
                    }
                    props.setProperty("provName", formattedName(mrp));
                }
            }
        }

        String overrideProvider = carlosProps.getProperty("lab_req_provider", "");
        if (!overrideProvider.isEmpty()) {
            props.setProperty("reqProvName", overrideProvider);
        }
        String overrideBillingNo = carlosProps.getProperty("lab_req_billing_no", "");
        if (!overrideBillingNo.isEmpty()) {
            props.setProperty("practitionerNo", overrideBillingNo);
        }
    }

    private void putProviderFields2010(Properties props, String provNo, CarlosProperties carlosProps) {
        String demoProvider = props.getProperty("demoProvider", "");
        Provider mrp = null;
        if (!demoProvider.isEmpty()) {
            mrp = providerDao.getProvider(demoProvider);
            if (mrp != null) {
                props.setProperty("provName", "MRP: " + formattedName(mrp));
            }
        }

        String overrideProvider = carlosProps.getProperty("lab_req_provider");
        String overrideBillingNo = carlosProps.getProperty("lab_req_billing_no");
        if (overrideProvider != null && overrideBillingNo != null) {
            props.setProperty("reqProvName", overrideProvider);
            props.setProperty("practitionerNo", overrideBillingNo);
            return;
        }

        Provider provider = provNo == null ? null : providerDao.getProvider(provNo);
        if (provider == null || StringUtils.isBlank(provider.getOhipNo())) {
            provider = mrp;
        }
        if (provider != null && StringUtils.isNotBlank(provider.getOhipNo())) {
            String specialtyCode = extractSpecialtyCode(provider.getComments());
            props.setProperty("reqProvName", formattedName(provider));
            props.setProperty("practitionerNo", ohipRequisition(provider.getOhipNo(), specialtyCode));
        }
    }

    private static String formattedName(Provider provider) {
        return StringUtils.defaultString(provider.getLastName()) + ", " + StringUtils.defaultString(provider.getFirstName());
    }

    static String extractSpecialtyCode(String comments) {
        if (comments == null) {
            return DEFAULT_SPECIALTY_CODE;
        }
        int start = comments.indexOf(SPECIALTY_START);
        if (start < 0) {
            return DEFAULT_SPECIALTY_CODE;
        }
        int valueStart = start + SPECIALTY_START.length();
        int end = comments.indexOf(SPECIALTY_END, valueStart);
        if (end < valueStart) {
            return DEFAULT_SPECIALTY_CODE;
        }
        String specialtyCode = comments.substring(valueStart, end).trim();
        return specialtyCode.isEmpty() ? DEFAULT_SPECIALTY_CODE : specialtyCode;
    }

    /**
     * Formats the chart birth date as {@code yyyy/MM/dd} without rolling invalid {@code 00} parts
     * into another calendar date.
     */
    static String birthDate(String year, String month, String day) {
        var parts = Stream.of(year, month, day).map(part -> part == null ? "" : part.strip()).toList();
        if (!parts.get(0).matches("(?!0000)\\d{4}")
                || !parts.get(1).matches("\\d{1,2}")
                || !parts.get(2).matches("\\d{1,2}")) {
            return "";
        }
        try {
            return LocalDate.of(Integer.parseInt(parts.get(0)), Integer.parseInt(parts.get(1)),
                    Integer.parseInt(parts.get(2))).toString().replace('-', '/');
        } catch (DateTimeException _) {
            return "";
        }
    }

    /**
     * Maps a chart sex code to the 2010 lab requisition checkbox name.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static String sexMarker(String sex) {
        return switch (sex == null ? "" : sex.strip().toUpperCase(Locale.ROOT)) {
            case "F", "FEMALE" -> "female";
            case "M", "MALE" -> "male";
            default -> null;
        };
    }

    /**
     * Builds an Ontario requisition practitioner number without emitting empty segments such as
     * {@code 0000--00} (matching {@code PractitionerNumber.ohipRequisition}).
     */
    static String ohipRequisition(String billingNo, String specialtyCode) {
        if (billingNo == null || billingNo.trim().isEmpty()) {
            return "";
        }
        String requisitionNumber = PRACTITIONER_PREFIX + billingNo.trim();
        if (specialtyCode == null || specialtyCode.trim().isEmpty()) {
            return requisitionNumber;
        }
        return requisitionNumber + "-" + specialtyCode.trim();
    }
}
