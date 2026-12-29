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


package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import java.util.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;



import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RptSelectCDMReportController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;

    public RptSelectCDMReportController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/SelectCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "patientWhoMetGuideline",
            view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsMetGuidelineCDMReport.jsp")
    @Outcome(name = "patientInAbnormalRange",
            view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport.jsp")
    @Outcome(name = "freqencyOfReleventTests",
            view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport.jsp")
    public String execute()
            throws Exception {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        HttpSession session = request.getSession();
        String CDMgroup = (String) this.getValue("CDMgroup");

        // CWE-501: validate CDMgroup at trust boundary -- reject control chars and excessive length
        if (CDMgroup != null && (CDMgroup.length() > 100 || !CDMgroup.matches("[^\\p{Cntrl}]+"))) {
            throw new SecurityException("Invalid CDM group name");
        }

        MiscUtils.getLogger().debug("The selected group is {}", CDMgroup);
        RptMeasurementTypesBeanHandler hd = new RptMeasurementTypesBeanHandler(CDMgroup);
        Vector mInstrcVector = hd.getMeasuringInstrcBeanVector();

        for (int i = 0; i < mInstrcVector.size(); i++) {
            RptMeasuringInstructionBeanHandler mInstrcs = (RptMeasuringInstructionBeanHandler) mInstrcVector.elementAt(i);
            String mInstrcName = "mInstrcs" + i;
            session.setAttribute(mInstrcName, mInstrcs); // nosemgrep: tainted-session-from-http-request -- DAO-sourced measuring instruction bean from RptMeasurementTypesBeanHandler

        }
        MiscUtils.getLogger().debug("the value of forward is :" + forward);
        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = (now.get(Calendar.MONTH) + 1);
        int curDay = now.get(Calendar.DAY_OF_MONTH);
        String today = now.get(Calendar.YEAR) + "-" + (now.get(Calendar.MONTH) + 1) + "-" + now.get(Calendar.DATE);
        String lastYear = now.get(Calendar.YEAR) - 1 + "-" + (now.get(Calendar.MONTH) + 1) + "-" + now.get(Calendar.DATE);

        session.setAttribute(CdmReportContexts.MEASUREMENT_TYPES, hd); // nosemgrep: tainted-session-from-http-request -- DAO-sourced measurement types handler
        // nosemgrep: tainted-session-from-http-request -- CDMgroup validated via regex [^\\p{Cntrl}]+, length-capped to 100; action guarded by _report read privilege
        session.setAttribute(CdmReportContexts.GROUP, CDMgroup);
        session.setAttribute(CdmReportContexts.TODAY, today); // nosemgrep: tainted-session-from-http-request -- server-generated date string from GregorianCalendar
        session.setAttribute(CdmReportContexts.LAST_YEAR, lastYear); // nosemgrep: tainted-session-from-http-request -- server-generated date string from GregorianCalendar

        CdmReportContexts.issue(request, Map.of(CdmReportContexts.MEASUREMENT_TYPES, hd, CdmReportContexts.GROUP, CDMgroup == null ? "" : CDMgroup,
                CdmReportContexts.TODAY, today, CdmReportContexts.LAST_YEAR, lastYear));

        if (forward != null) {
            if (forward.compareTo("patientWhoMetGuideline") == 0) {
                return "patientWhoMetGuideline";
            } else if (forward.compareTo("patientInAbnormalRange") == 0) {
                return "patientInAbnormalRange";
            } else if (forward.compareTo("freqencyOfReleventTests") == 0) {
                return "freqencyOfReleventTests";
            } else if (forward.compareTo("medicationsPrescribed") == 0) {
                return "medicationsPrescribed";
            }
        }
        return "patientWhoMetGuideline";
    }

    private final Map values = new HashMap();

    public void setValue(String key, Object value) {
        values.put(key, value);
    }

    /**
     * Returns a {@code value(key)} form field. Struts 7 never binds these names through
     * {@link #setValue}, so the posted request parameter is the source; see
     * {@link MappedFormValues}.
     */
    public Object getValue(String key) {
        Object value = values.get(key);
        return value != null ? value : MappedFormValues.get(request, key);
    }

    @FormField
    private String forward;

    public String getForward() {
        return forward;
    }

    public void setForward(String forward) {
        this.forward = forward;
    }
}
