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
 *
 * Modified by the CARLOS EMR Project in 2026: patient-scoped access, PDF signature
 * check, bounded parameters, read audit.
 *
 * The inline lab PDF display is adapted from open-osp/Open-O commits
 * 4b5a3d62e6 and b63af33e90 (GPL); this CARLOS implementation adds the
 * per-OBX detection, PDF signature check and size handling below.
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.io.IOException;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Serves the PDF that came inside a laboratory report in HL7 (an OBX of type {@code ED}): in the frame of the report's
 * page, and as a download.
 *
 * <p>Nothing of an answer is written before every check has passed. In this order:</p>
 * <ol>
 *   <li>an address that names no document, or {@code legacy=true} for a report of another kind than PATHL7: 400;</li>
 *   <li>a report that is filed under patients is served to users who may read the labs and the record of each of
 *       them; one that is filed under nobody needs only the right for labs, as in the Inbox;</li>
 *   <li>a preview that the clinic has turned off, an unknown report, a place in it that does not exist or holds no
 *       document: 404;</li>
 *   <li>content that is not a PDF: 415, because a laboratory chooses what it sends, and the browser must not run
 *       it;</li>
 *   <li>a PDF that is too large for the preview: 413; the page then refers to the download;</li>
 *   <li>a reading that cannot be recorded in the access log: 500.</li>
 * </ol>
 *
 * @since 2026-09-30
 */
@Controller
public class EmbeddedLabDocumentController {

    /** The name of these documents in the access log. */
    public static final String AUDIT_CONTENT = "LabEmbeddedDocument";

    /**
     * Keeps everything but the browser's own PDF viewer from running, and other sites from framing the document.
     * {@code scripts/lab-embedded-pdf-playwright-checks.js} checks that the viewer still draws under it.
     */
    static final String CONTENT_SECURITY_POLICY = "default-src 'none'; frame-ancestors 'self'; sandbox";

    private static final String LAB = "_lab";
    private static final long NO_LIMIT = 0;
    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final Hl7TextMessageDao reports;
    private final PatientLabRoutingDao routings;
    private final LabPdfPreviewSettingsService previews;

    public EmbeddedLabDocumentController(SecurityInfoManager rights, Hl7TextMessageDao reports,
                                         PatientLabRoutingDao routings, LabPdfPreviewSettingsService previews) {
        this.rights = rights;
        this.reports = reports;
        this.routings = routings;
        this.previews = previews;
    }

    /** The preview on the page of the report. The clinic can turn it off and limits the size of a document. */
    @GetMapping("/lab/ViewEmbeddedDocumentFromLab")
    @RequiresPrivilege(LAB)
    public void preview(@ModelAttribute EmbeddedLabDocumentForm place, LoggedInInfo user,
                        HttpServletRequest request, HttpServletResponse response) throws IOException {
        String patient = requirePatients(user, place);
        LabPdfPreviewSettings settings = previews.load();
        if (!settings.inlinePreviewEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        send(place, "inline", settings.maxBytes(), patient, user, request, response);
    }

    /** The link "Download PDF". Without a limit, because it is the way to a document too large for the preview. */
    @GetMapping("/lab/DownloadEmbeddedDocumentFromLab")
    @RequiresPrivilege(LAB)
    public void download(@ModelAttribute EmbeddedLabDocumentForm place, LoggedInInfo user,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        send(place, "attachment", NO_LIMIT, requirePatients(user, place), user, request, response);
    }

    /** The status alone: a page with an explanation would land in the frame, or in the file of the download. */
    @ExceptionHandler
    public void refuse(ResponseStatusException refusal, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setStatus(refusal.getStatusCode().value());
    }

    /** @return the first patient for the access log, {@code null} if the report is filed under nobody */
    private String requirePatients(LoggedInInfo user, EmbeddedLabDocumentForm place) {
        if (!place.isReadable()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String first = null;
        for (PatientLabRouting routing : routings.findByLabNoAndLabType(place.report(), LabResultData.HL7TEXT)) {
            Integer patient = routing.getDemographicNo();
            if (patient != null && patient > 0) {
                LabPatientAccess.requirePatient(rights, user, patient);
                requireRead(user, LAB, patient);
                requireRead(user, "_demographic", patient);
                first = first == null ? patient.toString() : first;
            }
        }
        return first;
    }

    private void requireRead(LoggedInInfo user, String object, Integer patient) {
        if (!rights.hasPrivilege(user, object, SecurityInfoManager.READ, patient.toString())) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
    }

    // FindSecBugs HRS_REQUEST_PARAMETER_TO_HTTP_HEADER: the name of the file has the number of the report as an int.
    @SuppressFBWarnings(value = "HRS_REQUEST_PARAMETER_TO_HTTP_HEADER",
            justification = "labNo is parsed to an int and formatted again before it reaches the name of the file")
    private void send(EmbeddedLabDocumentForm place, String disposition, long limit, String patient,
                      LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        MessageHandler report = requireDocument(place);
        byte[] content = null;
        long size;
        if ("HEAD".equals(request.getMethod())) {
            // The document is measured without keeping it in memory: nobody gets it, and a download has no limit.
            var found = EmbeddedLabDocumentLoader.inspect(report, place.segmentIndex(), place.groupIndex(), limit);
            requirePdf(place, found.status());
            size = found.sizeBytes();
        } else {
            var loaded = EmbeddedLabDocumentLoader.load(report, place.segmentIndex(), place.groupIndex(), limit);
            requirePdf(place, loaded.status());
            content = loaded.bytes();
            size = content.length;
            audit(place, disposition, patient, user);
        }
        response.setContentType("application/pdf");
        response.setContentLengthLong(size);
        response.setHeader("Content-Disposition", disposition + "; filename=\"Lab-" + place.report() + ".pdf\"");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", CONTENT_SECURITY_POLICY);
        if (content != null) {
            response.getOutputStream().write(content); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- verified %PDF- bytes served as application/pdf with nosniff
        }
    }

    private MessageHandler requireDocument(EmbeddedLabDocumentForm place) {
        Hl7TextMessage message = reports.find(place.report());
        MessageHandler report = message == null ? null : Factory.getHandler(message);
        if (report == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (place.isSaidToBeLegacy() && !(report instanceof PATHL7Handler)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        int segment = place.segmentIndex();
        int group = place.groupIndex();
        if (segment >= report.getOBRCount() || group >= report.getOBXCount(segment)
                || !report.isOBXEmbeddedDocument(segment, group)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return report;
    }

    private static void requirePdf(EmbeddedLabDocumentForm place, EmbeddedLabDocumentLoader.Status status) {
        switch (status) {
            case PDF -> { /* the only kind of content that is served */ }
            case EMPTY -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            case TOO_LARGE -> throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE);
            case NOT_PDF, TEXT -> {
                logger.warn("Refused embedded lab document that is not a PDF: labNo={}", place.report());
                throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
            }
        }
    }

    /** Written before the document goes out, and strictly: nobody reads a document without an entry in the log. */
    private static void audit(EmbeddedLabDocumentForm place, String disposition, String patient, LoggedInInfo user) {
        try {
            LogAction.addLogStrict(user, LogConst.READ, AUDIT_CONTENT, String.valueOf(place.report()), patient,
                    "segment=" + place.segmentIndex() + ",group=" + place.groupIndex() + ",disposition=" + disposition);
        } catch (RuntimeException failure) {
            logger.error("Refused embedded lab document: the read audit failed for labNo={}: {}", place.report(),
                    LogSafe.exceptionTrace(failure));
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
}
