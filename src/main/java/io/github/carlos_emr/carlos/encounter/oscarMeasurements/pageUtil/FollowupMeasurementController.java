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

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.reports.FollowupManagement;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Follow-ups of preventive care, such as a letter or a call: a measurement in the chart of each patient. */
@Controller
public class FollowupMeasurementController {

    private final SecurityInfoManager securityInfoManager;
    private final PlatformTransactionManager transactionManager;

    public FollowupMeasurementController(SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.transactionManager = transactionManager;
    }

    /**
     * Stores the follow-up for all patients or for none.
     *
     * @param id names the row of the page that asked, which finds it in the answer
     */
    // FindSecBugs XSS_SERVLET: the answer is text/plain, and its values are encoded for a URL.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "the answer is text/plain with URL-encoded values")
    @PostMapping("/oscarMeasurement/AddShortMeasurement")
    @RequiresPrivilege(value = "_measurement", level = SecurityInfoManager.WRITE)
    public void add(HttpServletResponse response, LoggedInInfo user, @RequestParam String followupType,
                    @RequestParam String followupValue, @RequestParam List<Integer> demos,
                    @RequestParam(required = false) String message, @RequestParam(defaultValue = "") String id)
            throws IOException {
        // An empty parameter arrives as a list with a null in it.
        if (demos.isEmpty() || demos.stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "demos names no patient");
        }
        String[] patients = demos.stream().map(String::valueOf).toArray(String[]::new);
        for (String patient : patients) {
            PatientRecordAccess.requireCanonicalOrGeneral(securityInfoManager, user, patient, "_measurement", "w");
        }
        Date now = new Date();
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                new FollowupManagement().markFollowupProcedure(followupType, followupValue, patients,
                        user.getLoggedInProviderNo(), now, message));

        response.setContentType("text/plain; charset=UTF-8");
        response.getWriter().print("id=" + encode(id) // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- text/plain response with URLEncoder.encode()
                + "&followupValue=" + encode(followupValue)
                + "&Date=" + encode(UtilDateUtilities.DateToString(now)));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
