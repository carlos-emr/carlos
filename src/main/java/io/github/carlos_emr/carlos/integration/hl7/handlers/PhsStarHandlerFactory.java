/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2027 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hl7.handlers;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

/** Creates a fresh per-message {@link PhsStarHandler} wired with Spring-managed DAOs and transactions. */
@Service
public class PhsStarHandlerFactory {

    private final DemographicDao demographicDao;
    private final OscarAppointmentDao appointmentDao;
    private final AppointmentArchiveDao appointmentArchiveDao;
    private final ProviderDao providerDao;
    private final ProgramDao programDao;
    private final PlatformTransactionManager transactionManager;
    private final DemographicExtDao demographicExtDao;
    private final DemographicArchiveDao demographicArchiveDao;
    private final DemographicExtArchiveDao demographicExtArchiveDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final PhoneOriginalDao phoneOriginalDao;
    private final ProviderPreferenceDao providerPreferenceDao;

    /**
     * Creates the factory backed by Spring-managed dependencies.
     *
     * @param demographicDao DemographicDao patient DAO
     * @param appointmentDao OscarAppointmentDao appointment DAO
     * @param appointmentArchiveDao AppointmentArchiveDao appointment archive DAO
     * @param providerDao ProviderDao provider DAO
     * @param programDao ProgramDao program DAO
     * @param transactionManager PlatformTransactionManager transaction manager
     * @param demographicExtDao DemographicExtDao patient extension DAO
     * @param demographicArchiveDao DemographicArchiveDao patient archive DAO
     * @param demographicExtArchiveDao DemographicExtArchiveDao patient extension archive DAO
     * @param professionalSpecialistDao ProfessionalSpecialistDao specialist DAO
     * @param phoneOriginalDao PhoneOriginalDao phone archive DAO
     * @param providerPreferenceDao ProviderPreferenceDao provider preference DAO
     */
    public PhsStarHandlerFactory(DemographicDao demographicDao,
                                 OscarAppointmentDao appointmentDao,
                                 AppointmentArchiveDao appointmentArchiveDao,
                                 ProviderDao providerDao,
                                 ProgramDao programDao,
                                 PlatformTransactionManager transactionManager,
                                 DemographicExtDao demographicExtDao,
                                 DemographicArchiveDao demographicArchiveDao,
                                 DemographicExtArchiveDao demographicExtArchiveDao,
                                 ProfessionalSpecialistDao professionalSpecialistDao,
                                 PhoneOriginalDao phoneOriginalDao,
                                 ProviderPreferenceDao providerPreferenceDao) {
        this.demographicDao = demographicDao;
        this.appointmentDao = appointmentDao;
        this.appointmentArchiveDao = appointmentArchiveDao;
        this.providerDao = providerDao;
        this.programDao = programDao;
        this.transactionManager = transactionManager;
        this.demographicExtDao = demographicExtDao;
        this.demographicArchiveDao = demographicArchiveDao;
        this.demographicExtArchiveDao = demographicExtArchiveDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.phoneOriginalDao = phoneOriginalDao;
        this.providerPreferenceDao = providerPreferenceDao;
    }

    /**
     * Creates a new stateful handler instance for a single PHS/STAR message.
     *
     * @return PhsStarHandler newly wired handler instance
     */
    public PhsStarHandler create() {
        return new PhsStarHandler(demographicDao, appointmentDao, appointmentArchiveDao, providerDao,
                programDao, transactionManager, demographicExtDao, demographicArchiveDao,
                demographicExtArchiveDao, professionalSpecialistDao, phoneOriginalDao, providerPreferenceDao);
    }
}
