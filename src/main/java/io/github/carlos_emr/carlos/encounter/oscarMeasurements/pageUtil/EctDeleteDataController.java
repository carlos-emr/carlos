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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctDeleteDataController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final MeasurementsDeletedDao measurementsDeletedDao;
    private final MeasurementDao measurementDao;

    public EctDeleteDataController(SecurityInfoManager securityInfoManager,
            MeasurementsDeletedDao measurementsDeletedDao, MeasurementDao measurementDao) {
        this.securityInfoManager = securityInfoManager;
        this.measurementsDeletedDao = measurementsDeletedDao;
        this.measurementDao = measurementDao;
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/DeleteData", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/encounter/oscarMeasurements/SetupDisplayHistory")
    public String deleteData(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/DeleteData2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/close.jsp")
    public String deleteData2(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        return execute(request, response);
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        // Deleting is a mutation: every caller (DisplayHistory.jsp, newHistoryIndex.jsp,
        // AddMeasurementData.jsp and the Health Tracker's fetch) posts, and CSRFGuard only
        // protects POST/PUT/DELETE/PATCH, so a GET here would let a link or an image tag in a
        // logged-in session tombstone and delete a measurement without any token. Refuse it
        // before any lookup, as HealthTrackerUpdateController does. HTTP method names are
        // case-sensitive (RFC 9110 section 9.1), so compare exactly.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "d", null)) {
            throw new SecurityException("missing required sec object (_measurement)");
        }

        String expectedPatient = null;
        if (getType() != null || request.getParameter("demographicNo") != null
                || request.getParameter("demographic_no") != null) {
            try {
                expectedPatient = EncounterPatientContext.requireDemographicNo(request);
            } catch (IllegalArgumentException invalidPatient) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
                return NONE;
            }
        }

        if (deleteCheckbox != null) {

            // Authorize every row before removing any of them. The ids are
            // client-supplied and name rows directly, so the chart-wide privilege
            // above does not say whether this caller may touch THESE patients'
            // charts; the owning demographic comes off each row itself, which means
            // nothing has to be passed in and every caller of this endpoint is
            // covered. Checking inside the delete loop would let a batch that mixes
            // an authorized id with another patient's delete the first and then
            // refuse the second, which is a partial delete nobody asked for.
            List<Measurement> authorized = new ArrayList<>();
            for (int i = 0; i < deleteCheckbox.length; i++) {
                MiscUtils.getLogger().debug(deleteCheckbox[i]);

                Measurement m = measurementDao.find(ConversionUtils.fromIntString(deleteCheckbox[i]));
                if (m == null) {
                    continue;
                }
                if (expectedPatient != null && !expectedPatient.equals(String.valueOf(m.getDemographicId()))) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Measurement does not belong to the requested patient");
                    return NONE;
                }
                if (!isAllowedToDelete(loggedInInfo, m.getDemographicId())) {
                    throw new SecurityException("missing required sec object (_measurement)");
                }
                authorized.add(m);
            }

            String auditProvider = loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo();
            for (Measurement m : authorized) {
                measurementsDeletedDao.persist(new MeasurementsDeleted(m));
                measurementDao.remove(m.getId());
                // One audit row per reading removed, filed under its patient and named by its id (the
                // archived copy keeps it as originalId). Never the reading or its comment.
                LogAction.addLog(auditProvider, LogConst.DELETE, LogConst.CON_MEASUREMENT, String.valueOf(m.getId()),
                        request.getRemoteAddr(), String.valueOf(m.getDemographicId()));
            }
        }

        if (this.getType() != null) {
            response.sendRedirect(
                request.getContextPath()
                    + "/encounter/oscarMeasurements/SetupDisplayHistory?type="
                    + URLEncoder.encode(this.getType(), StandardCharsets.UTF_8.name())
                    + "&demographicNo=" + expectedPatient);
            return NONE;
        }
        return SUCCESS;
    }

    /**
     * Whether the logged-in provider may delete a measurement belonging to
     * {@code demographicNo}.
     *
     * <p>Package-private so the contract can be driven directly from a test.
     */
    boolean isAllowedToDelete(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (demographicNo == null) {
            return false;
        }
        return securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "d", String.valueOf(demographicNo))
                && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo);
    }

    @FormField
    private String[] deleteCheckbox;

    public String[] getDeleteCheckbox() {
        return deleteCheckbox;
    }

    public void setDeleteCheckbox(String[] deleteCheckbox) {
        this.deleteCheckbox = deleteCheckbox;
    }

    @FormField
    private String type;

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }
}
