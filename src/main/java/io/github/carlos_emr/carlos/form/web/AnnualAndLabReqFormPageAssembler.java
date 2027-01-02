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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalFormType;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmLabReq07Record;
import io.github.carlos_emr.carlos.form.FrmLabReq10Record;
import io.github.carlos_emr.carlos.form.FrmLabReqRecord;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.LegacyLabOrder;
import io.github.carlos_emr.carlos.form.web.LabReqFormPageViewModel.ClinicInfo;
import io.github.carlos_emr.carlos.form.web.LabReqFormPageViewModel.LetterheadAddress;
import io.github.carlos_emr.carlos.form.web.LabReqFormPageViewModel.LetterheadConfig;
import io.github.carlos_emr.carlos.form.web.LabReqFormPageViewModel.LetterheadOption;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * View-model assembler for the Annual Health Review forms ({@code formannual}, {@code formannualV2},
 * {@code formannualfemale}, {@code formannualfemaleV2}, {@code formannualfemaleprint},
 * {@code formannualmale}, {@code formannualmaleV2}) and the Ontario laboratory requisitions
 * ({@code formlabreq}, {@code formlabreq07}, {@code formlabreq10}).
 *
 * @since 2027-01-01
 */
@Service
public class AnnualAndLabReqFormPageAssembler {

    private static final Set<String> PHO_WARNING_LAB_TYPES = Set.of(
            "AnteNatal", "Fulstdf", "Fulstdm", "Gstdm", "HIV");

    private final ClinicalFormService clinicalFormService;
    private final DemographicManager demographicManager;
    private final FrmLabReqPreSetDao labReqPreSetDao;
    private final ProviderDao providerDao;
    private final ClinicDAO clinicDao;
    private final ProgramDao programDao;
    private final UserPropertyDAO userPropertyDao;

    public AnnualAndLabReqFormPageAssembler(
            ClinicalFormService clinicalFormService,
            DemographicManager demographicManager,
            FrmLabReqPreSetDao labReqPreSetDao,
            ProviderDao providerDao,
            ClinicDAO clinicDao,
            @Qualifier("programDao") ProgramDao programDao,
            UserPropertyDAO userPropertyDao) {
        this.clinicalFormService = clinicalFormService;
        this.demographicManager = demographicManager;
        this.labReqPreSetDao = labReqPreSetDao;
        this.providerDao = providerDao;
        this.clinicDao = clinicDao;
        this.programDao = programDao;
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Resolves an Annual Health Review or Ontario lab requisition view into its view model and
     * optional dispatched target view.
     *
     * @param request FormPageRequest request context snapshot
     * @return Optional&lt;FormPageResolution&gt; resolved page model, or empty if this assembler does not own the view
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request) {
        return resolve(request, null);
    }

    /**
     * Resolves an Annual Health Review or Ontario lab requisition view, optionally supplying a
     * prenatal handoff draft read from the HTTP session ({@code labReq07<demoNo>} or
     * {@code labReq10<demoNo>}) when {@code formId == 0} and {@code fromSession=true}.
     *
     * @param request      FormPageRequest request context snapshot
     * @param sessionDraft Properties optional session handoff draft, may be {@code null}
     * @return Optional&lt;FormPageResolution&gt; resolved page model, or empty if this assembler does not own the view
     */
    public Optional<FormPageResolution> resolve(FormPageRequest request, Properties sessionDraft) {
        if (request == null || request.view() == null) {
            return Optional.empty();
        }
        return switch (request.view()) {
            case "formannual", "formannualV2" -> Optional.of(resolveAnnualDispatch(request));
            case "formannualfemale", "formannualfemaleV2", "formannualfemaleprint",
                    "formannualmale", "formannualmaleV2" ->
                    Optional.of(FormPageResolution.ofModel(assembleAnnual(request, request.view())));
            case "formlabreq" -> Optional.of(FormPageResolution.ofModel(
                    assembleLabReq(request, "LabReq", "formlabreq.jsp", null)));
            case "formlabreq07" -> Optional.of(FormPageResolution.ofModel(
                    assembleLabReq(request, "LabReq07", "formlabreq07.jsp", sessionDraft)));
            case "formlabreq10" -> Optional.of(FormPageResolution.ofModel(
                    assembleLabReq(request, "LabReq10", "formlabreq10.jsp", sessionDraft)));
            default -> Optional.empty();
        };
    }

    /**
     * Creates the legacy {@link FrmRecord} reader for the requested lab requisition edition.
     * Package-private so unit tests can substitute a stub record reader without a Spring factory.
     *
     * @param formClass String lab requisition class suffix ({@code LabReq}, {@code LabReq07}, or {@code LabReq10})
     * @return FrmRecord instantiated reader
     */
    FrmRecord createLabReqRecord(String formClass) {
        return new FrmRecordFactory().factory(formClass);
    }

    private FormPageResolution resolveAnnualDispatch(FormPageRequest request) {
        Demographic demographic = demographicManager.getDemographic(request.user(), request.demographicNo());
        String sex = demographic == null ? "" : StringUtils.trimToEmpty(demographic.getSex());
        boolean female = "F".equalsIgnoreCase(sex);
        String targetView = "formannualV2".equals(request.view())
                ? (female ? "formannualfemaleV2" : "formannualmaleV2")
                : (female ? "formannualfemale" : "formannualmale");
        return FormPageResolution.ofView("form/" + targetView, assembleAnnual(request, targetView));
    }

    private AnnualFormPageViewModel assembleAnnual(FormPageRequest request, String targetView) {
        ClinicalFormType<?> formType = ClinicalForms.forView(targetView)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported annual form view"));
        Properties props = clinicalFormService.load(
                request.user(), formType, request.demographicNo(), request.formId());
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(props);
        return new AnnualFormPageViewModel(
                formType.formClass(),
                targetView + ".jsp",
                String.valueOf(request.demographicNo()),
                request.formId(),
                StringUtils.defaultString(request.param("provNo")),
                sessionProviderNo(request),
                request.viewOnly(),
                values);
    }

    private LabReqFormPageViewModel assembleLabReq(
            FormPageRequest request, String formClass, String formLink, Properties sessionDraft) {
        boolean isLegacy = "LabReq".equals(formClass);
        boolean is07 = "LabReq07".equals(formClass);
        boolean is10 = "LabReq10".equals(formClass);
        int demoNo = request.demographicNo();
        int formId = request.formId();
        String sessionProvNo = sessionProviderNo(request);
        boolean handoff = !isLegacy && formId == 0 && "true".equals(request.param("fromSession"));

        Properties props = handoff ? sessionDraft : null;
        boolean draftFound = props != null;
        if (props == null) {
            props = loadLabReqProperties(request, formClass, demoNo, formId, sessionProvNo);
        }

        String labType = request.param("labType");
        LegacyLabOrder order = new LegacyLabOrder(
                formClass, formId, props, handoff, draftFound, labType, labReqPreSetDao);
        Properties prepared = order.values();
        Map<String, String> values = FormPageAssemblerSupport.propertiesToMap(prepared);

        CarlosProperties carlosProps = CarlosProperties.getInstance();
        String clinicCode = carlosProps.getProperty("clinic_code");
        String additionalInfo = isLegacy
                ? prepared.getProperty("aci", "")
                : prepared.getProperty("aci", formId == 0 && clinicCode != null ? " \n" + clinicCode : "");

        boolean showFamilyPhysician = isLegacy
                || !"true".equals(carlosProps.getProperty("lab_req_override", "true"));
        String familyPhysicianLabel = carlosProps.getProperty("clinic_no", "").startsWith("1022")
                ? "Physician:"
                : "Family Physician:";

        String chartNoHiddenValue = "";
        if (!isLegacy && "true".equals(carlosProps.getProperty("lab_req_include_chartno", "false"))) {
            chartNoHiddenValue = LocaleUtils.getMessage(request.locale(), "encounter.form.labreq.patientChartNo")
                    + ":" + prepared.getProperty("patientChartNo", "");
        }

        String patientName = prepared.getProperty("patientName", " , ");
        String[] patientNames = patientName.split(",");
        String patientLastName = patientNames.length > 0 ? patientNames[0].trim() : "";
        String patientFirstName = patientNames.length > 1 ? patientNames[1].trim() : "";
        String[] patientDob = LegacyLabOrder.birthDateParts(prepared.getProperty("birthDate"));

        String defaultDateSigned = isLegacy
                ? ""
                : prepared.getProperty("b_dateSigned", UtilDateUtilities.getToday("yyyy-MM-dd"));

        ClinicInfo defaultClinic = ClinicInfo.EMPTY;
        List<LetterheadOption> letterheadOptions = List.of();
        LetterheadConfig letterheadConfig = LetterheadConfig.EMPTY;
        if (is10) {
            Clinic clinic = clinicDao.getClinic();
            defaultClinic = toClinicInfo(clinic);
            letterheadConfig = buildLetterheadConfig(defaultClinic, prepared.getProperty("letterhead", "-1"));
            letterheadOptions = buildLetterheadOptions(prepared.getProperty("letterhead", "-1"));
        }

        boolean readOnly = request.param("readOnly") != null;
        boolean showPhoWarning = (is07 || is10) && labType != null && PHO_WARNING_LAB_TYPES.contains(labType);

        return new LabReqFormPageViewModel(
                formClass,
                formLink,
                demoNo,
                formId,
                StringUtils.defaultString(request.param("provNo")),
                readOnly,
                request.viewOnly(),
                StringUtils.defaultString(labType),
                showPhoWarning,
                values,
                order.warnings(),
                order.hasCoverageConflict(),
                patientDob[0].isEmpty(),
                patientLastName,
                patientFirstName,
                patientDob[0].trim(),
                patientDob[1].trim(),
                patientDob[2].trim(),
                showFamilyPhysician,
                familyPhysicianLabel,
                additionalInfo,
                chartNoHiddenValue,
                defaultDateSigned,
                defaultClinic,
                letterheadOptions,
                letterheadConfig);
    }

    private Properties loadLabReqProperties(
            FormPageRequest request, String formClass, int demoNo, int formId, String sessionProvNo) {
        FrmRecord rec = createLabReqRecord(formClass);
        if (rec == null) {
            throw new IllegalStateException("Lab requisition record reader could not be created");
        }
        try {
            Properties props = rec.getFormRecord(request.user(), demoNo, formId);
            if ("LabReq".equals(formClass)) {
                int numericProvNo = Integer.parseInt(sessionProvNo.trim());
                return ((FrmLabReqRecord) rec).getFormCustRecord(props, numericProvNo);
            }
            if ("LabReq07".equals(formClass)) {
                return ((FrmLabReq07Record) rec).getFormCustRecord(request.user(), props, sessionProvNo);
            }
            return ((FrmLabReq10Record) rec).getFormCustRecord(props, sessionProvNo);
        } catch (SQLException failure) {
            throw new IllegalStateException("Unable to load lab requisition record", failure);
        }
    }

    private LetterheadConfig buildLetterheadConfig(ClinicInfo defaultClinic, String currentLetterhead) {
        Map<String, LetterheadAddress> entries = new LinkedHashMap<>();
        List<Provider> providers = providerDao.getActiveProviders();
        if (providers != null) {
            for (Provider provider : providers) {
                if (provider == null || provider.getProviderNo() == null
                        || "-1".equalsIgnoreCase(provider.getProviderNo())) {
                    continue;
                }
                entries.put("prov_" + provider.getProviderNo(), toProviderLetterheadAddress(provider, defaultClinic));
            }
        }
        if (CarlosProperties.getInstance().getBooleanProperty("consultation_program_letterhead_enabled", "true")) {
            List<Program> programs = programDao.getAllActivePrograms();
            if (programs != null) {
                for (Program program : programs) {
                    if (program == null) {
                        continue;
                    }
                    String address = StringUtils.isNotBlank(program.getAddress())
                            ? program.getAddress().trim()
                            : (defaultClinic.address() + "  " + defaultClinic.city() + "   "
                            + defaultClinic.province() + "  " + defaultClinic.postal()).trim();
                    entries.put("prog_" + program.getId(), new LetterheadAddress(address, "", "", ""));
                }
            }
        }
        return new LetterheadConfig(defaultClinic, entries);
    }

    private List<LetterheadOption> buildLetterheadOptions(String currentLetterhead) {
        String selectedValue = StringUtils.defaultIfEmpty(currentLetterhead, "-1");
        List<LetterheadOption> options = new ArrayList<>();
        List<Provider> providers = providerDao.getActiveProviders();
        if (providers != null) {
            for (Provider provider : providers) {
                if (provider == null || provider.getProviderNo() == null
                        || "-1".equals(provider.getProviderNo())) {
                    continue;
                }
                if (provider.getFirstName() == null && provider.getLastName() == null) {
                    continue;
                }
                String firstName = StringUtils.defaultString(provider.getFirstName());
                if (!firstName.contains("Dr.")) {
                    firstName = "Dr. " + firstName;
                }
                String label = (firstName + " " + StringUtils.defaultString(provider.getLastName())).trim();
                boolean selected = !"-1".equals(selectedValue) && provider.getProviderNo().equals(selectedValue);
                options.add(new LetterheadOption(provider.getProviderNo(), label, selected));
            }
        }
        if (CarlosProperties.getInstance().getBooleanProperty("consultation_program_letterhead_enabled", "true")) {
            List<Program> programs = programDao.getAllActivePrograms();
            if (programs != null) {
                for (Program program : programs) {
                    if (program == null) {
                        continue;
                    }
                    String optionValue = "prog_" + program.getId();
                    boolean selected = !"-1".equals(selectedValue) && selectedValue.equals(optionValue);
                    options.add(new LetterheadOption(optionValue, StringUtils.defaultString(program.getName()), selected));
                }
            }
        }
        return options;
    }

    private LetterheadAddress toProviderLetterheadAddress(Provider provider, ClinicInfo defaultClinic) {
        String address = StringUtils.isNotEmpty(provider.getAddress())
                ? provider.getAddress()
                : defaultClinic.address();
        String city = defaultClinic.city();
        String province = defaultClinic.province();
        String postal = defaultClinic.postal();

        String rxAddress = readUserProp(provider.getProviderNo(), "rxAddress");
        if (StringUtils.isNotEmpty(rxAddress)) {
            address = rxAddress;
            city = readUserProp(provider.getProviderNo(), "rxCity");
            province = readUserProp(provider.getProviderNo(), "rxProvince");
            postal = readUserProp(provider.getProviderNo(), "rxPostal");
        }
        return new LetterheadAddress(address, city, province, postal);
    }

    private String readUserProp(String providerNo, String key) {
        UserProperty prop = userPropertyDao.getProp(providerNo, key);
        return prop == null ? "" : StringUtils.defaultString(prop.getValue());
    }

    private static ClinicInfo toClinicInfo(Clinic clinic) {
        if (clinic == null) {
            return ClinicInfo.EMPTY;
        }
        return new ClinicInfo(
                clinic.getClinicName(),
                clinic.getClinicAddress(),
                clinic.getClinicCity(),
                clinic.getClinicProvince(),
                clinic.getClinicPostal());
    }

    private static String sessionProviderNo(FormPageRequest request) {
        return request.user() == null ? "" : StringUtils.defaultString(request.user().getLoggedInProviderNo());
    }
}
