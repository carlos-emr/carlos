/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.dashboard.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarMsgType;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Changes the patients who are ticked in the drill-down of an indicator, and tells the providers about it. A change is for
 * one patient: a long list does not hold the records of all its patients, and one who cannot be changed does not undo the
 * others.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class DrilldownPatientsService {

    /** The key under which the record of a patient has the indicators that leave the patient out. */
    public static final String EXCLUDED_FROM = "excludeIndicator";

    private static final Duration EXCLUSION = Duration.ofDays(365);
    private static final String SYSTEM_PROVIDER = "-1";

    private final DemographicDao demographicDao;
    private final DemographicExtDao demographicExtDao;
    private final TicklerManager ticklerManager;
    private final MessagingManager messagingManager;
    private final ProviderManager providerManager;

    public DrilldownPatientsService(DemographicDao demographicDao, DemographicExtDao demographicExtDao,
            TicklerManager ticklerManager, MessagingManager messagingManager, ProviderManager providerManager) {
        this.demographicDao = demographicDao;
        this.demographicExtDao = demographicExtDao;
        this.ticklerManager = ticklerManager;
        this.messagingManager = messagingManager;
        this.providerManager = providerManager;
    }

    /**
     * Sets the status of a patient to inactive.
     *
     * @return {@code false} if there is no such patient
     */
    public boolean setInactive(LoggedInInfo user, Integer patientNo) {
        Demographic patient = demographicDao.findForUpdate(patientNo);
        if (patient == null) {
            return false;
        }
        patient.setPatientStatus("IN");
        patient.setPatientStatusDate(null);
        patient.setLastUpdateUser(user.getLoggedInProviderNo());
        patient.setLastUpdateDate(new Date());
        demographicDao.save(patient);
        LogAction.addLogStrict(user, LogConst.UPDATE, LogConst.CON_DEMOGRAPHIC, patientNo.toString(), patientNo.toString(),
                "patient_status: IN");
        return true;
    }

    /**
     * Leaves a patient out of an indicator on the dashboard of a provider, for a year.
     *
     * @param providerNo the provider whose dashboard it is
     * @param indicator the name that {@code ExcludeDemographicHandler.nameOf} gives the indicator
     * @return {@code false} if there is no such patient, or the indicator leaves the patient out already
     */
    public boolean exclude(LoggedInInfo user, String providerNo, Integer patientNo, String indicator) {
        if (!demographicExtDao.addKeyIfAbsentSince(providerNo, patientNo, EXCLUDED_FROM, indicator, oldestExclusion())) {
            return false;
        }
        LogAction.addLogStrict(user, LogConst.ADD, LogConst.CON_DEMOGRAPHIC, patientNo.toString(), patientNo.toString(),
                EXCLUDED_FROM + ": " + indicator);
        return true;
    }

    /** An exclusion that was stored earlier no longer counts. */
    public static Date oldestExclusion() {
        return Date.from(Instant.now().minus(EXCLUSION));
    }

    /**
     * Saves a copy of a tickler for each patient, for all of them or for none.
     *
     * @return {@code false} if the tickler lacks something that every tickler needs
     */
    public boolean addTicklers(LoggedInInfo user, Tickler tickler, List<Integer> patients) {
        List<Tickler> copies = patients.stream().map(patientNo -> copy(user, tickler, patientNo)).toList();
        if (!copies.stream().allMatch(ticklerManager::validateTicklerIsValid)) {
            return false;
        }
        copies.forEach(copy -> ticklerManager.addTickler(user, copy));
        return true;
    }

    private static Tickler copy(LoggedInInfo user, Tickler tickler, Integer patientNo) {
        Tickler copy = new Tickler();
        copy.setDemographicNo(patientNo);
        copy.setCreator(user.getLoggedInProviderNo());
        copy.setMessage(tickler.getMessage());
        copy.setPriority(tickler.getPriority());
        copy.setServiceDate(tickler.getServiceDate());
        copy.setTaskAssignedTo(tickler.getTaskAssignedTo());
        copy.setCategoryId(tickler.getCategoryId());
        copy.setStatus(tickler.getStatus());
        return copy;
    }

    /**
     * Sends a provider a message from the system. It links no patient.
     *
     * @return {@code false} if the provider is no longer active and gets no messages
     */
    public boolean sendMessage(String providerNo, String subject, String text) {
        LoggedInInfo system = new LoggedInInfo();
        system.setLoggedInProvider(providerManager.getProvider(SYSTEM_PROVIDER));
        system.setLoggedInSecurity(new Security());
        MessengerSystemMessage message = new MessengerSystemMessage(new String[]{providerNo});
        message.setType(OscarMsgType.GENERAL_TYPE);
        message.setSentByNo(SYSTEM_PROVIDER);
        message.setSentBy("System");
        message.setSubject(subject);
        message.setMessage(text);
        return messagingManager.sendSystemMessage(system, message) != null;
    }
}
