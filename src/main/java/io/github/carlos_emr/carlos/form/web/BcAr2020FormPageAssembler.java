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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.form.web.BcAr2020PageViewModel.PrenatalVisitRow;
import io.github.carlos_emr.carlos.form.web.MeasurementModalPageViewModel.MeasurementModalSettings;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles immutable view models for BC Antenatal Record 2020 pages 1 to 5, Attachments (page 6), and the shared
 * demographic measurement modal.
 *
 * @since 2027-01-01
 */
@Service
public class BcAr2020FormPageAssembler {

    private static final String DATE_FORMAT = "yyyy/MM/dd";
    private static final String HOSPITAL_SETTING = "BCAR_hospital";
    private static final Map<String, Integer> VIEW_PAGES = Map.of(
            "formBCAR2020pg1", 1,
            "formBCAR2020pg2", 2,
            "formBCAR2020pg3", 3,
            "formBCAR2020pg4", 4,
            "formBCAR2020pg5", 5,
            "formBCAR2020Attachments", 6);
    private static final String MEASUREMENT_MODAL_VIEW = "demographicMeasurementModal";

    private final FormBCAR2020Dao bcar2020Dao;
    private final FormBCAR2020DataDao bcar2020DataDao;
    private final FormBCAR2020TextDao bcar2020TextDao;
    private final DemographicManager demographicManager;
    private final DemographicExtDao demographicExtDao;
    private final UserPropertyDAO userPropertyDao;

    /**
     * Creates the assembler with all DAOs and managers needed to read BC-AR 2020 form revisions and chart fields.
     *
     * @param bcar2020Dao        FormBCAR2020Dao header DAO used to confirm stored form ownership
     * @param bcar2020DataDao    FormBCAR2020DataDao DAO reading ordinary form fields
     * @param bcar2020TextDao    FormBCAR2020TextDao DAO reading multiline text form fields
     * @param demographicManager DemographicManager manager reading master patient demographics
     * @param demographicExtDao  DemographicExtDao DAO reading patient cell phone extensions
     * @param userPropertyDao    UserPropertyDAO DAO reading e-chart paste format preferences
     */
    public BcAr2020FormPageAssembler(
            FormBCAR2020Dao bcar2020Dao,
            FormBCAR2020DataDao bcar2020DataDao,
            FormBCAR2020TextDao bcar2020TextDao,
            DemographicManager demographicManager,
            DemographicExtDao demographicExtDao,
            UserPropertyDAO userPropertyDao) {
        this.bcar2020Dao = bcar2020Dao;
        this.bcar2020DataDao = bcar2020DataDao;
        this.bcar2020TextDao = bcar2020TextDao;
        this.demographicManager = demographicManager;
        this.demographicExtDao = demographicExtDao;
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Resolves a view model when {@code request.view()} is one of the 6 BC-AR 2020 pages or
     * {@code demographicMeasurementModal}.
     *
     * @param request FormPageRequest immutable request context
     * @return Optional&lt;FormPageResolution&gt; assembled model, or empty if the view is not handled here
     * @throws SecurityException when a stored {@code formId} does not belong to {@code request.demographicNo()}
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        String view = request.view();
        if (MEASUREMENT_MODAL_VIEW.equals(view)) {
            MeasurementModalSettings modal = buildMeasurementModalSettings(request.contextPath(), request.locale());
            return Optional.of(FormPageResolution.ofModel(new MeasurementModalPageViewModel(modal)));
        }
        Integer pageNo = VIEW_PAGES.get(view);
        if (pageNo == null) {
            return Optional.empty();
        }
        return Optional.of(FormPageResolution.ofModel(assembleBcarPage(request, view, pageNo)));
    }

    private BcAr2020PageViewModel assembleBcarPage(FormPageRequest request, String view, int pageNo) {
        LoggedInInfo user = request.user();
        int demographicNo = request.demographicNo();
        int formId = request.formId();
        Map<String, String> values = loadValues(user, demographicNo, formId, pageNo);
        String provNo = user == null ? "" : StringUtils.defaultString(user.getLoggedInProviderNo());
        String providerNo = pageNo == 6
                ? provNo
                : (request.param("provider_no") != null ? request.param("provider_no") : provNo);

        String referralHospital = pageNo == 2 ? resolveReferralHospital(values) : "";
        boolean clinicalSingleLine = pageNo == 6 && resolveClinicalSingleLine(provNo);
        boolean historyWarning = pageNo == 1 && "history".equals(request.param("warning"));
        List<PrenatalVisitRow> visitRows = buildVisitRows(pageNo, values);
        Map<String, Object> settings = buildPageSettings(request, pageNo, historyWarning, values);
        MeasurementModalSettings measurementModal = pageNo == 1
                ? buildMeasurementModalSettings(request.contextPath(), request.locale())
                : null;

        return new BcAr2020PageViewModel(
                view,
                pageNo,
                demographicNo,
                formId,
                provNo,
                providerNo,
                referralHospital,
                clinicalSingleLine,
                historyWarning,
                values,
                visitRows,
                settings,
                measurementModal);
    }

    private Map<String, String> loadValues(LoggedInInfo user, int demographicNo, int formId, int pageNo) {
        Map<String, String> values = new LinkedHashMap<>();
        if (formId <= 0) {
            populateChartValues(values, user, demographicNo);
        } else {
            requireFormOfPatient(formId, demographicNo);
            List<FormBCAR2020Data> dataRows = bcar2020DataDao.findFieldsForPage(formId, pageNo);
            if (dataRows != null) {
                for (FormBCAR2020Data row : dataRows) {
                    if (row != null && row.getField() != null) {
                        values.put(row.getField(), StringUtils.defaultString(row.getValue()));
                    }
                }
            }
            List<FormBCAR2020Text> textRows = bcar2020TextDao.findFieldsForPage(formId, pageNo);
            if (textRows != null) {
                for (FormBCAR2020Text row : textRows) {
                    if (row != null && row.getField() != null) {
                        values.put(row.getField(), StringUtils.defaultString(row.getValue()));
                    }
                }
            }
            // Keep readonly master demographic fields synchronized with the patient chart.
            Demographic demographic = demographicManager.getDemographic(user, demographicNo);
            if (demographic != null) {
                values.put("demographic_no", String.valueOf(demographic.getDemographicNo()));
                values.put("t_patientSurname", StringUtils.trimToEmpty(demographic.getLastName()));
                values.put("t_patientGivenName", StringUtils.trimToEmpty(demographic.getFirstName()));
                values.put("t_patientHIN", StringUtils.defaultString(demographic.getHin()));
                values.put("t_patientDOB", chartBirthDate(demographic));
            }
        }
        values.putIfAbsent("pg" + pageNo + "_formDate", UtilDateUtilities.DateToString(new Date(), DATE_FORMAT));
        return Collections.unmodifiableMap(values);
    }

    private void populateChartValues(Map<String, String> values, LoggedInInfo user, int demographicNo) {
        Demographic demographic = demographicManager.getDemographic(user, demographicNo);
        if (demographic == null) {
            return;
        }
        values.put("demographic_no", String.valueOf(demographic.getDemographicNo()));
        values.put("t_patientSurname", StringUtils.trimToEmpty(demographic.getLastName()));
        values.put("t_patientGivenName", StringUtils.trimToEmpty(demographic.getFirstName()));
        values.put("t_patientHIN", StringUtils.defaultString(demographic.getHin()));
        values.put("t_patientDOB", chartBirthDate(demographic));
        Provider provider = demographic.getProvider();
        values.put("t_primaryCareProvider", provider == null ? "" : StringUtils.defaultString(provider.getFormattedName()));
        String fd = SxmlMisc.getXmlContent(demographic.getFamilyPhysician(), "fd");
        values.put("t_familyPhysician", StringUtils.defaultString(fd));
        values.put("t_patientAddress", StringUtils.defaultString(demographic.getAddress()));
        values.put("t_patientCity", StringUtils.defaultString(demographic.getCity()));
        values.put("t_patientProvince", StringUtils.defaultString(demographic.getProvince()));
        values.put("t_patientPostal", StringUtils.defaultString(demographic.getPostal()));
        values.put("t_patientPhone", StringUtils.defaultString(demographic.getPhone()));
        values.put("t_patientPreferredName", preferredName(demographic.getPrefName(), demographic.getPronoun()));
        values.put("t_patientPhoneWork", StringUtils.defaultString(demographic.getPhone2()));
        String cell = demographicExtDao.getValueForDemoKey(demographicNo, "demo_cell");
        if (cell != null) {
            values.put("t_patientPhoneCell", cell);
        }
        values.put("t_hinVer", StringUtils.defaultString(demographic.getVer()));
        values.put("t_hinType", switch (StringUtils.defaultString(demographic.getHcType())) {
            case "ON" -> "OHIP";
            case "QC" -> "RAMQ";
            case "BC" -> "PHN";
            default -> "OTHER";
        });
    }

    private void requireFormOfPatient(int formId, int demographicNo) {
        FormBCAR2020 form = bcar2020Dao.find(formId);
        if (form == null || form.getDemographicNo() == null || form.getDemographicNo() != demographicNo) {
            throw new SecurityException("BC-AR 2020 form is not this patient's");
        }
    }

    private static String chartBirthDate(Demographic demographic) {
        String day = StringUtils.trimToEmpty(demographic.getDateOfBirth());
        String month = StringUtils.trimToEmpty(demographic.getMonthOfBirth());
        String year = StringUtils.trimToEmpty(demographic.getYearOfBirth());
        return day.isEmpty() && month.isEmpty() && year.isEmpty()
                ? ""
                : datePart(day) + "/" + datePart(month) + "/" + year;
    }

    private static String datePart(String part) {
        return part.matches("\\d") ? "0" + part : part;
    }

    private static String preferredName(String prefName, String pronoun) {
        return Stream.of(prefName, pronoun)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.joining(" / "));
    }

    private static String resolveReferralHospital(Map<String, String> values) {
        String hospital = values.getOrDefault("t_plannedBirthReferralHospital", "");
        if (hospital.isEmpty()) {
            return StringUtils.defaultString(CarlosProperties.getInstance().getProperty(HOSPITAL_SETTING, ""));
        }
        if ("null".equals(hospital)) {
            return "";
        }
        return hospital;
    }

    private boolean resolveClinicalSingleLine(String providerNo) {
        UserProperty preference = userPropertyDao.getProp(providerNo, UserProperty.CONSULTATION_REQ_PASTE_FMT);
        String pasteFormat = preference == null ? null : preference.getValue();
        return pasteFormat == null || "single".equalsIgnoreCase(pasteFormat);
    }

    private static List<PrenatalVisitRow> buildVisitRows(int pageNo, Map<String, String> values) {
        int start;
        int end;
        if (pageNo == 2) {
            start = 1;
            end = 14;
        } else if (pageNo == 3) {
            start = 15;
            end = 42;
        } else {
            return List.of();
        }
        List<PrenatalVisitRow> rows = new ArrayList<>(end - start + 1);
        for (int i = start; i <= end; i++) {
            rows.add(new PrenatalVisitRow(
                    i,
                    values.getOrDefault("d_prenatalVisitDate" + i, ""),
                    values.getOrDefault("t_prenatalVisitGA" + i, ""),
                    values.getOrDefault("t_prenatalVisitBP" + i, ""),
                    values.getOrDefault("t_prenatalVisitUrine" + i, ""),
                    values.getOrDefault("t_prenatalVisitWt" + i, ""),
                    values.getOrDefault("t_prenatalVisitFundus" + i, ""),
                    values.getOrDefault("t_prenatalVisitFHR" + i, ""),
                    values.getOrDefault("t_prenatalVisitFM" + i, ""),
                    values.getOrDefault("t_prenatalVisitPosition" + i, ""),
                    values.getOrDefault("t_prenatalVisitComments" + i, ""),
                    values.getOrDefault("t_prenatalVisitNextVisit" + i, ""),
                    values.getOrDefault("t_prenatalVisitInitials" + i, "")));
        }
        return List.copyOf(rows);
    }

    private static Map<String, Object> buildPageSettings(
            FormPageRequest request, int pageNo, boolean historyWarning, Map<String, String> values) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("pageNo", pageNo);
        settings.put("historyWarning", historyWarning);

        if (pageNo == 1) {
            Map<String, String> selects = new LinkedHashMap<>();
            selects.put("s_relationshipStatus", values.getOrDefault("s_relationshipStatus", "UN"));
            selects.put("s_highestEducation", values.getOrDefault("s_highestEducation", "UN"));
            selects.put("s_languagePreferred", values.getOrDefault("s_languagePreferred", ""));
            for (int i = 1; i <= 5; i++) {
                String name = "s_obHistorySex" + i;
                selects.put(name, values.getOrDefault(name, ""));
            }
            settings.put("selectValues", Collections.unmodifiableMap(selects));
        } else if (pageNo == 2) {
            Map<String, String> selects = new LinkedHashMap<>();
            selects.put("s_investigationsABO", values.getOrDefault("s_investigationsABO", "UN"));
            selects.put("s_investigationsRhFactor", values.getOrDefault("s_investigationsRhFactor", "UN"));
            settings.put("selectValues", Collections.unmodifiableMap(selects));
        } else if (pageNo == 6) {
            String contextPath = request.contextPath();
            Map<String, String> addresses = new LinkedHashMap<>();
            addresses.put("Medications", contextPath + "/oscarConsultationRequest/consultationClinicalDataMedications");
            addresses.put("LongTermMedications", contextPath + "/oscarConsultationRequest/consultationClinicalDataLongTermMedications");
            addresses.put("Allergies", contextPath + "/oscarConsultationRequest/consultationClinicalDataAllergies");
            addresses.put("RiskFactors", contextPath + "/oscarConsultationRequest/consultationClinicalDataRiskFactors");
            addresses.put("IssueNote", contextPath + "/oscarConsultationRequest/consultationClinicalDataIssueNote");
            settings.put("clinicalDataAddresses", Collections.unmodifiableMap(addresses));
        }
        return Collections.unmodifiableMap(settings);
    }

    private static MeasurementModalSettings buildMeasurementModalSettings(String contextPath, Locale locale) {
        String base = StringUtils.defaultString(contextPath);
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("currentValue", LocaleUtils.getMessage(locale, "form.measurement.currentValue"));
        labels.put("observationDate", LocaleUtils.getMessage(locale, "form.measurement.observationDate"));
        labels.put("age", LocaleUtils.getMessage(locale, "form.measurement.age"));
        labels.put("daysOld", LocaleUtils.getMessage(locale, "form.measurement.daysOld"));
        labels.put("weeksOld", LocaleUtils.getMessage(locale, "form.measurement.weeksOld"));
        labels.put("monthsOld", LocaleUtils.getMessage(locale, "form.measurement.monthsOld"));
        labels.put("yearsOld", LocaleUtils.getMessage(locale, "form.measurement.yearsOld"));
        labels.put("savedSuccessfully", LocaleUtils.getMessage(locale, "form.measurement.savedSuccessfully"));
        labels.put("saveFailed", LocaleUtils.getMessage(locale, "form.measurement.saveFailed"));
        labels.put("okay", LocaleUtils.getMessage(locale, "form.measurement.okay"));
        labels.put("save", LocaleUtils.getMessage(locale, "form.measurement.save"));
        return new MeasurementModalSettings(
                base,
                base + "/encounter/MeasurementDataByType",
                base + "/encounter/MeasurementDataSave",
                labels);
    }
}
