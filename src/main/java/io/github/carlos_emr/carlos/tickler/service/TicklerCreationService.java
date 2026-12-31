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
 * Modifications by CARLOS Contributors, 2026: rewritten from AddTickler2Action.java and DbTicklerAdd2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Stores new ticklers. Their author is always the user who is signed in. */
@Service
public class TicklerCreationService {

    private static final String TICKLER = "_tickler";

    private final SecurityInfoManager security;
    private final TicklerManager ticklers;

    public TicklerCreationService(SecurityInfoManager security, TicklerManager ticklers) {
        this.security = security;
        this.ticklers = ticklers;
    }

    /**
     * Stores the same tickler for each of the patients, or for none of them.
     *
     * @return the stored ticklers, in the order of the patients
     * @throws SecurityException        if the user may not write ticklers of one of the patients
     * @throws IllegalArgumentException if the tickler lacks something that every tickler needs
     */
    @Transactional
    public List<Tickler> create(LoggedInInfo user, List<Integer> patients, TicklerCreationCommand wanted) {
        for (Integer patient : patients) {
            PatientRecordAccess.require(security, user, patient.toString(), TICKLER, SecurityInfoManager.WRITE);
        }
        return patients.stream().map(patient -> store(user, patient, wanted)).toList();
    }

    private Tickler store(LoggedInInfo user, int patient, TicklerCreationCommand wanted) {
        Tickler tickler = new Tickler();
        tickler.setDemographicNo(patient);
        tickler.setMessage(wanted.message());
        tickler.setStatus(wanted.status());
        tickler.setPriority(wanted.priority());
        tickler.setTaskAssignedTo(wanted.assignedTo());
        tickler.setServiceDate(wanted.serviceDate());
        tickler.setCreator(user.getLoggedInProviderNo());
        Date now = new Date();
        tickler.setCreateDate(now);
        tickler.setUpdateDate(now);
        try {
            if (!ticklers.addTickler(user, tickler)) {
                throw new IllegalArgumentException("Invalid tickler");
            }
        } catch (AccessDeniedException denied) {
            throw new SecurityException("missing required sec object (_tickler)", denied);
        }
        return tickler;
    }
}
