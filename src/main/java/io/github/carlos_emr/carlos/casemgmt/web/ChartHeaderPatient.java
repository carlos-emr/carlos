/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada

 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications made by CARLOS Contributors in 2026: prepare the chart header before rendering.
 */

package io.github.carlos_emr.carlos.casemgmt.web;

import java.io.IOException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The chart layout flushes the response before including its header. Resolve the patient before rendering starts. */
final class ChartHeaderPatient {
    private ChartHeaderPatient() {
    }

    /** Returns the patient shared with the header, or null after redirecting a missing patient. */
    static Demographic prepare(HttpServletRequest request, HttpServletResponse response, DemographicManager manager,
            LoggedInInfo login, int patientNo) throws IOException {
        Demographic patient = manager.getDemographicWithExt(login, patientNo);
        if (patient == null) {
            response.sendRedirect(ContainerRequestPath.localPath(request, "/casemgmt/ViewError"));
        } else {
            request.setAttribute("chartHeaderPatient", patient);
        }
        return patient;
    }
}
