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
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData.ReportChainUpdate;
import io.github.carlos_emr.carlos.lab.service.CommonLabResultWriteService;
import io.github.carlos_emr.carlos.lab.service.LabMacroService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The review of a report in the inbox: a provider acknowledges it, gives it another status, comments on it or runs a macro of the
 * preferences on it. All of it is signed by the provider who is signed in. The page can have been opened from the inbox of somebody
 * else, for whom the report stays new.
 */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class ReportStatusUpdateController {

    private static final Logger logger = MiscUtils.getLogger();
    /** Always empty. A script from the cache of a browser may still read it. */
    private static final String RETAINED_VERSIONS = "retainedVersionIds";

    private final LabMacroService macros;
    private final CommonLabResultWriteService reportWrites;

    public ReportStatusUpdateController(LabMacroService macros, CommonLabResultWriteService reportWrites) {
        this.macros = macros;
        this.reportWrites = reportWrites;
    }

    /**
     * Stores the status and files the older versions of the report with it. A script, which sends {@code ajaxcall=yes}, is told what has
     * left the inbox; a form gets the page that closes its window.
     */
    @PostMapping(path = "/oscarMDS/UpdateStatus", params = "!method")
    public String updateStatus(@ModelAttribute ReportReviewForm review, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (!review.isComplete()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        ReportChainUpdate stored = reportWrites.updateReviewedReportStatus(review.segmentID(), user, review.statusCode(),
                review.comment(), review.labType(), false, review.multiID());
        if (review.statusCode() == 'A') {
            logAcknowledgement(review, user, request.getRemoteAddr(), stored.patient());
        }
        if (!"yes".equals(review.ajaxcall())) {
            return "oscarMDS/Close";
        }
        // The inbox counts the rows that were new, which only the server knows.
        JsonResponseWriter.write(response, Map.of("clearedCount", stored.clearedCount(),
                "affectedVersionIds", stored.affectedVersionIds(),
                RETAINED_VERSIONS, List.of()));
        return null;
    }

    @PostMapping("/oscarMDS/AddReportComment")
    public void addComment(@ModelAttribute ReportReviewForm review, LoggedInInfo user, HttpServletResponse response) throws IOException {
        if (!review.isComplete()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (!reportWrites.commentOnReviewedReport(review.segmentID(), user, review.statusCode(), review.comment(),
                review.labType())) {
            throw new IllegalStateException("The comment was not stored");
        }
        JsonResponseWriter.write(response, Map.of("date", ConversionUtils.toDateString(new Date(), "dd-MMM-yy HH mm")));
    }

    /** The script on the page asks {@code acknowledged}, not {@code success}, whether the report has left the inbox. */
    @PostMapping("/oscarMDS/RunMacro")
    public void runMacro(@ModelAttribute LabMacroForm form, LoggedInInfo user, HttpServletResponse response) throws IOException {
        if (form.name() == null) {
            JsonResponseWriter.write(response, notRun("No macro name provided"));
            return;
        }
        Optional<LabMacroService.Outcome> outcome = macros.run(user, form.name(), form.report());
        JsonResponseWriter.write(response, outcome.map(done -> Map.<String, Object>of(
                "success", done.success(),
                "acknowledged", done.acknowledged(),
                "clearedCount", done.clearedCount(),
                "affectedVersionIds", done.affectedVersionIds(),
                RETAINED_VERSIONS, List.of())).orElseGet(() -> notRun("No macros defined in provider preferences")));
    }

    private static Map<String, Object> notRun(String reason) {
        return Map.of("success", false, "error", reason);
    }

    /** The report is reviewed already. A failure here must not make the provider do it again. */
    private static void logAcknowledgement(ReportReviewForm review, LoggedInInfo user, String clientAddress, String patient) {
        try {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.ACK, LogConst.CON_HL7_LAB, review.segmentID().toString(),
                    clientAddress, patient);
        } catch (RuntimeException failure) {
            logger.error("A report was acknowledged without an audit entry ({})", failure.getClass().getSimpleName());
        }
    }
}
