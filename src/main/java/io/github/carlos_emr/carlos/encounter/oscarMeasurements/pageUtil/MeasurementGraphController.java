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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.eform.util.BrowserChartRenderer;
import io.github.carlos_emr.carlos.eform.util.ChartRenderFailure;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** The pictures of a patient's measurements, medications and laboratory results over time. */
@Controller
public class MeasurementGraphController {
    private static final Logger log = MiscUtils.getLogger();
    private static final int WIDTH = 1000;
    private static final int HEIGHT = 600;
    private static final int MEDICATION_ROW_HEIGHT = 30;

    private final SecurityInfoManager securityInfoManager;
    private final MeasurementChartLoader charts;

    public MeasurementGraphController(SecurityInfoManager securityInfoManager, MeasurementChartLoader charts) {
        this.securityInfoManager = securityInfoManager;
        this.charts = charts;
    }

    /** The readings of one type; those of {@code type2} get an axis of their own. */
    @GetMapping(value = "/encounter/GraphMeasurements", params = "!method")
    @RequiresSignIn("checks _measurement for the patient")
    public void showMeasurements(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                                 @RequestParam String type, @RequestParam(required = false) String type2)
            throws IOException {
        int patient = patient(request, user, "_measurement");
        draw(request, response, HEIGHT, () -> charts.measurements(user, patient, type, type2));
    }

    /** @param timeline the version of the drug profile that the drugs were chosen in; without it they are DINs */
    @GetMapping("/encounter/GraphMeasurementsMedications")
    @RequiresSignIn("checks _measurement and _rx for the patient")
    public void showMedications(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                                @RequestParam(name = "drug", required = false) String[] chosen,
                                @RequestParam(required = false) String timeline) throws IOException {
        int patient = patient(request, user, "_measurement", "_rx");
        String[] drugs = chosen == null ? new String[0] : chosen;
        draw(request, response, Math.max(HEIGHT, drugs.length * MEDICATION_ROW_HEIGHT),
                () -> charts.medications(user, patient, drugs, timeline));
    }

    /** The results of one laboratory test, above the prescriptions of the chosen drugs when there are any. */
    @GetMapping("/encounter/GraphMeasurementsLabResults")
    @RequiresSignIn("checks _measurement and _lab for the patient, and _rx when drugs are chosen")
    public void showLabResults(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                               @RequestParam String labType, @RequestParam String identifier,
                               @RequestParam String testName,
                               @RequestParam(name = "drug", required = false) String[] drugs) throws IOException {
        int patient = patient(request, user, "_measurement", "_lab");
        if (drugs == null) {
            draw(request, response, HEIGHT, () -> charts.labResults(user, patient, labType, identifier, testName));
            return;
        }
        patient(request, user, "_rx");
        draw(request, response, HEIGHT, () ->
                charts.labResultsWithMedications(user, patient, labType, identifier, testName, drugs));
    }

    /** The patient of the request, about whom the user may read all of these. */
    private int patient(HttpServletRequest request, LoggedInInfo user, String... objects) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        for (String object : objects) {
            PatientRecordAccess.require(securityInfoManager, user, patient, object, SecurityInfoManager.READ);
        }
        return Integer.parseInt(patient);
    }

    /** Sends a picture when it is complete, and otherwise a status that says why there is none. */
    private static void draw(HttpServletRequest request, HttpServletResponse response, int height,
                             Supplier<MeasurementChart> chart) throws IOException {
        ByteArrayOutputStream image = new ByteArrayOutputStream();
        try {
            BrowserChartRenderer.write(request.getServletContext(), image, chart.get(), WIDTH, height, "png");
        } catch (IOException | RuntimeException unavailable) {
            log.warn("Measurement graph unavailable: reason={}, exception={}",
                    ChartRenderFailure.code(unavailable), LogSafe.exceptionTrace(unavailable));
            GraphFailurePage.send(request, response, unavailable, "Graph unavailable; "
                    + (ChartRenderFailure.status(unavailable) == HttpServletResponse.SC_SERVICE_UNAVAILABLE
                            ? "retry shortly." : "review the source history or contact your administrator."));
            return;
        }
        response.setContentType("image/png");
        response.setContentLength(image.size());
        image.writeTo(response.getOutputStream());
    }
}
