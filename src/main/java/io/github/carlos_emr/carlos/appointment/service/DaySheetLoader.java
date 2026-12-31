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
package io.github.carlos_emr.carlos.appointment.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationListProviderScopeResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Reads the appointments of a day sheet that the user may see. It changes nothing, also for the new ones. */
@Service
public class DaySheetLoader {
    private final OscarAppointmentDao appointments;
    private final MyGroupDao groups;
    private final ConsultationListProviderScopeResolver privacy;

    public DaySheetLoader(OscarAppointmentDao appointments, MyGroupDao groups,
                          ConsultationListProviderScopeResolver privacy) {
        this.appointments = appointments;
        this.groups = groups;
        this.privacy = privacy;
    }

    /**
     * @return the appointments in the order of the page; if the user is bound to the providers of a team or a site,
     *         only theirs
     */
    // Roster codes are case-insensitive domain values, not identifiers or authorization decisions.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Roster codes are case-insensitive domain values, not identifiers or authorization decisions")
    public List<AppointmentDaySheetRow> load(DaySheetQuery query, LoggedInInfo user) {
        Set<String> group = query.group() == null ? null : groups.getGroupByGroupNo(query.group()).stream()
                .map(member -> member.getId().getProviderNo()).collect(Collectors.toSet());
        Set<String> permitted = privacy.resolveAllowedProviderNos(user).orElse(null);
        return appointments.findDaySheet(query.start(), query.end(), query.fromTime(), query.untilTime(),
                        query.singleProvider(), query.newOnly(), query.sort()).stream()
                .filter(row -> !query.nonRosteredOnly() || !"RO".equalsIgnoreCase(row.rosterStatus()))
                .filter(row -> group == null || group.contains(row.providerNo()))
                .filter(row -> permitted == null || permitted.contains(row.providerNo()))
                .toList();
    }
}
