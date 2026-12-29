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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class EctSetupDisplayHistoryController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private EctMeasurementsDataBeanHandler measurementsData;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient MeasurementTypeDao measurementTypeDao;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public EctSetupDisplayHistoryController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(MeasurementTypeDao.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected security manager
     * @param measurementTypeDao MeasurementTypeDao the injected measurement type DAO
     */
    public EctSetupDisplayHistoryController(
            SecurityInfoManager securityInfoManager,
            MeasurementTypeDao measurementTypeDao) {
        this.securityInfoManager = securityInfoManager;
        this.measurementTypeDao = measurementTypeDao;
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/SetupDisplayHistory",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "continue", view = "/WEB-INF/jsp/encounter/oscarMeasurements/DisplayHistory.jsp")
    public String execute()
            throws Exception {

        String demographicNo;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                demographicNo, "_measurement", "r");

        String type = request.getParameter("type");
        MiscUtils.getLogger().debug("Type: {}", LogSafe.sanitize(type));
        Integer demo = Integer.valueOf(demographicNo);
        request.setAttribute("demographicNo", demo);
        if (type != null) {
            if (type.isBlank() || measurementTypeDao.findByType(type).isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid measurement type");
                return NONE;
            }
            String pageParameter = request.getParameter("historyPage");
            int page;
            try {
                page = pageParameter == null ? 0 : Integer.parseInt(pageParameter);
                if (page < 0 || page >= Integer.MAX_VALUE / EctMeasurementsDataBeanHandler.HISTORY_PAGE_SIZE) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException invalidPage) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid history page");
                return NONE;
            }
            int offset = page * EctMeasurementsDataBeanHandler.HISTORY_PAGE_SIZE;
            measurementsData = new EctMeasurementsDataBeanHandler(demo, type, offset, false);
            request.setAttribute("historyPage", page);
            request.setAttribute("type", type);
        }
        return "continue";
    }

    @PageAttribute
    public EctMeasurementsDataBeanHandler getMeasurementsData() {
        return measurementsData;
    }
}
