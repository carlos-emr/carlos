/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obr;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link PathNetIndexViewModel} for {@code lab/CA/BC/index.jsp}.
 *
 * <p>Preserves the existing per-row {@link LabAssignmentReviewService#pathnetRevision} check.</p>
 *
 * @since 2027-01-01
 */
@Service
public class PathNetIndexViewModelAssembler {

    private final Hl7LinkDao linkDao;
    private final LabAssignmentReviewService assignmentReview;

    /**
     * Creates the assembler.
     *
     * @param linkDao Hl7LinkDao repository for pending PathNet lab links
     * @param assignmentReview LabAssignmentReviewService existing row revision/access filter
     */
    public PathNetIndexViewModelAssembler(Hl7LinkDao linkDao, LabAssignmentReviewService assignmentReview) {
        this.linkDao = linkDao;
        this.assignmentReview = assignmentReview;
    }

    /**
     * Builds the PathNet patient-linking page model.
     *
     * @param actor LoggedInInfo signed-in provider
     * @param contextPath String servlet context path
     * @return PathNetIndexViewModel immutable page model
     */
    public PathNetIndexViewModel assemble(LoggedInInfo actor, String contextPath) {
        List<PathNetIndexViewModel.Row> rows = new ArrayList<>();
        boolean odd = true;
        for (Object[] entry : linkDao.findLabs()) {
            Hl7Pid pid = (Hl7Pid) entry[0];
            Hl7Link link = (Hl7Link) entry[1];
            Hl7Obr obr = (Hl7Obr) entry[2];
            Demographic demo = (Demographic) entry[3];
            // Preserve the existing revision and chart-visibility check already enforced on index.jsp.
            String revision = assignmentReview.pathnetRevision(
                    pid.getMessageId(),
                    pid.getId(),
                    link == null ? 0 : link.getDemographicNo(),
                    actor);
            if (revision == null) {
                continue;
            }
            rows.add(new PathNetIndexViewModel.Row(
                    String.valueOf(pid.getId()),
                    revision,
                    Misc.check(pid.getPatientName(), ""),
                    ConversionUtils.toDateString(pid.getDateOfBirth()),
                    Misc.check(pid.getSex(), ""),
                    obr == null ? "" : Misc.check(obr.getOrderingProvider(), ""),
                    obr == null ? "" : Misc.check(obr.getResultCopiesTo(), ""),
                    demo != null,
                    demo == null ? "" : String.valueOf(demo.getDemographicNo()),
                    demo == null ? "" : demo.getFullName(),
                    demo == null ? "" : demo.getBirthDayAsString(),
                    odd));
            odd = !odd;
        }
        String base = contextPath == null ? "" : contextPath;
        return new PathNetIndexViewModel(
                rows,
                base + "/lab/CA/BC/ViewDemoSelect",
                base + "/lab/CA/BC/ViewReport");
    }
}
