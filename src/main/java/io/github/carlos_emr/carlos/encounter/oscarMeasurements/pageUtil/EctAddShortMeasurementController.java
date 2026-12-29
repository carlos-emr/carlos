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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.prevention.reports.FollowupManagement;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author jay
 */

@PageController
public class EctAddShortMeasurementController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final PlatformTransactionManager platformTransactionManager;

    public EctAddShortMeasurementController(SecurityInfoManager securityInfoManager,
            PlatformTransactionManager platformTransactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.platformTransactionManager = platformTransactionManager;
    }

    @RequestMapping(path = "/oscarMeasurement/AddShortMeasurement", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if ("addMeasurements".equals(request.getParameter("method"))) {
            return addMeasurements(request);
        }
        return unspecified(request, response);
    }

    private LoggedInInfo authorizedActor(HttpServletRequest request) {
        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (actor == null || actor.getLoggedInProviderNo() == null ||
                !securityInfoManager.hasPrivilege(actor, "_measurement", "w", (String) null)) {
            throw new SecurityException("Missing measurement privilege");
        }
        return actor;
    }

    private void requirePatient(LoggedInInfo actor, String value) {
        int patient;
        try {
            patient = Integer.parseInt(value);
        } catch (NumberFormatException invalid) {
            throw new SecurityException("Invalid measurement patient");
        }
        if (patient <= 0 || !Integer.toString(patient).equals(value)
                || !securityInfoManager.hasPrivilege(actor, "_measurement", "w", value)
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, patient)) {
            throw new SecurityException("Measurement access denied");
        }
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private String unspecified(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo actor = authorizedActor(request);

        //MARK IN MEASUREMENTS????
        String followUpType = request.getParameter("followupType"); //"FLUF";
        String followUpValue = request.getParameter("followupValue"); //"L1";
        String[] demos = request.getParameterValues("demos");
        String id = request.getParameter("id");
        String providerNo = actor.getLoggedInProviderNo();

        String comment = request.getParameter("message");
        if (followUpType != null && followUpValue != null) {
            if (demos == null || demos.length == 0) throw new SecurityException("Missing measurement patients");
            for (String patient : demos) requirePatient(actor, patient);
            FollowupManagement fup = new FollowupManagement();

            new TransactionTemplate(platformTransactionManager)
                    .executeWithoutResult(status -> fup.markFollowupProcedure(
                            followUpType, followUpValue, demos, providerNo, new Date(), comment));
            
            response.setContentType("text/plain; charset=UTF-8");

            // Properly encode user input to prevent XSS vulnerability
            String encodedId = URLEncoder.encode(id != null ? id : "", "UTF-8");
            String encodedFollowupValue = URLEncoder.encode(followUpValue != null ? followUpValue : "", "UTF-8");
            String encodedDate = URLEncoder.encode(UtilDateUtilities.DateToString(new Date()), "UTF-8");
            
            response.getWriter().print("id=" + encodedId + // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- text/plain response with URLEncoder.encode()
                                      "&followupValue=" + encodedFollowupValue + 
                                      "&Date=" + encodedDate);
        }
        return null;
    }

    /*
     * Add Measurements from prevention report.  Allow multiple values with multiple demos
     */
    private String addMeasurements(HttpServletRequest request) {

        LoggedInInfo actor = authorizedActor(request);

        String followUpType = request.getParameter("followUpType");
        String[] arrDemoContactMethods = request.getParameterValues("nsp");
        String providerNo = actor.getLoggedInProviderNo();
        Map<String, List<String>> nextContactMethods = new HashMap<String, List<String>>();
        String[] arrDemoMethod = null;
        List<String> demos;

        if (arrDemoContactMethods != null) {
            for (int idx = 0; idx < arrDemoContactMethods.length; ++idx) {
                arrDemoMethod = arrDemoContactMethods[idx].split(",", -1);
                if (arrDemoMethod.length != 2 || arrDemoMethod[1].isBlank()) {
                    throw new SecurityException("Invalid measurement request");
                }
                requirePatient(actor, arrDemoMethod[0]);

                demos = nextContactMethods.get(arrDemoMethod[1]);
                if (demos == null) {
                    demos = new ArrayList<String>();
                    nextContactMethods.put(arrDemoMethod[1], demos);
                }

                demos.add(arrDemoMethod[0]);
            }

        }

        if (followUpType != null && !nextContactMethods.isEmpty()) {
            FollowupManagement fup = new FollowupManagement();
            Date observed = new Date();
            new TransactionTemplate(platformTransactionManager)
                    .executeWithoutResult(status -> nextContactMethods.forEach((method, patients) ->
                            fup.markFollowupProcedure(followUpType, method, patients.toArray(String[]::new),
                                    providerNo, observed, null)));
        }

        return null;
    }

}
