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

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Vector;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalFormType;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmBCINRRecord;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherPageViewModel.CalendarField;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherPageViewModel.InrRow;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherPageViewModel.SelectOption;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles view models for the BC Labour and Birth Summary (2003 and 2008),
 * BC Health Passport (dispatcher, page 1, and page 2), BC-INR, and BC Client Chart Checklist pages.
 *
 * @since 2027-01-01
 */
@Service
public class BcPerinatalOtherFormPageAssembler {

    private static final String DATE_FORMAT = "dd/MM/yyyy";
    private static final String DATE_TIME_FORMAT = "%d/%m/%Y %H:%M";
    private static final String CALENDAR_DATE_FORMAT = "%d/%m/%Y";
    private static final String DEFAULT_RESOURCE_BASE = "http://resource.oscarmcmaster.org/oscarResource/";
    private static final String OB_RISKINFO_SUFFIX = "ob/riskinfo/";

    private static final List<String> STANDARD_CHECKLIST_OPTIONS = List.of(
            "", "Discussed", "Completed", "Not Applicable", "Late Into Care", "At Physician's Office", "Declined");
    private static final List<String> PPD_RISK_OPTIONS = List.of("", "Low", "Medium", "High", "Unknown");
    private static final List<String> VIT_K_OPTIONS = List.of("", "Discussed", "IM", "PO", "Declined");
    private static final List<String> EYE_PROPHYLAXIS_OPTIONS = List.of("", "Discussed", "Yes", "Delayed", "Declined");
    private static final List<String> YES_DECLINED_OPTIONS = List.of("", "Discussed", "Yes", "Declined");

    private final ClinicalFormService clinicalFormService;
    private final PropertyDao propertyDao;

    /**
     * Constructs the assembler with its required clinical form and property repositories.
     *
     * @param clinicalFormService ClinicalFormService for JPA-backed forms ({@code BCHP}, {@code BCClientChartChecklist})
     * @param propertyDao         PropertyDao for reading the OB resource base URL setting
     */
    public BcPerinatalOtherFormPageAssembler(ClinicalFormService clinicalFormService, PropertyDao propertyDao) {
        this.clinicalFormService = clinicalFormService;
        this.propertyDao = propertyDao;
    }

    /**
     * Resolves a view model for one of the seven owned BC perinatal/other form views,
     * or returns {@link Optional#empty()} for any other view name.
     *
     * @param request FormPageRequest immutable request context
     * @return Optional&lt;FormPageResolution&gt; assembled resolution, or empty if unhandled
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formbchp" -> Optional.of(resolveBchpDispatch(request));
            case "formbchppg1" -> Optional.of(FormPageResolution.ofModel(assembleBchpPage(request, "pg1", null)));
            case "formbchppg2" -> Optional.of(FormPageResolution.ofModel(assembleBchpPage(request, "pg2", null)));
            case "formbcclientchartchecklist" -> Optional.of(FormPageResolution.ofModel(assembleChecklist(request)));
            case "formbcbirthsummo" -> Optional.of(FormPageResolution.ofModel(assembleBirthSummary(request, false)));
            case "formbcbirthsummo2008" -> Optional.of(FormPageResolution.ofModel(assembleBirthSummary(request, true)));
            case "formbcinr" -> Optional.of(FormPageResolution.ofModel(assembleInr(request)));
            default -> Optional.empty();
        };
    }

    /**
     * Creates a legacy {@link FrmRecord} instance for forms not yet backed by {@link ClinicalFormService}.
     *
     * @param formClass String allow-listed form class suffix
     * @return FrmRecord legacy record handler
     */
    protected FrmRecord createRecord(String formClass) {
        return new FrmRecordFactory().factory(formClass);
    }

    /**
     * Reads patient prescriptions for BCHP new-form auto-fill.
     *
     * @param demographicNo int patient demographic identifier
     * @return RxPrescriptionData.Prescription[] prescriptions ordered by position
     */
    protected RxPrescriptionData.Prescription[] readMedications(int demographicNo) {
        return new RxPrescriptionData().getPrescriptionsByPatient(demographicNo);
    }

    /**
     * Reads patient preventions for BCHP new-form auto-fill.
     *
     * @param user          LoggedInInfo authenticated caller
     * @param demographicNo int patient demographic identifier
     * @return ArrayList&lt;Map&lt;String, Object&gt;&gt; prevention display rows
     * @throws PreventionSourceUnavailableException when prevention data cannot be read
     */
    protected ArrayList<Map<String, Object>> readPreventions(LoggedInInfo user, int demographicNo) {
        return PreventionData.getPreventionData(user, demographicNo);
    }

    /**
     * Logs an unreadable-prevention warning without writing patient identifiers to the log.
     *
     * @param caller        String fixed page label
     * @param demographicNo int patient demographic identifier
     */
    protected void logPreventionsUnreadable(String caller, int demographicNo) {
        PreventionData.logUnreadable(caller, demographicNo);
    }

    private FormPageResolution resolveBchpDispatch(FormPageRequest request) {
        ClinicalFormType<?> type = ClinicalForms.forView("formbchp").orElseThrow();
        Properties props = clinicalFormService.load(request.user(), type, request.demographicNo(), request.formId());
        if (props == null) {
            props = new Properties();
        }
        String lastVisited = "pg1";
        if (request.formId() != 0) {
            // Only pg1 or pg2 may be targeted; blank or unexpected values fall back to pg1.
            String savedPage = props.getProperty("c_lastVisited", "");
            if (savedPage.matches("pg[12]")) {
                lastVisited = savedPage;
            }
        }
        BcPerinatalOtherPageViewModel model = assembleBchpPage(request, lastVisited, props);
        return FormPageResolution.ofView("form/formbchp" + lastVisited, model);
    }

    private BcPerinatalOtherPageViewModel assembleBchpPage(FormPageRequest request, String pageKey, Properties preloaded) {
        boolean isPage1 = "pg1".equals(pageKey);
        ClinicalFormType<?> type = ClinicalForms.forView("formbchp" + pageKey).orElseThrow();
        Properties props = preloaded != null
                ? preloaded
                : clinicalFormService.load(request.user(), type, request.demographicNo(), request.formId());
        if (props == null) {
            props = new Properties();
        }

        boolean preventionsUnreadable = isPage1
                ? populateBchpPage1(request, props)
                : populateBchpPage2(request, props);
        props.setProperty("c_lastVisited", pageKey);

        List<CalendarField> calendars = isPage1 ? bchpPage1Calendars() : bchpPage2Calendars();
        String styleSheet = request.viewOnly() ? "bcHpStyleView.css" : "bcHpStyle.css";
        return new BcPerinatalOtherPageViewModel(
                "BCHP",
                "formbchp" + pageKey + ".jsp",
                request.demographicNo(),
                request.formId(),
                providerNo(request),
                request.paramOrDefault("provNo", ""),
                request.viewOnly(),
                false,
                preventionsUnreadable,
                styleSheet,
                projectHome(request.contextPath()),
                "",
                request.paramOrDefault("historyet", ""),
                "",
                "bchp" + pageKey,
                "bchp",
                false,
                FormPageAssemblerSupport.propertiesToMap(props),
                List.of(),
                Map.of(),
                Map.of(),
                calendars);
    }

    private boolean populateBchpPage1(FormPageRequest request, Properties props) {
        if (!props.getProperty("c_lastVisited", "").isEmpty()) {
            return false;
        }
        RxPrescriptionData.Prescription[] medications = readMedications(request.demographicNo());
        if (medications != null) {
            for (int i = 0; i < medications.length && i < 14; i++) {
                setMedicationRow(props, "pg1_", i + 1, medications[i]);
            }
        }

        ArrayList<Map<String, Object>> vaccines;
        boolean unreadable = false;
        try {
            vaccines = readPreventions(request.user(), request.demographicNo());
        } catch (PreventionSourceUnavailableException unavailable) {
            vaccines = new ArrayList<>();
            unreadable = true;
            logPreventionsUnreadable("BC health passport form page 1", request.demographicNo());
        }

        int fluCount = 0;
        int pnuCount = 0;
        int tdCount = 0;
        int hepaCount = 0;
        int hepbCount = 0;
        int otherCount = 0;
        for (Map<String, Object> vacHash : vaccines) {
            String type = StringUtils.defaultString(PreventionTypeAliases.current((String) vacHash.get("type")));
            String vacDate = formatPreventionDate(vacHash);
            if ("Inf".equals(type)) {
                fluCount++;
                props.setProperty("pg1_fluDate" + fluCount, vacDate);
            } else if ("Pneu-C".equals(type)) {
                pnuCount++;
                props.setProperty("pg1_pneumoVaccDate" + pnuCount, vacDate);
            } else if ("Td".equals(type)) {
                tdCount++;
                props.setProperty("pg1_tdDate" + tdCount, vacDate);
            } else if ("HA".equals(type)) {
                hepaCount++;
                props.setProperty("pg1_hepaDate" + hepaCount, vacDate);
            } else if ("HB".equals(type)) {
                hepbCount++;
                props.setProperty("pg1_hepbDate" + hepbCount, vacDate);
            } else {
                String otherVac = props.getProperty("pg1_otherVac");
                if (otherVac == null || otherVac.isEmpty()) {
                    props.setProperty("pg1_otherVac", type);
                    otherCount++;
                    props.setProperty("pg1_otherDate" + otherCount, vacDate);
                } else if (type.equals(otherVac)) {
                    otherCount++;
                    props.setProperty("pg1_otherDate" + otherCount, vacDate);
                }
            }
        }
        return unreadable;
    }

    private boolean populateBchpPage2(FormPageRequest request, Properties props) {
        boolean shouldPrefill = props.getProperty("pg2_medName1", "").isEmpty()
                && props.getProperty("pg2_fluDate1", "").isEmpty()
                && props.getProperty("pg2_otherVac1", "").isEmpty();
        if (!shouldPrefill) {
            return false;
        }
        RxPrescriptionData.Prescription[] medications = readMedications(request.demographicNo());
        if (medications != null && medications.length > 13) {
            for (int i = 14; i < medications.length && i < 28; i++) {
                setMedicationRow(props, "pg2_", i - 13, medications[i]);
            }
        }

        ArrayList<Map<String, Object>> vaccines;
        boolean unreadable = false;
        try {
            vaccines = readPreventions(request.user(), request.demographicNo());
        } catch (PreventionSourceUnavailableException unavailable) {
            vaccines = new ArrayList<>();
            unreadable = true;
            logPreventionsUnreadable("BC health passport form page 2", request.demographicNo());
        }

        int count1 = 0;
        int count2 = 0;
        int count3 = 0;
        int count4 = 0;
        int count5 = 0;
        int otherCount = 0;
        int fluCount = 0;
        // Resolve retired codes saved on page 1 so the same vaccine is not duplicated on page 2.
        String pageOneOtherVaccine = PreventionTypeAliases.current(props.getProperty("pg1_otherVac"));
        for (Map<String, Object> vacHash : vaccines) {
            String type = StringUtils.defaultString(PreventionTypeAliases.current((String) vacHash.get("type")));
            String vacDate = formatPreventionDate(vacHash);
            if ("Pneu-C".equals(type) || "Td".equals(type) || "HA".equals(type) || "HB".equals(type)
                    || type.equals(pageOneOtherVaccine)) {
                continue;
            }
            if ("Inf".equals(type)) {
                fluCount++;
                if (fluCount > 7) {
                    props.setProperty("pg2_fluDate" + (fluCount - 7), vacDate);
                }
                continue;
            }
            boolean dateNotSet = true;
            while (dateNotSet) {
                dateNotSet = false;
                String otherVac1 = props.getProperty("pg2_otherVac1", "");
                String otherVac2 = props.getProperty("pg2_otherVac2", "");
                String otherVac3 = props.getProperty("pg2_otherVac3", "");
                String otherVac4 = props.getProperty("pg2_otherVac4", "");
                String otherVac5 = props.getProperty("pg2_otherVac5", "");
                if (type.equals(otherVac1)) {
                    count1++;
                    props.setProperty("pg2_other1Date" + count1, vacDate);
                } else if (type.equals(otherVac2)) {
                    count2++;
                    props.setProperty("pg2_other2Date" + count2, vacDate);
                } else if (type.equals(otherVac3)) {
                    count3++;
                    props.setProperty("pg2_other3Date" + count3, vacDate);
                } else if (type.equals(otherVac4)) {
                    count4++;
                    props.setProperty("pg2_other4Date" + count4, vacDate);
                } else if (type.equals(otherVac5)) {
                    count5++;
                    props.setProperty("pg2_other5Date" + count5, vacDate);
                } else {
                    otherCount++;
                    if (otherCount < 6) {
                        props.setProperty("pg2_otherVac" + otherCount, type);
                        dateNotSet = true;
                    }
                }
            }
        }
        return unreadable;
    }

    private static void setMedicationRow(Properties props, String prefix, int rowNumber,
            RxPrescriptionData.Prescription medication) {
        if (medication == null) {
            return;
        }
        String tempName = medication.getBrandName();
        if (tempName == null || tempName.isEmpty() || "null".equals(tempName)) {
            tempName = medication.getCustomName();
        }
        props.setProperty(prefix + "medName" + rowNumber, StringUtils.defaultString(tempName));
        props.setProperty(prefix + "date" + rowNumber,
                StringUtils.defaultString(UtilDateUtilities.DateToString(medication.getRxDate(), DATE_FORMAT)));
        props.setProperty(prefix + "dose" + rowNumber, StringUtils.defaultString(medication.getDosageDisplay()));
        props.setProperty(prefix + "howOften" + rowNumber, StringUtils.defaultString(medication.getFullFrequency()));
    }

    private static String formatPreventionDate(Map<String, Object> vacHash) {
        Date date = (Date) vacHash.get("prevention_date_asDate");
        return date == null
                ? StringUtils.defaultString((String) vacHash.get("prevention_date_no_time"))
                : StringUtils.defaultString(UtilDateUtilities.DateToString(date, DATE_FORMAT));
    }

    private BcPerinatalOtherPageViewModel assembleChecklist(FormPageRequest request) {
        ClinicalFormType<?> type = ClinicalForms.forView("formbcclientchartchecklist").orElseThrow();
        Properties props = clinicalFormService.load(request.user(), type, request.demographicNo(), request.formId());
        if (props == null) {
            props = new Properties();
        }
        boolean syncAvailable = needsSinglePhoneSync(props);
        Map<String, String> syncValues = singlePhoneSyncValues(props);
        Map<String, List<SelectOption>> statusOptions = buildChecklistOptions(props);

        return new BcPerinatalOtherPageViewModel(
                "BCClientChartChecklist",
                "formbcclientchartchecklist.jsp",
                request.demographicNo(),
                request.formId(),
                providerNo(request),
                request.paramOrDefault("provNo", ""),
                request.viewOnly(),
                syncAvailable,
                false,
                "bcArStyle.css",
                projectHome(request.contextPath()),
                "",
                request.paramOrDefault("historyet", ""),
                "",
                "checklist",
                "window",
                true,
                FormPageAssemblerSupport.propertiesToMap(props),
                List.of(),
                statusOptions,
                syncValues,
                checklistCalendars());
    }

    private BcPerinatalOtherPageViewModel assembleBirthSummary(FormPageRequest request, boolean is2008) {
        String formClass = is2008 ? "BCBirthSumMo2008" : "BCBrithSumMo";
        String link = is2008 ? "formbcbirthsummo2008.jsp" : "formbcbirthsummo.jsp";
        Properties props = loadLegacyRecord(formClass, request);
        boolean syncAvailable = needsSinglePhoneSync(props);
        Map<String, String> syncValues = singlePhoneSyncValues(props);
        String resourceUrl = readResourceUrl();

        return new BcPerinatalOtherPageViewModel(
                formClass,
                link,
                request.demographicNo(),
                request.formId(),
                providerNo(request),
                request.paramOrDefault("provNo", ""),
                request.viewOnly(),
                syncAvailable,
                false,
                "bcArStyle.css",
                projectHome(request.contextPath()),
                resourceUrl,
                request.paramOrDefault("historyet", ""),
                "",
                is2008 ? "birthsummo2008" : "birthsummo",
                is2008 ? "birthsummo2008" : "birthsummo",
                true,
                FormPageAssemblerSupport.propertiesToMap(props),
                List.of(),
                Map.of(),
                syncValues,
                is2008 ? birthSummary2008Calendars() : birthSummaryCalendars());
    }

    private BcPerinatalOtherPageViewModel assembleInr(FormPageRequest request) {
        FrmRecord record = createRecord("BCINR");
        Properties props;
        String lastLabDate;
        Vector<String> vecR;
        try {
            props = record.getFormRecord(request.user(), request.demographicNo(), request.formId());
            if (props == null) {
                props = new Properties();
            }
            FrmBCINRRecord inrRecord = (FrmBCINRRecord) record;
            lastLabDate = StringUtils.defaultString(inrRecord.getLastLabDate(request.demographicNo(), request.formId()));
            Vector<String> fetched = inrRecord.getINRLabData(request.demographicNo());
            vecR = fetched == null ? new Vector<>() : new Vector<>(fetched);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load BC-INR form record", e);
        }

        FrmBCINRRecord.removeHistoricalInrs(vecR, lastLabDate);
        List<InrRow> rows = new ArrayList<>(20);
        for (int i = 1; i < 21; i++) {
            boolean highlighted = false;
            String labDate = props.getProperty("date" + i, "");
            if (labDate.length() == 10) {
                int nv = vecR.indexOf(labDate);
                if (nv >= 0 && nv + 1 < vecR.size()) {
                    vecR.remove(nv);
                    vecR.remove(nv);
                }
            } else if (vecR.size() >= 2 && request.formId() != 0) {
                highlighted = true;
                props.setProperty("date" + i, StringUtils.defaultString(vecR.get(0)));
                props.setProperty("inr" + i, StringUtils.defaultString(vecR.get(1)));
                vecR.remove(0);
                vecR.remove(0);
            }
            rows.add(new InrRow(
                    i,
                    highlighted,
                    props.getProperty("date" + i, ""),
                    props.getProperty("inr" + i, ""),
                    props.getProperty("wason" + i, ""),
                    props.getProperty("changeto" + i, ""),
                    props.getProperty("repeat" + i, ""),
                    FormPageAssemblerSupport.isCheckedValue(props.getProperty("notified" + i, "")),
                    props.getProperty("bill" + i, "")));
        }

        return new BcPerinatalOtherPageViewModel(
                "BCINR",
                "formbcinr.jsp",
                request.demographicNo(),
                request.formId(),
                providerNo(request),
                request.paramOrDefault("provNo", ""),
                request.viewOnly(),
                needsDualPhoneSync(props),
                false,
                "bcArStyle.css",
                projectHome(request.contextPath()),
                "",
                request.paramOrDefault("historyet", ""),
                lastLabDate,
                "inr",
                "window",
                true,
                FormPageAssemblerSupport.propertiesToMap(props),
                rows,
                Map.of(),
                dualPhoneSyncValues(props),
                inrCalendars());
    }

    private Properties loadLegacyRecord(String formClass, FormPageRequest request) {
        FrmRecord record = createRecord(formClass);
        try {
            Properties props = record.getFormRecord(request.user(), request.demographicNo(), request.formId());
            return props == null ? new Properties() : props;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load legacy form record", e);
        }
    }

    private String readResourceUrl() {
        String base = "";
        List<Property> properties = propertyDao == null ? List.of() : propertyDao.findByName("resource");
        if (properties != null) {
            for (Property property : properties) {
                if (property != null) {
                    base = StringUtils.trimToEmpty(property.getValue());
                }
            }
        }
        if (base.isEmpty()) {
            base = DEFAULT_RESOURCE_BASE;
        }
        return base + OB_RISKINFO_SUFFIX;
    }

    private static boolean needsSinglePhoneSync(Properties props) {
        String surnameCur = props.getProperty("c_surname_cur", "");
        if (surnameCur.isEmpty()) {
            return false;
        }
        return !(surnameCur.equals(props.getProperty("c_surname", ""))
                && props.getProperty("c_givenName_cur", "").equals(props.getProperty("c_givenName", ""))
                && props.getProperty("c_address_cur", "").equals(props.getProperty("c_address", ""))
                && props.getProperty("c_city_cur", "").equals(props.getProperty("c_city", ""))
                && props.getProperty("c_province_cur", "").equals(props.getProperty("c_province", ""))
                && props.getProperty("c_postal_cur", "").equals(props.getProperty("c_postal", ""))
                && props.getProperty("c_phone_cur", "").trim().equals(props.getProperty("c_phone", "").trim()));
    }

    private static boolean needsDualPhoneSync(Properties props) {
        String surnameCur = props.getProperty("c_surname_cur", "");
        if (surnameCur.isEmpty()) {
            return false;
        }
        return !(surnameCur.equals(props.getProperty("c_surname", ""))
                && props.getProperty("c_givenName_cur", "").equals(props.getProperty("c_givenName", ""))
                && props.getProperty("c_address_cur", "").equals(props.getProperty("c_address", ""))
                && props.getProperty("c_city_cur", "").equals(props.getProperty("c_city", ""))
                && props.getProperty("c_province_cur", "").equals(props.getProperty("c_province", ""))
                && props.getProperty("c_postal_cur", "").equals(props.getProperty("c_postal", ""))
                && props.getProperty("c_phone1_cur", "").trim().equals(props.getProperty("c_phone1", "").trim())
                && props.getProperty("c_phone2_cur", "").trim().equals(props.getProperty("c_phone2", "").trim()));
    }

    private static Map<String, String> singlePhoneSyncValues(Properties props) {
        Map<String, String> sync = baseSyncValues(props);
        sync.put("c_phone", props.getProperty("c_phone_cur", ""));
        return Collections.unmodifiableMap(sync);
    }

    private static Map<String, String> dualPhoneSyncValues(Properties props) {
        Map<String, String> sync = baseSyncValues(props);
        sync.put("c_phone1", props.getProperty("c_phone1_cur", ""));
        sync.put("c_phone2", props.getProperty("c_phone2_cur", ""));
        return Collections.unmodifiableMap(sync);
    }

    private static Map<String, String> baseSyncValues(Properties props) {
        Map<String, String> sync = new LinkedHashMap<>();
        sync.put("c_surname", props.getProperty("c_surname_cur", ""));
        sync.put("c_givenName", props.getProperty("c_givenName_cur", ""));
        sync.put("c_address", props.getProperty("c_address_cur", ""));
        sync.put("c_city", props.getProperty("c_city_cur", ""));
        sync.put("c_province", props.getProperty("c_province_cur", ""));
        sync.put("c_postal", props.getProperty("c_postal_cur", ""));
        sync.put("c_phn", props.getProperty("c_phn_cur", ""));
        return sync;
    }

    private static Map<String, List<SelectOption>> buildChecklistOptions(Properties props) {
        Map<String, List<SelectOption>> map = new LinkedHashMap<>();
        addIndexedOptions(map, props, "statusCon", 14, STANDARD_CHECKLIST_OPTIONS);
        addIndexedOptions(map, props, "statusConA", 11, STANDARD_CHECKLIST_OPTIONS);
        addIndexedOptions(map, props, "status1st", 14, STANDARD_CHECKLIST_OPTIONS);
        addIndexedOptions(map, props, "status2nd", 13, STANDARD_CHECKLIST_OPTIONS);
        addIndexedOptions(map, props, "status3rd1", 14, STANDARD_CHECKLIST_OPTIONS);
        for (int i = 0; i < 10; i++) {
            String key = "status3rd2" + i;
            map.put(key, toSelectOptions(props.getProperty(key, ""),
                    i == 6 ? PPD_RISK_OPTIONS : STANDARD_CHECKLIST_OPTIONS));
        }
        map.put("status3rd2a0", toSelectOptions(props.getProperty("status3rd2a0", ""), VIT_K_OPTIONS));
        map.put("status3rd2a1", toSelectOptions(props.getProperty("status3rd2a1", ""), EYE_PROPHYLAXIS_OPTIONS));
        map.put("status3rd2a2", toSelectOptions(props.getProperty("status3rd2a2", ""), YES_DECLINED_OPTIONS));
        map.put("status3rd2a3", toSelectOptions(props.getProperty("status3rd2a3", ""), YES_DECLINED_OPTIONS));
        for (int i = 0; i < 10; i++) {
            String key = "status3rd3" + i;
            map.put(key, toSelectOptions(props.getProperty(key, ""),
                    i == 0 ? YES_DECLINED_OPTIONS : STANDARD_CHECKLIST_OPTIONS));
        }
        addIndexedOptions(map, props, "status3rd4", 3, STANDARD_CHECKLIST_OPTIONS);
        addIndexedOptions(map, props, "status3rd5", 7, STANDARD_CHECKLIST_OPTIONS);
        addIndexedOptions(map, props, "statusOther", 7, STANDARD_CHECKLIST_OPTIONS);
        return Collections.unmodifiableMap(map);
    }

    private static void addIndexedOptions(Map<String, List<SelectOption>> target, Properties props,
            String prefix, int count, List<String> allowed) {
        for (int i = 0; i < count; i++) {
            String key = prefix + i;
            target.put(key, toSelectOptions(props.getProperty(key, ""), allowed));
        }
    }

    private static List<SelectOption> toSelectOptions(String selectedValue, List<String> allowed) {
        List<SelectOption> options = new ArrayList<>(allowed.size());
        for (String value : allowed) {
            options.add(new SelectOption(value, value.equalsIgnoreCase(selectedValue)));
        }
        return Collections.unmodifiableList(options);
    }

    private static String providerNo(FormPageRequest request) {
        return request.user() == null ? "" : StringUtils.defaultString(request.user().getLoggedInProviderNo());
    }

    private static String projectHome(String contextPath) {
        if (StringUtils.isEmpty(contextPath)) {
            return "";
        }
        return contextPath.startsWith("/") ? contextPath.substring(1) : contextPath;
    }

    private static CalendarField dateCalendar(String id) {
        return new CalendarField(id, id + "_cal", CALENDAR_DATE_FORMAT, false);
    }

    private static void addDateRange(List<CalendarField> calendars, String prefix, int start, int end) {
        for (int i = start; i < end; i++) {
            calendars.add(dateCalendar(prefix + i));
        }
    }

    private static List<CalendarField> birthSummaryCalendars() {
        List<CalendarField> calendars = new ArrayList<>();
        calendars.add(dateCalendar("pg1_formDate"));
        addDateRange(calendars, "birTimeDate", 1, 6);
        calendars.add(dateCalendar("birFHR"));
        calendars.add(new CalendarField("admisDateTime", "admisDateTime_cal", DATE_TIME_FORMAT, true));
        calendars.add(new CalendarField("dischargeDateTime", "dischargeDateTime_cal", DATE_TIME_FORMAT, true));
        return calendars;
    }

    private static List<CalendarField> birthSummary2008Calendars() {
        List<CalendarField> calendars = new ArrayList<>();
        addDateRange(calendars, "birTimeDate", 1, 6);
        calendars.add(dateCalendar("pg1_formDate"));
        calendars.add(dateCalendar("pg1_EDD"));
        calendars.add(new CalendarField("delDecisionDate", "delDecisionDate_cal", CALENDAR_DATE_FORMAT, true));
        calendars.add(new CalendarField("admisDateTime", "admisDateTime_cal", DATE_TIME_FORMAT, true));
        calendars.add(new CalendarField("dischargeDateTime", "dischargeDateTime_cal", DATE_TIME_FORMAT, true));
        return calendars;
    }

    private static List<CalendarField> bchpPage1Calendars() {
        List<CalendarField> calendars = new ArrayList<>();
        addDateRange(calendars, "pg1_date", 1, 15);
        addDateRange(calendars, "pg1_fluDate", 1, 8);
        addDateRange(calendars, "pg1_pneumoVaccDate", 1, 8);
        addDateRange(calendars, "pg1_tdDate", 1, 8);
        addDateRange(calendars, "pg1_hepaDate", 1, 8);
        addDateRange(calendars, "pg1_hepbDate", 1, 8);
        addDateRange(calendars, "pg1_otherDate", 1, 8);
        return calendars;
    }

    private static List<CalendarField> bchpPage2Calendars() {
        List<CalendarField> calendars = new ArrayList<>();
        addDateRange(calendars, "pg2_date", 1, 15);
        addDateRange(calendars, "pg2_fluDate", 1, 8);
        for (int group = 1; group <= 5; group++) {
            addDateRange(calendars, "pg2_other" + group + "Date", 1, 8);
        }
        return calendars;
    }

    private static List<CalendarField> inrCalendars() {
        List<CalendarField> calendars = new ArrayList<>();
        calendars.add(dateCalendar("dateStart"));
        addDateRange(calendars, "date", 1, 21);
        addDateRange(calendars, "repeat", 1, 21);
        return calendars;
    }

    private static List<CalendarField> checklistCalendars() {
        List<CalendarField> calendars = new ArrayList<>();
        addDateRange(calendars, "dateCon", 0, 14);
        addDateRange(calendars, "dateConA", 0, 11);
        addDateRange(calendars, "date1st", 0, 14);
        addDateRange(calendars, "date2nd", 0, 13);
        addDateRange(calendars, "date3rd1", 0, 14);
        addDateRange(calendars, "date3rd2", 0, 10);
        addDateRange(calendars, "date3rd2a", 0, 4);
        addDateRange(calendars, "date3rd3", 0, 10);
        addDateRange(calendars, "date3rd4", 0, 3);
        addDateRange(calendars, "date3rd5", 0, 7);
        addDateRange(calendars, "dateOther", 0, 7);
        return calendars;
    }
}
