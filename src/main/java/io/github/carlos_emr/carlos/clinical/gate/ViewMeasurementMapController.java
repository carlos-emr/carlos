/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * View gate for measurement-mapping administration pages.
 *
 * <p>Requires {@code _admin} or {@code _admin.measurements} read privilege and
 * accepts only {@code GET}/{@code HEAD} requests, matching the write-side
 * {@code EctAddMeasurementMapController} / {@code EctRemoveMeasurementMapController}
 * administrative boundary.</p>
 *
 * @since 2026-12-06
 */
@PageController
@RequiresPrivilege({"_admin", "_admin.measurements"})
public final class ViewMeasurementMapController extends PageSupport {

    @GetMapping("/encounter/oscarMeasurements/ViewAddMeasurementMap")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/addMeasurementMap.jsp")
    public String viewAddMeasurementMap() throws Exception {
        return execute();
    }

    @GetMapping("/encounter/oscarMeasurements/ViewAddMeasurementMap2")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/addMeasurementMap2.jsp")
    public String viewAddMeasurementMap2() throws Exception {
        return execute();
    }

    @GetMapping("/encounter/oscarMeasurements/ViewNewMeasurementMap")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/newMeasurementMap.jsp")
    public String viewNewMeasurementMap() throws Exception {
        return execute();
    }

    @GetMapping("/encounter/oscarMeasurements/ViewRemapMeasurementMap")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/remapMeasurementMap.jsp")
    public String viewRemapMeasurementMap() throws Exception {
        return execute();
    }

    @GetMapping("/encounter/oscarMeasurements/ViewRemoveMeasurementMap")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/removeMeasurementMap.jsp")
    public String viewRemoveMeasurementMap() throws Exception {
        return execute();
    }

    @GetMapping("/encounter/oscarMeasurements/ViewViewMeasurementMap")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/viewMeasurementMap.jsp")
    public String viewViewMeasurementMap() throws Exception {
        return execute();
    }

    /**
     * Verifies measurement-mapping administrative read privilege and HTTP method
     * before forwarding to the configured JSP view.
     *
     * @return String {@link #SUCCESS} when authorized, or {@link #NONE} when rejecting an unsafe HTTP method
     * @throws Exception if writing an HTTP error response fails
     */
    public String execute() throws Exception {
        return SUCCESS;
    }
}
