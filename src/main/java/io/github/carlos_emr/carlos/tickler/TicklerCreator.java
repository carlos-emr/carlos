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

package io.github.carlos_emr.carlos.tickler;

import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;


@Service
public class TicklerCreator {
    private final TicklerManager ticklerManager;

    /**
     * Creates a tickler helper backed by the supplied manager.
     *
     * @param ticklerManager TicklerManager the tickler manager service
     */
    public TicklerCreator(TicklerManager ticklerManager) {
        this.ticklerManager = ticklerManager;
    }

    /**
     * createTickler
     *
     * @param demoNo  the demographic no
     * @param provNo  the providers no
     * @param message the tickler message
     */
    public void createTickler(LoggedInInfo loggedInInfo, String demoNo, String provNo, String message) {
        if (!ticklerExists(loggedInInfo, demoNo, message)) {
            Tickler t = new Tickler();
            t.setDemographicNo(Integer.parseInt(demoNo));
            t.setMessage(message);
            t.setCreator(provNo);
            t.setTaskAssignedTo(provNo);
            ticklerManager.addTickler(loggedInInfo, t);


        }
    }


    public void createTickler(LoggedInInfo loggedInInfo, String demoNo, String provNo, String message, String assignedTo) {
        Tickler t = new Tickler();
        t.setDemographicNo(Integer.parseInt(demoNo));
        t.setMessage(message);
        t.setCreator(provNo);
        t.setTaskAssignedTo(assignedTo);
        ticklerManager.addTickler(loggedInInfo, t);
    }


    /**
     * Returns true if an active tickler with the specified parameters exists, whatever its service date: one that a
     * user postponed is still there.
     *
     * @param demoNo  String
     * @param message String
     * @return boolean
     */
    public boolean ticklerExists(LoggedInInfo loggedInInfo, String demoNo, String message) {
        CustomFilter filter = new CustomFilter(true);
        filter.setDemographicNo(demoNo);
        filter.setMessage(message);
        filter.setStatus("A");
        List<Tickler> ticklers = ticklerManager.getTicklers(loggedInInfo, filter);
        return !ticklers.isEmpty();
    }

    /**
     * Whether a user completed a tickler with this text for the patient at or after {@code since}, whoever it was
     * assigned to.
     *
     * @param demoNo String the patient
     * @param message String the whole text of the tickler
     * @param since Date the earliest completion that counts
     * @return boolean
     */
    public boolean completedSince(LoggedInInfo loggedInInfo, String demoNo, String message, Date since) {
        CustomFilter filter = new CustomFilter(true);
        filter.setDemographicNo(demoNo);
        filter.setMessage(message);
        filter.setStatus("C");
        return ticklerManager.getTicklers(loggedInInfo, filter, 0, TicklerDao.MAX_LIST_RETURN_SIZE,
                false, true, false, false).stream().anyMatch(tickler -> {
            Date completed = completedOn(tickler);
            return completed != null && !completed.before(since);
        });
    }

    // The tickler's own date does not move when it is completed; its history has the time. A tickler that came from
    // another system may have no history.
    private static Date completedOn(Tickler tickler) {
        if (tickler.getUpdates() == null) {
            return tickler.getUpdateDate();
        }
        return tickler.getUpdates().stream()
                .filter(update -> update != null && update.getStatus() == Tickler.STATUS.C)
                .map(TicklerUpdate::getUpdateDate)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(tickler.getUpdateDate());
    }

    /**
     * Closes the active ticklers of these patients whose text contains {@code remString}, except those that
     * {@code keep} accepts.
     *
     * @param cdmPatientNos Vector (strings)
     * @param remString     String
     * @param keep          Predicate the ticklers to leave alone
     */
    public void resolveTicklersExcept(LoggedInInfo loggedInInfo, String providerNo, List<String> cdmPatientNos,
                                      String remString, Predicate<Tickler> keep) {
        ticklerManager.resolveTicklersExcept(loggedInInfo, providerNo, cdmPatientNos, remString, keep);
    }
}
