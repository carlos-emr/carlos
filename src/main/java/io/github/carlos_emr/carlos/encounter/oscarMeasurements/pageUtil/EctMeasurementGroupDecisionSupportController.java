/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Adds or removes a measurement group's decision support
 * ({@code encounter/oscarMeasurements/MeasurementGroupDecisionSupport}), from the Add and Remove pages' POST forms,
 * then shows the complete page. The group is the one the page showed (its form posts the name), it must still
 * exist, and an add takes only a decision support file the Add page lists.
 *
 * <p>POST only, with the measurement admin write right ({@code _admin.measurements} w), the right the Add, Remove
 * and complete pages require. The complete page itself only shows the result.</p>
 *
 * @since 2026-10-20
 */
@PageController
public class EctMeasurementGroupDecisionSupportController extends PageSupport {

    private final MeasurementManager measurementManager;

    public EctMeasurementGroupDecisionSupportController(MeasurementManager measurementManager) {
        this.measurementManager = measurementManager;
    }

    /** The decision support pages in the clinic's folder; a method of its own because it reads the disk. */
    List<String> listedFiles() {
        return MeasurementManager.getFlowsheetDsHTML();
    }

    @PostMapping("/encounter/oscarMeasurements/MeasurementGroupDecisionSupport")
    @RequiresPrivilege(value = "_admin.measurements", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDScomplete.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // The group the page showed, not the session's current one: another tab may have opened a different group
        // since. A group deleted in the meantime has no id, and its setting would be stored under "null".
        String groupName = request.getParameter("groupName");
        String groupId = groupName == null || groupName.isBlank() ? null : measurementManager.findGroupId(groupName);
        String htmlName = request.getParameter("htmlName");
        if (groupId == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (request.getParameter("add") != null) {
            // Only a file the Add page lists; its "Select Decision Support" placeholder ("-1") is not one.
            if (htmlName == null || !listedFiles().contains(htmlName)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            measurementManager.addMeasurementGroupDS(groupName, htmlName);
            request.setAttribute("dsState", "added");
        } else if (request.getParameter("remove") != null) {
            measurementManager.removeMeasurementGroupDS("mgroup.ds.html." + groupId);
            request.setAttribute("dsState", "removed");
        } else {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        return SUCCESS;
    }
}
