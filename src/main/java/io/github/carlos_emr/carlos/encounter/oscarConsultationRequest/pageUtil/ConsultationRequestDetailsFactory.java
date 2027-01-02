/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2027 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.stereotype.Service;

/**
 * Factory creating request-scoped {@link EctConsultationFormRequestUtil} instances wired with
 * Spring-managed collaborators so callers never fall back to static context lookups.
 *
 * @since 2027-01-02
 */
@Service
public class ConsultationRequestDetailsFactory {

    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationRequestExtDao consultationRequestExtDao;
    private final ConsultationServiceDao consultationServiceDao;
    private final DemographicManager demographicManager;
    private final ContactDao contactDao;
    private final FaxClientLogDao faxClientLogDao;
    private final ProviderDao providerDao;
    private final ConsultDocsDao consultDocsDao;
    private final LookupListManager lookupListManager;
    private final SecurityInfoManager securityInfoManager;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ClinicDAO clinicDao;
    private final ContactSpecialtyDao contactSpecialtyDao;

    /**
     * Creates the factory with the collaborators required by {@link EctConsultationFormRequestUtil}.
     *
     * @param consultationRequestDao    ConsultationRequestDao consultation request lookups
     * @param consultationRequestExtDao ConsultationRequestExtDao consultation extension lookups
     * @param consultationServiceDao    ConsultationServiceDao consultation service lookups
     * @param demographicManager        DemographicManager patient demographic lookups
     * @param contactDao                ContactDao health-care-team contact lookups
     * @param faxClientLogDao           FaxClientLogDao consultation fax history lookups
     * @param providerDao               ProviderDao provider and team lookups
     * @param consultDocsDao            ConsultDocsDao attached document lookups for edit versions
     * @param lookupListManager         LookupListManager appointment-instruction label resolution
     * @param securityInfoManager       SecurityInfoManager patient-contact read authorization
     * @param professionalSpecialistDao ProfessionalSpecialistDao directory specialist lookups
     * @param clinicDao                 ClinicDAO clinic name lookups
     * @param contactSpecialtyDao       ContactSpecialtyDao health-care-team role lookups
     */
    @SuppressWarnings("java:S107")
    public ConsultationRequestDetailsFactory(
            ConsultationRequestDao consultationRequestDao,
            ConsultationRequestExtDao consultationRequestExtDao,
            ConsultationServiceDao consultationServiceDao,
            DemographicManager demographicManager,
            ContactDao contactDao,
            FaxClientLogDao faxClientLogDao,
            ProviderDao providerDao,
            ConsultDocsDao consultDocsDao,
            LookupListManager lookupListManager,
            SecurityInfoManager securityInfoManager,
            ProfessionalSpecialistDao professionalSpecialistDao,
            ClinicDAO clinicDao,
            ContactSpecialtyDao contactSpecialtyDao) {
        this.consultationRequestDao = consultationRequestDao;
        this.consultationRequestExtDao = consultationRequestExtDao;
        this.consultationServiceDao = consultationServiceDao;
        this.demographicManager = demographicManager;
        this.contactDao = contactDao;
        this.faxClientLogDao = faxClientLogDao;
        this.providerDao = providerDao;
        this.consultDocsDao = consultDocsDao;
        this.lookupListManager = lookupListManager;
        this.securityInfoManager = securityInfoManager;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.clinicDao = clinicDao;
        this.contactSpecialtyDao = contactSpecialtyDao;
    }

    /**
     * Creates a fresh {@link EctConsultationFormRequestUtil} instance for one request.
     *
     * @return EctConsultationFormRequestUtil wired with the factory's collaborators
     */
    public EctConsultationFormRequestUtil create() {
        return new EctConsultationFormRequestUtil(
                consultationRequestDao,
                consultationRequestExtDao,
                consultationServiceDao,
                demographicManager,
                contactDao,
                faxClientLogDao,
                providerDao,
                consultDocsDao,
                lookupListManager,
                securityInfoManager,
                professionalSpecialistDao,
                clinicDao,
                contactSpecialtyDao);
    }
}
