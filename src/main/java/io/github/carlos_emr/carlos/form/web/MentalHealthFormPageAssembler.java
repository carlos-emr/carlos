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
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.encounter.util.EctFileUtil;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm14Record;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm1Record;
import io.github.carlos_emr.carlos.form.FrmMentalHealthForm42Record;
import io.github.carlos_emr.carlos.form.FrmMentalHealthRecord;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.LastVisitedPageResolver;
import io.github.carlos_emr.carlos.form.web.MentalHealthPageViewModel.OptionItem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles view models for the Mental Health referral/assessment/outcome pages, their print views,
 * the {@code formmentalhealth} dispatcher/access-denied page, and the Ontario Mental Health Act
 * statutory forms (Form 1, Form 14, and Form 42).
 *
 * @since 2027-01-01
 */
@Service
public class MentalHealthFormPageAssembler {

    private static final String MENTAL_HEALTH_OBJECT = "_formMentalHealth";
    private static final String MENTAL_HEALTH_CLASS = "MentalHealth";
    private static final String DATA_FILES_PATH = "form/dataFiles";
    private static final String NUMERIC_ALERT = "This value must be numeric.";
    private static final String OUTCOME_SAVE_EXIT_CONFIRM =
            "Are you sure you wish to save this form and return to the encounter page?";
    private static final String UNSUPPORTED_CASE_ALERT = "case not covered";

    private static final List<String> REFERRAL_FIELDS = List.of(
            "r_rps1", "r_rps2", "r_rps3",
            "r_rpi1", "r_rpi2", "r_rpi3",
            "r_rmpi1", "r_rmpi2", "r_rmpi3",
            "r_ir1", "r_ir2", "r_ir3",
            "r_arm1", "r_arm2", "r_arm3");
    private static final List<String> ASSESSMENT_FIELDS = List.of(
            "a_aps1", "a_aps2", "a_aps3",
            "a_api1", "a_api2", "a_api3",
            "a_ampi1", "a_ampi2", "a_ampi3",
            "a_tp1", "a_tp2", "a_tp3");
    private static final List<String> OUTCOME_FIELDS = List.of(
            "o_sp1", "o_sp2", "o_sp3",
            "o_pe1", "o_pe2", "o_pe3",
            "o_d1", "o_d2", "o_d3",
            "o_pns1", "o_pns2", "o_pns3");

    private final FrmLabReqPreSetDao labReqPreSetDao;
    private final SecObjPrivilegeDao secObjPrivilegeDao;
    private final SecurityInfoManager securityInfoManager;

    public MentalHealthFormPageAssembler(
            FrmLabReqPreSetDao labReqPreSetDao,
            SecObjPrivilegeDao secObjPrivilegeDao,
            SecurityInfoManager securityInfoManager) {
        this.labReqPreSetDao = labReqPreSetDao;
        this.secObjPrivilegeDao = secObjPrivilegeDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Resolves a view model (and optional target view) for any Mental Health form route.
     *
     * @param request FormPageRequest immutable request context
     * @return Optional&lt;FormPageResolution&gt; populated for Mental Health views, or empty otherwise
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formmentalhealth" -> Optional.of(resolveDispatcher(request));
            case "formmhreferral" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthModel(request, "referral", null)));
            case "formmhassessment" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthModel(request, "assessment", null)));
            case "formmhoutcome" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthModel(request, "outcome", null)));
            case "formmhreferralprint" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthPrintModel(request, "referral")));
            case "formmhassessmentprint" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthPrintModel(request, "assessment")));
            case "formmhoutcomeprint" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthPrintModel(request, "outcome")));
            case "formMentalHealthForm1" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthActModel(request, "1")));
            case "formMentalHealthForm14" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthActModel(request, "14")));
            case "formMentalHealthForm42" -> Optional.of(FormPageResolution.ofModel(
                    buildMentalHealthActModel(request, "42")));
            default -> Optional.empty();
        };
    }

    private FormPageResolution resolveDispatcher(FormPageRequest request) {
        if (isLockedOut(request.user())) {
            return FormPageResolution.ofView("form/formmentalhealth", MentalHealthPageViewModel.denied());
        }
        if (request.formId() == 0) {
            return FormPageResolution.ofView("form/formmhreferral",
                    buildMentalHealthModel(request, "referral", null));
        }
        Properties props = loadMentalHealthRecord(request.user(), request.demographicNo(), request.formId());
        String lastVisited = LastVisitedPageResolver.resolve(
                props == null ? null : props.getProperty("c_lastVisited"), "referral", "assessment", "outcome");
        return FormPageResolution.ofView("form/formmh" + lastVisited,
                buildMentalHealthModel(request, lastVisited, props));
    }

    /**
     * Mirrors the legacy {@code <security:oscarSec objectName="_formMentalHealth" rights="o" reverse="true">}
     * rule using live database roles: everyone may open the page unless explicitly locked out with {@code o},
     * and missing user context fails closed.
     */
    private boolean isLockedOut(LoggedInInfo user) {
        String providerNo = user == null ? null : user.getLoggedInProviderNo();
        if (StringUtils.isBlank(providerNo)) {
            return true;
        }
        List<SecObjPrivilege> found = secObjPrivilegeDao.findByObjectNames(List.of(MENTAL_HEALTH_OBJECT));
        if (found == null || found.isEmpty()) {
            return false;
        }
        List<PrivilegeRow> rows = found.stream()
                .map(OscarRoleObjectPrivilege::toPrivilegeRow)
                .toList();
        List<String> activeRoles = new ArrayList<>();
        List<Secuserrole> roleRows = securityInfoManager.getRoles(user);
        if (roleRows != null) {
            for (Secuserrole role : roleRows) {
                if (role != null && role.getRoleName() != null) {
                    activeRoles.add(role.getRoleName());
                }
            }
        }
        String providerGroup = OscarRoleObjectPrivilege.providerGroup(securityInfoManager, providerNo);
        return OscarRoleObjectPrivilege.evaluateRows(
                rows, MENTAL_HEALTH_OBJECT, providerGroup, activeRoles, false, "o");
    }

    private MentalHealthPageViewModel buildMentalHealthModel(
            FormPageRequest request, String pageType, Properties preloaded) {
        String provNo = providerNoOf(request.user());
        Properties props = preloaded != null
                ? preloaded
                : loadMentalHealthRecord(request.user(), request.demographicNo(), request.formId());
        if (request.formId() == 0) {
            props = populateMentalHealthCustomer(props, provNo);
        }
        props.setProperty("c_lastVisited", pageType);

        if ("assessment".equals(pageType) && props.getProperty("a_formDate", "").isEmpty()) {
            props.setProperty("a_formDate", UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
        }

        String rosterWarning = null;
        if ("referral".equals(pageType)) {
            String rosterStatus = props.getProperty("demo_roster_status");
            if (rosterStatus != null && !"RO".equalsIgnoreCase(rosterStatus)) {
                rosterWarning = "Only rostered patients can be referred to Social Worker.\n(Roster Status: \""
                        + rosterStatus + "\")";
            }
        }

        Map<String, List<OptionItem>> options = loadOptionsFor(pageType);
        MentalHealthPageViewModel.Settings settings = buildSettings(request.locale(), pageType, rosterWarning);
        return new MentalHealthPageViewModel(
                "formmh" + pageType + ".jsp",
                request.demographicNo(),
                request.formId(),
                provNo,
                StringUtils.defaultString(request.param("provNo")),
                pageType,
                FormPageAssemblerSupport.propertiesToMap(props),
                options,
                Map.of(),
                settings);
    }

    private MentalHealthPageViewModel buildMentalHealthPrintModel(FormPageRequest request, String pageType) {
        Map<String, List<OptionItem>> options = loadOptionsFor(pageType);
        Map<String, String> values = request.parameters();
        Map<String, String> selectedLabels = new LinkedHashMap<>();
        for (Map.Entry<String, List<OptionItem>> entry : options.entrySet()) {
            String prefix = entry.getKey();
            List<OptionItem> items = entry.getValue();
            for (int slot = 1; slot <= 3; slot++) {
                String field = prefix + slot;
                selectedLabels.put(field, resolveOptionLabel(items, values.get(field)));
            }
        }
        return new MentalHealthPageViewModel(
                "formmh" + pageType + "print.jsp",
                request.demographicNo(),
                request.formId(),
                providerNoOf(request.user()),
                StringUtils.defaultString(request.param("provNo")),
                pageType,
                values,
                Map.of(),
                selectedLabels,
                null);
    }

    private MentalHealthActPageViewModel buildMentalHealthActModel(FormPageRequest request, String formNumber) {
        String formClass = "MentalHealthForm" + formNumber;
        String provNo = providerNoOf(request.user());
        Properties props = loadMentalHealthActRecord(formClass, request.user(), request.demographicNo(), request.formId(), provNo);

        String labType = request.param("labType");
        if (labType != null && request.formId() == 0) {
            props = labReqPreSetDao.fillPropertiesByLabType(labType, props);
        }

        String[] patientNames = props.getProperty("clientName", " , ").split(",", -1);
        String patientLastName = patientNames.length > 0 ? patientNames[0].trim() : "";
        String patientFirstName = patientNames.length > 1 ? patientNames[1].trim() : "";

        String[] patientDOB = props.getProperty("clientDOB", " / / ").split("/", -1);
        String patientBirthYear = patientDOB.length > 0 ? patientDOB[0].trim() : "";
        String patientBirthMonth = patientDOB.length > 1 ? patientDOB[1].trim() : "";
        String patientBirthDay = patientDOB.length > 2 ? patientDOB[2].trim() : "";

        boolean readOnly = request.param("readOnly") != null;
        Locale locale = request.locale();
        String dateOrder = "1".equals(formNumber) ? "ymd" : "dmyOrYmd";
        List<String> dateFields = switch (formNumber) {
            case "1" -> List.of("onDate", "todayDate");
            case "14" -> List.of("signatureDate");
            default -> List.of("dateOfExamination", "dateOfSign", "dateOfOrder", "dateOfSign2");
        };
        String invalidDateKey = "1".equals(formNumber)
                ? "form.mentalHealthForm1.invalidDate"
                : "form.mentalHealthAct.invalidDate";

        MentalHealthActPageViewModel.Settings settings = new MentalHealthActPageViewModel.Settings(
                formNumber,
                dateOrder,
                dateFields,
                LocaleUtils.getMessage(locale, invalidDateKey),
                LocaleUtils.getMessage(locale, "global.msgSaveExit"),
                LocaleUtils.getMessage(locale, "global.msgNotSave"));

        return new MentalHealthActPageViewModel(
                "formMentalHealthForm" + formNumber + ".jsp",
                request.formId(),
                StringUtils.defaultString(request.param("provNo")),
                readOnly,
                patientLastName,
                patientFirstName,
                patientBirthYear,
                patientBirthMonth,
                patientBirthDay,
                FormPageAssemblerSupport.propertiesToMap(props),
                settings);
    }

    private MentalHealthPageViewModel.Settings buildSettings(Locale locale, String pageType, String rosterWarning) {
        String saveConfirm = LocaleUtils.getMessage(locale, "global.msgWannaSave");
        String saveExitConfirm = switch (pageType) {
            case "referral" -> LocaleUtils.getMessage(locale, "global.msgSaveExit");
            case "assessment" -> LocaleUtils.getMessage(locale, "form.mhAssessment.saveExitConfirm");
            default -> OUTCOME_SAVE_EXIT_CONFIRM;
        };
        String exitConfirm = LocaleUtils.getMessage(locale, "global.msgNotSave");
        String invalidDatePrefix = "outcome".equals(pageType)
                ? LocaleUtils.getMessage(locale, "global.msgInvalidDatePrefix")
                : "";
        String unsupportedCaseAlert = "outcome".equals(pageType) ? UNSUPPORTED_CASE_ALERT : "";
        List<String> catalogueFields = switch (pageType) {
            case "referral" -> REFERRAL_FIELDS;
            case "assessment" -> ASSESSMENT_FIELDS;
            default -> OUTCOME_FIELDS;
        };
        return new MentalHealthPageViewModel.Settings(
                pageType,
                rosterWarning,
                saveConfirm,
                saveExitConfirm,
                exitConfirm,
                NUMERIC_ALERT,
                invalidDatePrefix,
                unsupportedCaseAlert,
                catalogueFields);
    }

    private Map<String, List<OptionItem>> loadOptionsFor(String pageType) {
        Map<String, List<OptionItem>> options = new LinkedHashMap<>();
        switch (pageType) {
            case "referral":
                options.put("r_rps", loadCatalogue("mhReferral/PsychiatricSymptoms.txt"));
                options.put("r_rpi", loadCatalogue("mhReferral/PsychosocialIssues.txt"));
                options.put("r_rmpi", loadCatalogue("mhReferral/MedPhyIssues.txt"));
                options.put("r_ir", loadCatalogue("mhReferral/InterventionsRequested.txt"));
                options.put("r_arm", loadCatalogue("mhReferral/AdviceRegardingManagement.txt"));
                break;
            case "assessment":
                options.put("a_aps", loadCatalogue("mhAssessment/PsychiatricSymptoms.txt"));
                options.put("a_api", loadCatalogue("mhAssessment/PsychosocialIssues.txt"));
                options.put("a_ampi", loadCatalogue("mhAssessment/MedPhyIssues.txt"));
                options.put("a_tp", loadCatalogue("mhAssessment/TreatmentPlan.txt"));
                break;
            default:
                options.put("o_sp", loadCatalogue("mhOutcome/ServicesProvided.txt"));
                options.put("o_pe", loadCatalogue("mhOutcome/ProblemsEncountered.txt"));
                options.put("o_d", loadCatalogue("mhOutcome/Disposition.txt"));
                options.put("o_pns", loadCatalogue("mhOutcome/PatientNotSeen.txt"));
                break;
        }
        return options;
    }

    List<OptionItem> loadCatalogue(String fileName) {
        String[] raw = new EctFileUtil().loadData(fileName, "", DATA_FILES_PATH);
        if (raw == null) {
            return List.of();
        }
        List<OptionItem> items = new ArrayList<>();
        for (int i = 0; i < raw.length; i++) {
            if (raw[i] != null) {
                items.add(new OptionItem(i + 1, raw[i]));
            }
        }
        return List.copyOf(items);
    }

    Properties loadMentalHealthRecord(LoggedInInfo user, int demographicNo, int formId) {
        try {
            FrmRecord rec = new FrmRecordFactory().factory(MENTAL_HEALTH_CLASS);
            return rec.getFormRecord(user, demographicNo, formId);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load Mental Health form record", e);
        }
    }

    Properties populateMentalHealthCustomer(Properties props, String provNo) {
        FrmRecord rec = new FrmRecordFactory().factory(MENTAL_HEALTH_CLASS);
        return ((FrmMentalHealthRecord) rec).getFormCustRecord(props, provNo);
    }

    Properties loadMentalHealthActRecord(
            String formClass, LoggedInInfo user, int demographicNo, int formId, String provNo) {
        try {
            FrmRecord rec = new FrmRecordFactory().factory(formClass);
            Properties props = rec.getFormRecord(user, demographicNo, formId);
            if (rec instanceof FrmMentalHealthForm1Record form1) {
                return form1.getFormCustRecord(props, provNo);
            }
            if (rec instanceof FrmMentalHealthForm14Record form14) {
                return form14.getFormCustRecord(props, provNo);
            }
            if (rec instanceof FrmMentalHealthForm42Record form42) {
                return form42.getFormCustRecord(props, provNo);
            }
            return props;
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load Mental Health Act form record", e);
        }
    }

    private static String resolveOptionLabel(List<OptionItem> items, String rawIndex) {
        if (StringUtils.isBlank(rawIndex)) {
            return "";
        }
        int number;
        try {
            number = Integer.parseInt(rawIndex.trim());
        } catch (NumberFormatException ignored) {
            return "";
        }
        for (OptionItem item : items) {
            if (item.number() == number) {
                return item.label();
            }
        }
        return "";
    }

    private static String providerNoOf(LoggedInInfo user) {
        return user == null ? "" : StringUtils.defaultString(user.getLoggedInProviderNo());
    }
}
