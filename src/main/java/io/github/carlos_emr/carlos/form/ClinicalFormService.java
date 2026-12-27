/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormEntity;
import io.github.carlos_emr.carlos.form.model.clinical.FormDischargeSummary;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Patient-bound load, transactional version save, and helper lookups for the 22 single-table
 * clinical forms migrated from JDBC {@code Frm*Record} classes to JPA (issue #5693).
 *
 * <p>Reached through its Spring proxy so every save runs in a transaction and joins an enclosing
 * one. Each save appends a new version attributed to the authenticated provider; when opened from
 * a prior version, that source version is verified to belong to the same patient and left
 * unchanged. Optional {@code save_as_xml} interchange copies are published only after commit.</p>
 *
 * @since 2026-12-26
 */
@Service
public class ClinicalFormService {
    private static final String STATUTORY_EDITED_FORMAT = "yyyy-MM-dd HH:mm:ss";

    private final ClinicalFormDao forms;
    private final DemographicManager demographics;
    private final SecurityInfoManager security;
    private final ClinicDAO clinicDao;
    private final ProviderDataDao providerDataDao;
    private final ProfessionalSpecialistDao specialistDao;
    private final DemographicDao demographicDao;
    private final ProgramDao programDao;
    private final AdmissionDao admissionDao;
    private final AllergyDao allergyDao;
    private final CaseManagementIssueDAO caseManagementIssueDao;
    private final DrugDao drugDao;

    /**
     * Constructs the clinical form service with its JPA repositories and access managers.
     *
     * @param forms                  the patient-bound clinical form DAO
     * @param demographics           reads the patient master record for form prefill
     * @param security               checks form and patient-record privileges
     * @param clinicDao              reads clinic details for clinic-prefilled forms
     * @param providerDataDao        reads provider names and billing numbers
     * @param specialistDao          reads specialist details for Consultant letterhead lookups
     * @param demographicDao         reads patient rows for legacy JSP helper entry points
     * @param programDao             reads CAISI program names for Discharge Summary
     * @param admissionDao           reads current program admissions for Discharge Summary
     * @param allergyDao             reads patient allergies for Discharge Summary
     * @param caseManagementIssueDao reads unresolved issues for Discharge Summary
     * @param drugDao                reads active prescriptions for Discharge Summary
     */
    @Autowired
    public ClinicalFormService(
            ClinicalFormDao forms,
            DemographicManager demographics,
            SecurityInfoManager security,
            ClinicDAO clinicDao,
            ProviderDataDao providerDataDao,
            ProfessionalSpecialistDao specialistDao,
            @Qualifier("demographicDao") DemographicDao demographicDao,
            @Qualifier("programDao") ProgramDao programDao,
            AdmissionDao admissionDao,
            @Qualifier("allergyDao") AllergyDao allergyDao,
            @Qualifier("caseManagementIssueDAO") CaseManagementIssueDAO caseManagementIssueDao,
            @Qualifier("drugDao") DrugDao drugDao) {
        this.forms = forms;
        this.demographics = demographics;
        this.security = security;
        this.clinicDao = clinicDao;
        this.providerDataDao = providerDataDao;
        this.specialistDao = specialistDao;
        this.demographicDao = demographicDao;
        this.programDao = programDao;
        this.admissionDao = admissionDao;
        this.allergyDao = allergyDao;
        this.caseManagementIssueDao = caseManagementIssueDao;
        this.drugDao = drugDao;
    }

    /**
     * Loads a patient's saved clinical form version, or builds the prefilled properties for a new
     * version. Reading the master record may write a health-care-team audit, so this transaction
     * permits writes.
     *
     * @param actor   the authenticated caller
     * @param type    the clinical form descriptor
     * @param patient the positive demographic number
     * @param id      the saved version ID, or a non-positive value for a new form
     * @return the legacy form properties
     * @throws SecurityException        if the actor lacks access, or a positive ID is missing or another patient's
     * @throws IllegalArgumentException if the patient number is not positive
     */
    @Transactional
    public Properties load(LoggedInInfo actor, ClinicalFormType<?> type, int patient, int id) {
        require(actor, patient, "r");
        if (id > 0) {
            Properties values = savedValues(type, patient, id);
            refreshSavedProperties(actor, type, patient, values);
            return values;
        }
        return prefillNewProperties(actor, type, patient);
    }

    /**
     * Refuses, before a clinical form JSP renders, what {@link #load} would refuse while it
     * renders: missing form/patient privilege, or a positive version ID that is absent or belongs
     * to another patient.
     *
     * @param actor   the authenticated caller
     * @param type    the clinical form descriptor
     * @param patient the positive demographic number
     * @param id      the saved version ID, or a non-positive value for a new form
     * @throws SecurityException        if the actor lacks access, or a positive ID is missing or another patient's
     * @throws IllegalArgumentException if the patient number is not positive
     */
    @Transactional(readOnly = true)
    public void requireReadable(LoggedInInfo actor, ClinicalFormType<?> type, int patient, int id) {
        require(actor, patient, "r");
        if (id > 0) {
            requireVersion(type, patient, id);
        }
    }

    /**
     * Appends a new clinical form version without modifying any prior version. Joins an enclosing
     * transaction when present; publishes any {@code save_as_xml} copy only after commit.
     *
     * @param actor    the authenticated caller supplying the provider identifier
     * @param type     the clinical form descriptor
     * @param patient  the positive demographic number
     * @param sourceId the patient's source version ID, or a non-positive value for a new form
     * @param values   the posted form fields; submitted patient, provider and ID values are not trusted
     * @return the generated version ID (subject to rollback of any enclosing transaction)
     * @throws SecurityException        if the actor lacks access, or a positive source ID is missing or another patient's
     * @throws IllegalArgumentException if the patient number is not positive or a required provider ID is invalid
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public int saveVersion(LoggedInInfo actor, ClinicalFormType<?> type, int patient, int sourceId,
            Properties values) {
        require(actor, patient, "w");
        return insert(actor, type, patient, sourceId, values);
    }

    /**
     * Loads a Discharge Summary record for the CAISI JSP entry points
     * ({@code formDischargeSummary.jsp} and {@code formDischargeSummaryPrint.jsp}), which pass
     * patient, version, provider, and program identifiers without {@link LoggedInInfo} after the
     * view gate has already verified access.
     *
     * @param demographicNo the positive patient demographic number
     * @param existingId    the saved version ID, or a non-positive value for a new form
     * @param providerNo    the active provider identifier including any leading zeros
     * @param programNo     the active CAISI program number, or {@code <= 0} when none is active
     * @return the Discharge Summary properties
     * @throws SecurityException        if a positive {@code existingId} is missing or belongs to another patient
     * @throws IllegalArgumentException if {@code demographicNo} is not positive
     */
    @Transactional(readOnly = true)
    public Properties loadDischargeSummaryCaisi(int demographicNo, int existingId, String providerNo, int programNo) {
        if (demographicNo <= 0) {
            throw new IllegalArgumentException("A positive patient identifier is required");
        }
        if (existingId > 0) {
            FormDischargeSummary saved = requireVersion(ClinicalForms.DISCHARGE_SUMMARY, demographicNo, existingId);
            return ClinicalFormValues.toProperties(ClinicalForms.DISCHARGE_SUMMARY, saved);
        }

        Properties props = new Properties();
        if (programNo > 0) {
            Program program = programDao.getProgram(programNo);
            if (program != null && program.getName() != null) {
                props.setProperty("programName", StringUtils.trimToEmpty(program.getName()));
            }
        }

        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo != null) {
            Date dob = birthDate(demo);
            props.setProperty("demographic_no", String.valueOf(demographicNo));
            props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(),
                    ClinicalFormValues.DEFAULT_DATE_FORMAT));
            props.setProperty("birthDate", UtilDateUtilities.DateToString(dob, ClinicalFormValues.DEFAULT_DATE_FORMAT));
            props.setProperty("clientName", concatLastFirst(demo));
            props.setProperty("ohip", concatNullable(demo.getHin(), demo.getVer()));
        }

        ProviderData provider = providerDataDao.findByProviderNo(providerNo);
        if (provider != null) {
            props.setProperty("providerName", concatLastFirst(provider.getLastName(), provider.getFirstName()));
        }

        if (programNo > 0) {
            Admission admission = admissionDao.getCurrentAdmission(programNo, demographicNo);
            if (admission != null && admission.getAdmissionDate() != null) {
                props.setProperty("admitDate", UtilDateUtilities.DateToString(
                        admission.getAdmissionDate(), ClinicalFormValues.DEFAULT_DATE_FORMAT));
            }
        }

        List<Allergy> allergies = allergyDao.findAllergies(demographicNo);
        StringBuilder allergiesText = new StringBuilder();
        if (allergies != null) {
            for (Allergy allergy : allergies) {
                if (allergiesText.length() > 0) {
                    allergiesText.append(",");
                }
                allergiesText.append(StringUtils.defaultString(allergy.getDescription()));
            }
        }
        props.setProperty("allergies", allergiesText.toString());

        List<CaseManagementIssue> unresolved = caseManagementIssueDao.getIssuesByDemographicOrderActive(
                demographicNo, Boolean.FALSE);
        StringBuilder issuesText = new StringBuilder();
        if (unresolved != null) {
            for (CaseManagementIssue cmi : unresolved) {
                Issue issue = cmi.getIssue();
                if (issue != null) {
                    if (issuesText.length() > 0) {
                        issuesText.append(";");
                    }
                    issuesText.append(StringUtils.trimToEmpty(issue.getDescription()));
                }
            }
        }
        props.setProperty("currentIssues", issuesText.toString());

        List<Drug> activeDrugs = drugDao.findByDemographicIdOrderByDate(demographicNo, Boolean.FALSE);
        StringBuilder prescriptions = new StringBuilder();
        if (activeDrugs != null) {
            for (Drug drug : activeDrugs) {
                prescriptions.append(StringUtils.trimToEmpty(drug.getSpecial()));
            }
        }
        props.setProperty("prescriptionSummary", prescriptions.toString());
        return props;
    }

    /**
     * Resolves the {@code "Dr. <first> <last>"} display name used by {@code formConsultant.jsp}.
     *
     * @param providerNo the provider identifier including any leading zeros
     * @return the formatted provider name, or {@code ""} when not found
     */
    @Transactional(readOnly = true)
    public String findConsultantProviderName(String providerNo) {
        ProviderData provider = providerDataDao.findByProviderNo(providerNo);
        if (provider == null) {
            return "";
        }
        return StringUtils.trimToEmpty("Dr. " + StringUtils.defaultString(provider.getFirstName())
                + " " + StringUtils.defaultString(provider.getLastName()));
    }

    /**
     * Populates {@code refdocno} from the patient's {@code family_doctor} {@code <rdohip>} tag
     * for {@code formConsultant.jsp}.
     *
     * @param props         the target form properties
     * @param demographicNo the patient's demographic number
     * @return {@code props}
     */
    @Transactional(readOnly = true)
    public Properties populateConsultantInitialRefDoc(Properties props, int demographicNo) {
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo != null) {
            String refdocno = extractRdohip(demo.getFamilyDoctor());
            if (!refdocno.isEmpty()) {
                props.setProperty("refdocno", refdocno);
            }
        }
        return props;
    }

    /**
     * Populates specialist recipient fields ({@code t_name}, {@code t_address}, {@code t_phone},
     * {@code t_fax}) for {@code formConsultant.jsp}.
     *
     * @param props            the target form properties
     * @param billingReferralNo the specialist's referral number
     * @return {@code props}
     */
    @Transactional(readOnly = true)
    public Properties populateConsultantSpecialist(Properties props, String billingReferralNo) {
        ProfessionalSpecialist specialist = specialistDao.getByReferralNo(billingReferralNo);
        if (specialist != null) {
            props.setProperty("t_name", "Dr. " + StringUtils.defaultString(specialist.getFirstName())
                    + " " + StringUtils.defaultString(specialist.getLastName()));
            props.setProperty("t_address", StringUtils.defaultString(specialist.getStreetAddress()));
            props.setProperty("t_phone", StringUtils.defaultString(specialist.getPhoneNumber()));
            props.setProperty("t_fax", StringUtils.defaultString(specialist.getFaxNumber()));
        }
        return props;
    }

    /**
     * Populates {@code c_referredBy} ({@code "Last, First"}) for {@code formmhreferral.jsp},
     * {@code formmhassessment.jsp}, and {@code formmhoutcome.jsp}.
     *
     * @param props      the target form properties
     * @param providerNo the referring provider identifier including any leading zeros
     * @return {@code props}
     */
    @Transactional(readOnly = true)
    public Properties populateMentalHealthReferredBy(Properties props, String providerNo) {
        ProviderData provider = providerDataDao.findByProviderNo(providerNo);
        if (provider != null) {
            props.setProperty("c_referredBy", concatLastFirst(provider.getLastName(), provider.getFirstName()));
        }
        return props;
    }

    /**
     * Populates {@code reqProvName}, {@code provName}, and {@code practitionerNo} for the Ontario
     * Mental Health Act statutory forms (Form 1, Form 14, Form 42), falling back to the patient's
     * provider OHIP number when the selected provider has none.
     *
     * @param props  the target form properties (containing {@code demoProvider})
     * @param provNo the selected provider number
     * @return {@code props}
     */
    @Transactional(readOnly = true)
    public Properties populateMentalHealthStatutoryProviders(Properties props, String provNo) {
        String demoProvider = props.getProperty("demoProvider", "");
        if (demoProvider.isEmpty()) {
            return props;
        }

        if (demoProvider.equals(provNo)) {
            ProviderData provider = providerDataDao.findByProviderNo(provNo);
            if (provider != null) {
                String name = concatLastFirst(provider.getLastName(), provider.getFirstName());
                String num = StringUtils.trimToEmpty(provider.getOhipNo());
                props.setProperty("reqProvName", name);
                props.setProperty("provName", name);
                props.setProperty("practitionerNo", PractitionerNumber.ohipRequisition(num, "00"));
            }
        } else {
            String num = "";
            ProviderData selected = providerDataDao.findByProviderNo(provNo);
            if (selected != null) {
                num = StringUtils.trimToEmpty(selected.getOhipNo());
                props.setProperty("reqProvName", concatLastFirst(selected.getLastName(), selected.getFirstName()));
                props.setProperty("practitionerNo", PractitionerNumber.ohipRequisition(num, "00"));
            }

            ProviderData patientProvider = providerDataDao.findByProviderNo(demoProvider);
            if (patientProvider != null) {
                if (num.isEmpty()) {
                    num = StringUtils.trimToEmpty(patientProvider.getOhipNo());
                    props.setProperty("practitionerNo", PractitionerNumber.ohipRequisition(num, "00"));
                }
                props.setProperty("provName", concatLastFirst(
                        patientProvider.getLastName(), patientProvider.getFirstName()));
            }
        }
        return props;
    }

    private <E extends ClinicalFormEntity> int insert(LoggedInInfo actor, ClinicalFormType<E> type, int patient,
            int sourceId, Properties values) {
        if (sourceId > 0) {
            requireVersion(type, patient, sourceId);
        }
        E form = ClinicalFormValues.fromProperties(type, values);
        String provider = form.hasProviderColumn() ? authenticatedProvider(actor) : null;
        // A numeric prefix or a stripped leading zero could identify a different provider.
        // bindHeader maps null to SQL NULL, or to the Discharge Summary's required default 0.
        Integer providerNo = provider != null && provider.matches("0|[1-9][0-9]*") ? Integer.valueOf(provider) : null;
        Date now = FormXmlArchive.currentSecond();
        Date edited = FormXmlArchive.nextEditTime(type.table(), patient, now,
                forms.lockAndFindEditsSince(type.entity(), patient, now));
        Date created = ClinicalFormValues.parseDate(values.getProperty("formCreated"), type.dateFormat());
        form.bindHeader(patient, providerNo, created, edited);
        forms.persist(form);
        forms.flush();
        int newId = form.versionId();
        if (provider != null && providerNo == null) {
            // Frm2Action's usual activity log is asynchronous. Commit exact attribution with the version.
            LogAction.addLogStrict(provider, "ClinicalForm.provider", type.formClass(), Integer.toString(newId),
                    actor.getIp(), Integer.toString(patient), null);
        }
        archiveAfterCommit(type, patient, newId, edited);
        return newId;
    }

    private static String authenticatedProvider(LoggedInInfo actor) {
        String provider = StringUtils.trimToEmpty(actor.getLoggedInProviderNo());
        if (!provider.matches("[A-Za-z0-9]{1,6}")) {
            throw new IllegalArgumentException("A valid provider identifier is required");
        }
        return provider;
    }

    private <E extends ClinicalFormEntity> Properties savedValues(ClinicalFormType<E> type, int patient, int id) {
        return ClinicalFormValues.toProperties(type, requireVersion(type, patient, id));
    }

    private <E extends ClinicalFormEntity> E requireVersion(ClinicalFormType<E> type, int patient, int id) {
        E form = forms.findForPatient(type.entity(), patient, id);
        if (form == null) {
            throw new SecurityException("missing required sec object (_form)");
        }
        return form;
    }

    private void require(LoggedInInfo actor, int patient, String right) {
        if (patient <= 0) {
            throw new IllegalArgumentException("A positive patient identifier is required");
        }
        PatientRecordAccess.require(security, actor, Integer.toString(patient), "_form", right);
        // Saving a clinical form does not edit the patient's demographic profile.
        PatientRecordAccess.require(security, actor, Integer.toString(patient), "_demographic", "r");
    }

    private void archiveAfterCommit(ClinicalFormType<?> type, int patient, int id, Date edited) {
        if (!FormXmlArchive.isEnabled()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    FormXmlArchive.write(type.table(), patient, edited, forms.readArchive(type.entity(), patient, id));
                } catch (Exception failure) {
                    // The exception class identifies where archiving failed without risking PHI in logs.
                    MiscUtils.getLogger().error("Unable to archive committed clinical form XML ({});"
                            + " continuing without XML copy", failure.getClass().getSimpleName());
                }
            }
        });
    }

    private Properties prefillNewProperties(LoggedInInfo actor, ClinicalFormType<?> type, int patient) {
        Properties props = new Properties();
        Demographic demo = demographics.getDemographic(actor, patient);
        Date today = new Date();
        String todayStr = UtilDateUtilities.DateToString(today, type.dateFormat());

        switch (type.formClass()) {
            case "AdfV2" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("c_patientname", joinedLastFirst(demo));
                    props.setProperty("c_address", joinedAddress(demo));
                    props.setProperty("c_phn", trimOrEmpty(demo.getHin()));
                    props.setProperty("pg1_dateOfBirth", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("pg1_age", String.valueOf(UtilDateUtilities.calcAge(dob)));
                    props.setProperty("c_phone", StringUtils.defaultString(demo.getPhone()));
                    props.setProperty("sigDate", todayStr);
                }
            }
            case "Alpha" -> {
                if (demo != null) {
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("pName", concatLastFirst(demo));
                    props.setProperty("formCreated", todayStr);
                }
            }
            case "Annual", "AnnualV2" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("pName", concatLastFirst(demo));
                    props.setProperty("formDate", todayStr);
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("age", String.valueOf(UtilDateUtilities.calcAge(dob)));
                }
            }
            case "BCClientChartChecklist" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("formEdited", todayStr);
                    props.setProperty("c_surname", trimOrEmpty(demo.getLastName()));
                    props.setProperty("c_givenName", trimOrEmpty(demo.getFirstName()));
                    props.setProperty("c_address", trimOrEmpty(demo.getAddress()));
                    props.setProperty("c_city", trimOrEmpty(demo.getCity()));
                    props.setProperty("c_province", trimOrEmpty(demo.getProvince()));
                    props.setProperty("c_postal", trimOrEmpty(demo.getPostal()));
                    props.setProperty("c_phn", trimOrEmpty(demo.getHin()));
                    props.setProperty("pg1_dateOfBirth", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("pg1_age", String.valueOf(UtilDateUtilities.calcAge(dob)));
                    props.setProperty("c_phone", bothPhones(demo));
                    props.setProperty("pg1_formDate", todayStr);
                }
                Clinic clinic = clinicDao.getClinic();
                if (clinic != null) {
                    props.setProperty("c_clinicName", StringUtils.defaultString(clinic.getClinicName()));
                }
            }
            case "BCHP" -> {
                String providerNo = null;
                if (demo != null) {
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("pg1_patientName", joinedLastFirst(demo));
                    props.setProperty("pg1_phn", StringUtils.defaultString(demo.getHin()));
                    props.setProperty("pg1_phone", bothPhones(demo));
                    props.setProperty("pg1_formDate", todayStr);
                    providerNo = demo.getProviderNo();
                }
                if (StringUtils.isNotBlank(providerNo)) {
                    ProviderData provider = providerDataDao.findByProviderNo(providerNo.trim());
                    if (provider != null) {
                        props.setProperty("pg1_msp", StringUtils.defaultString(provider.getOhipNo()));
                        props.setProperty("pg1_md", "Dr. " + StringUtils.defaultString(provider.getLastName()));
                    }
                }
            }
            case "chf" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    String chartSex = trimOrEmpty(demo.getSex());
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("pName", concatLastFirst(demo));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("birthDate", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("sex", chartSex);
                    props.setProperty(FrmchfRecord.CHART_SEX_PROPERTY, chartSex);
                }
            }
            case "Consultant" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("consultTime", todayStr);
                    props.setProperty("formEdited", todayStr);
                    props.setProperty("p_name", concatLastFirst(demo));
                    props.setProperty("p_address1", trimOrEmpty(demo.getAddress()));
                    props.setProperty("p_address2", concatCityProvincePostal(demo));
                    props.setProperty("p_birthdate", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("p_phone", StringUtils.defaultString(demo.getPhone()));
                    props.setProperty("p_healthcard", concatWithSpace(demo.getHin(), demo.getVer()));
                }
                Clinic clinic = clinicDao.getClinic();
                if (clinic != null) {
                    props.setProperty("cl_name", StringUtils.defaultString(clinic.getClinicName()));
                    props.setProperty("cl_address1", StringUtils.defaultString(clinic.getClinicAddress()));
                    props.setProperty("cl_address2", StringUtils.defaultString(clinic.getClinicCity())
                            + ", " + StringUtils.defaultString(clinic.getClinicProvince())
                            + ", " + StringUtils.defaultString(clinic.getClinicPostal()));
                    props.setProperty("cl_phone", StringUtils.defaultString(clinic.getClinicPhone()));
                    props.setProperty("cl_fax", StringUtils.defaultString(clinic.getClinicFax()));
                }
            }
            case "Counseling" -> {
                if (demo != null) {
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                }
                populateCounselingClinic(props);
            }
            case "DischargeSummary" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("birthDate", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("clientName", concatLastFirst(demo));
                }
            }
            case "GrowthChart" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("formEdited", todayStr);
                    props.setProperty("patientName", trimOrEmpty(demo.getFirstName()) + " "
                            + trimOrEmpty(demo.getLastName()));
                    props.setProperty("patientSex", trimOrEmpty(demo.getSex()));
                    props.setProperty("dateOfBirth", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                }
            }
            case "ImmunAllergy" -> {
                if (demo != null) {
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("c_surname", trimOrEmpty(demo.getLastName()));
                    props.setProperty("c_givenName", trimOrEmpty(demo.getFirstName()));
                    props.setProperty("formDate", todayStr);
                    props.setProperty("formCreated", todayStr);
                }
            }
            case "MentalHealth" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("c_pName", concatLastFirst(demo));
                    props.setProperty("c_sex", trimOrEmpty(demo.getSex()));
                    props.setProperty("c_referralDate", todayStr);
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("c_address", concatFullAddress(demo));
                    props.setProperty("c_birthDate", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("c_homePhone", StringUtils.defaultString(demo.getPhone()));
                    props.setProperty("demo_roster_status", trimOrEmpty(demo.getRosterStatus()));
                }
            }
            case "MentalHealthForm1" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("formEdited", UtilDateUtilities.DateToString(today, STATUTORY_EDITED_FORMAT));
                    props.setProperty("birthDate", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("clientName", concatLastFirst(demo));
                    props.setProperty("demoProvider", trimOrEmpty(demo.getProviderNo()));
                    props.setProperty("clientAddress", concatSpacedAddress(demo));
                }
            }
            case "MentalHealthForm14", "MentalHealthForm42" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("formEdited", UtilDateUtilities.DateToString(today, STATUTORY_EDITED_FORMAT));
                    props.setProperty("clientDOB", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("clientName", concatLastFirst(demo));
                    props.setProperty("demoProvider", trimOrEmpty(demo.getProviderNo()));
                }
            }
            case "MMSE" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("pName", concatLastFirst(demo));
                    props.setProperty("formDate", todayStr);
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("sex", trimOrEmpty(demo.getSex()));
                    props.setProperty("age", String.valueOf(UtilDateUtilities.calcAge(dob)));
                }
            }
            case "PalliativeCare" -> {
                if (demo != null) {
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("formDate", todayStr);
                    props.setProperty("pName", concatLastFirst(demo));
                }
            }
            case "PeriMenopausal", "ReceptionAssessment" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("pName", concatLastFirst(demo));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("age", String.valueOf(UtilDateUtilities.calcAge(dob)));
                }
            }
            case "PositionHazard" -> {
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("patientName", joinedLastFirst(demo));
                    props.setProperty("healthNumber", StringUtils.defaultString(demo.getHin()));
                    props.setProperty("version", StringUtils.defaultString(demo.getVer()));
                    props.setProperty("hcType", StringUtils.defaultString(demo.getHcType()));
                    props.setProperty("formCreated", todayStr);
                    props.setProperty("birthDate", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                    props.setProperty("phoneNumber", StringUtils.defaultString(demo.getPhone()));
                    props.setProperty("patientAddress", StringUtils.defaultString(demo.getAddress()));
                    props.setProperty("patientCity", StringUtils.defaultString(demo.getCity()));
                    props.setProperty("patientPC", StringUtils.defaultString(demo.getPostal()));
                    props.setProperty("province", StringUtils.defaultString(demo.getProvince()));
                    props.setProperty("sex", StringUtils.defaultString(demo.getSex()));
                    props.setProperty("demoProvider", StringUtils.defaultString(demo.getProviderNo()));
                }
                Clinic clinic = clinicDao.getClinic();
                if (clinic != null) {
                    props.setProperty("clinicName", StringUtils.defaultString(clinic.getClinicName()));
                    props.setProperty("clinicProvince", StringUtils.defaultString(clinic.getClinicProvince()));
                    props.setProperty("clinicAddress", StringUtils.defaultString(clinic.getClinicAddress()));
                    props.setProperty("clinicCity", StringUtils.defaultString(clinic.getClinicCity()));
                    props.setProperty("clinicPC", StringUtils.defaultString(clinic.getClinicPostal()));
                }
            }
            case "SelfAssessment" -> {
                if (demo != null) {
                    props.setProperty("demographic_no", String.valueOf(patient));
                    props.setProperty("formCreated", todayStr);
                }
            }
            default -> throw new IllegalArgumentException("Unrecognized clinical form class: " + type.formClass());
        }
        return props;
    }

    private void refreshSavedProperties(LoggedInInfo actor, ClinicalFormType<?> type, int patient, Properties props) {
        switch (type.formClass()) {
            case "BCClientChartChecklist" -> {
                Demographic demo = demographics.getDemographic(actor, patient);
                if (demo != null) {
                    props.setProperty("c_surname_cur", trimOrEmpty(demo.getLastName()));
                    props.setProperty("c_givenName_cur", StringUtils.defaultString(demo.getFirstName()));
                    props.setProperty("c_address_cur", trimOrEmpty(demo.getAddress()));
                    props.setProperty("c_city_cur", trimOrEmpty(demo.getCity()));
                    props.setProperty("c_province_cur", trimOrEmpty(demo.getProvince()));
                    props.setProperty("c_postal_cur", trimOrEmpty(demo.getPostal()));
                    props.setProperty("c_phn_cur", trimOrEmpty(demo.getHin()));
                    props.setProperty("c_phone_cur", bothPhones(demo));
                }
            }
            case "BCHP" -> {
                Demographic demo = demographics.getDemographic(actor, patient);
                if (demo != null) {
                    props.setProperty("pg1_patientName_cur", joinedLastFirst(demo));
                    props.setProperty("pg1_phn_cur", StringUtils.defaultString(demo.getHin()));
                    props.setProperty("pg1_phone_cur", bothPhones(demo));
                }
            }
            case "chf" -> {
                Demographic demo = demographics.getDemographic(actor, patient);
                props.setProperty(FrmchfRecord.CHART_SEX_PROPERTY,
                        demo == null ? "" : trimOrEmpty(demo.getSex()));
            }
            case "Counseling" -> populateCounselingClinic(props);
            case "GrowthChart" -> {
                Demographic demo = demographics.getDemographic(actor, patient);
                if (demo != null) {
                    Date dob = birthDate(demo);
                    props.setProperty("patientSex", trimOrEmpty(demo.getSex()));
                    props.setProperty("dateOfBirth", UtilDateUtilities.DateToString(dob, type.dateFormat()));
                }
            }
            case "MentalHealth" -> {
                Demographic demo = demographics.getDemographic(actor, patient);
                if (demo != null) {
                    props.setProperty("demo_roster_status", trimOrEmpty(demo.getRosterStatus()));
                }
            }
            default -> {
                // Other migrated forms do not overlay current chart or clinic fields on reopen.
            }
        }
    }

    private void populateCounselingClinic(Properties props) {
        Clinic clinic = clinicDao.getClinic();
        if (clinic != null) {
            props.setProperty("clinicName", StringUtils.defaultString(clinic.getClinicName()));
            props.setProperty("clinicProvince", StringUtils.defaultString(clinic.getClinicProvince()));
            props.setProperty("clinicAddress", StringUtils.defaultString(clinic.getClinicAddress()));
            props.setProperty("clinicCity", StringUtils.defaultString(clinic.getClinicCity()));
            props.setProperty("clinicPhone", StringUtils.defaultString(clinic.getClinicPhone()));
            props.setProperty("clinicFax", StringUtils.defaultString(clinic.getClinicFax()));
        }
    }

    private static Date birthDate(Demographic demo) {
        return UtilDateUtilities.calcDate(
                trimOrEmpty(demo.getYearOfBirth()),
                trimOrEmpty(demo.getMonthOfBirth()),
                trimOrEmpty(demo.getDateOfBirth()));
    }

    private static String bothPhones(Demographic demo) {
        return StringUtils.defaultString(demo.getPhone()) + "  " + StringUtils.defaultString(demo.getPhone2());
    }

    private static String joinedLastFirst(Demographic demo) {
        return trimOrEmpty(demo.getLastName()) + ", " + trimOrEmpty(demo.getFirstName());
    }

    private static String concatLastFirst(Demographic demo) {
        return concatLastFirst(demo.getLastName(), demo.getFirstName());
    }

    private static String concatLastFirst(String lastName, String firstName) {
        // Reproduces SQL CONCAT(last_name, ', ', first_name) + Misc.getString: "" if either side is NULL.
        if (lastName == null || firstName == null) {
            return "";
        }
        return StringUtils.trimToEmpty(lastName + ", " + firstName);
    }

    private static String joinedAddress(Demographic demo) {
        return trimOrEmpty(demo.getAddress()) + ", " + trimOrEmpty(demo.getCity())
                + ", " + trimOrEmpty(demo.getProvince()) + " " + trimOrEmpty(demo.getPostal());
    }

    private static String concatFullAddress(Demographic demo) {
        if (demo.getAddress() == null || demo.getCity() == null
                || demo.getProvince() == null || demo.getPostal() == null) {
            return "";
        }
        return StringUtils.trimToEmpty(demo.getAddress() + ", " + demo.getCity()
                + ", " + demo.getProvince() + " " + demo.getPostal());
    }

    private static String concatSpacedAddress(Demographic demo) {
        if (demo.getAddress() == null || demo.getCity() == null
                || demo.getProvince() == null || demo.getPostal() == null) {
            return "";
        }
        return StringUtils.trimToEmpty(demo.getAddress() + " " + demo.getCity()
                + " " + demo.getProvince() + " " + demo.getPostal());
    }

    private static String concatCityProvincePostal(Demographic demo) {
        if (demo.getCity() == null || demo.getProvince() == null || demo.getPostal() == null) {
            return "";
        }
        return StringUtils.trimToEmpty(demo.getCity() + ", " + demo.getProvince() + " " + demo.getPostal());
    }

    private static String concatWithSpace(String left, String right) {
        if (left == null || right == null) {
            return "";
        }
        return StringUtils.trimToEmpty(left + " " + right);
    }

    private static String concatNullable(String left, String right) {
        if (left == null || right == null) {
            return "";
        }
        return StringUtils.trimToEmpty(left + right);
    }

    private static String trimOrEmpty(String value) {
        return StringUtils.trimToEmpty(value);
    }

    static String extractRdohip(String familyDoctor) {
        if (familyDoctor == null) {
            return "";
        }
        String startTag = "<rdohip>";
        String endTag = "</rdohip>";
        int start = familyDoctor.indexOf(startTag);
        if (start < 0) {
            return "";
        }
        int firstEnd = familyDoctor.indexOf(endTag);
        if (firstEnd >= 0 && firstEnd < start) {
            return "";
        }
        int valueStart = start + startTag.length();
        int end = familyDoctor.indexOf(endTag, valueStart);
        if (end < valueStart) {
            return "";
        }
        return familyDoctor.substring(valueStart, end);
    }
}
