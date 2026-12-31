/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;

/** What a provider adds to a laboratory report of PathNet (British Columbia): the signature and notes. */
@Service
public class PathNetReportService {

    public static final String SIGNED = "S";

    private final Hl7PidDao reports;
    private final Hl7LinkDao links;
    private final ProviderLabRoutingDao reportLocks;

    public PathNetReportService(Hl7PidDao reports, Hl7LinkDao links, ProviderLabRoutingDao reportLocks) {
        this.reports = reports;
        this.links = links;
        this.reportLocks = reportLocks;
    }

    /**
     * Signs a report that exists. The row with the signature also names the patient, whom somebody else may be
     * changing: it is read under the lock that {@link PathnetPatientLinkService} takes for this.
     *
     * @return the row as it is stored
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Hl7Link sign(int report, String provider) {
        reportLocks.lockRoutingReport(reports.find(report).getMessageId());
        Hl7Link link = links.find(report);
        link.setStatus(SIGNED);
        link.setProviderNo(provider);
        link.setSignedOn(new Date());
        return link;
    }

    @Transactional
    public void saveNotes(int report, String notes) {
        reports.saveDocNotes(report, notes);
    }
}
