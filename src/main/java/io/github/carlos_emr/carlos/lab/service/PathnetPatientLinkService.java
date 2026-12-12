/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.util.List;

/**
 * Keeps legacy PID links and inbox/chart message routing in one transaction.
 *
 * @since 2026-10-23
 */
@Service
public class PathnetPatientLinkService {
    private final Hl7PidDao pids;
    private final Hl7LinkDao links;
    private final MrpRoutingService routing;

    private final ProviderLabRoutingDao reportLocks;

    public PathnetPatientLinkService(Hl7PidDao pids, Hl7LinkDao links, MrpRoutingService routing,
                                     ProviderLabRoutingDao reportLocks) {
        this.pids = pids;
        this.links = links;
        this.routing = routing;
        this.reportLocks = reportLocks;
    }

    /** A PID selection; a null patient confirms its existing positive legacy link. */
    public record Selection(int pidId, Integer demographicNo, String revision) { }

    /** Applies the submitted selections atomically. Shared report locks are taken in a stable order. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void linkAll(List<Selection> selections, LoggedInInfo actor) {
        var messages = new java.util.TreeMap<Integer, Selection>();
        for (Selection selection : selections) {
            Hl7Pid pid = pids.find(selection.pidId());
            if (pid == null || pid.getMessageId() <= 0) throw new IllegalArgumentException("Lab does not exist");
            Selection previous = messages.putIfAbsent(pid.getMessageId(), selection);
            if (previous != null && !previous.equals(selection)) {
                throw new IllegalArgumentException("Select a report only once per patient correction");
            }
        }
        messages.keySet().forEach(reportLocks::lockRoutingReport);
        var reportsByPatient = new java.util.TreeMap<Integer, List<Integer>>();
        for (var item : messages.entrySet()) {
            Selection selection = item.getValue();
            Integer target = selection.demographicNo();
            if (target == null) {
                Hl7Link link = links.find(selection.pidId());
                if (link == null || link.getDemographicNo() <= 0) {
                    throw new IllegalArgumentException("Select a patient before confirming the lab");
                }
                target = link.getDemographicNo();
            }
            reportsByPatient.computeIfAbsent(target, patient -> new java.util.ArrayList<>()).add(item.getKey());
        }
        // All report locks are held. Take destination chart locks in patient order across the batch.
        for (var patient : reportsByPatient.entrySet()) {
            for (var report : patient.getValue()) {
                routing.matchSelectedPatientLab(report.toString(), "BCP", patient.getKey(), messages.get(report).revision(), actor);
            }
        }
    }
}
