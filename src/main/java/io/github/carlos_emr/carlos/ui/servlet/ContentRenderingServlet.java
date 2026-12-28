/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.ui.servlet;

import java.io.IOException;
import java.io.OutputStream;
import java.net.SocketException;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;

import io.github.carlos_emr.carlos.log.LogAction;

/**
 * This servlet requires a parameter called "source" which should signify where to get the image from.
 * An optional parameter is "download" where if the parameter is present it will download the item instead of rendering it. (the value of the parameter is not significant, i.e. download=true and download=false will both cause it to download).
 * <p>
 * Example, source=prescriptionQrCode. Depending on the source, you can optionally add more parameters, as examples a prescriptionQrCode may need a
 * prescriptionId=5&amp;download=true
 * <p>
 * The only source is a prescription QR code: an HL7 message carrying the patient's identity and medications. The
 * servlet therefore refuses on its own, before any lookup, a request without a session (401) or without
 * {@code _rx} read (403), should LoginFilter ever be bypassed. It answers a prescription whose patient the caller
 * may not read prescriptions of, or whose record the caller may not open, exactly like one that does not exist
 * (404): the same patient gate as the Rx preview and print pages and the prescription signature image. A failed
 * lookup or rights check is a server error (500), never reported as a missing prescription. A new source must
 * bring its own gate.
 */
public final class ContentRenderingServlet extends HttpServlet {
    private static Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient PrescriptionDao prescriptionDao;

    /** The container's constructor; the Spring context is up before this servlet's first request. */
    public ContentRenderingServlet() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(PrescriptionDao.class));
    }

    ContentRenderingServlet(SecurityInfoManager securityInfoManager, PrescriptionDao prescriptionDao) {
        this.securityInfoManager = securityInfoManager;
        this.prescriptionDao = prescriptionDao;
    }

    public enum Source {
        prescriptionQrCode
    }

    public class Content {
        public String contentType;
        public byte[] data;
    }

    @Override
    public final void doGet(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            sendError(response, HttpServletResponse.SC_UNAUTHORIZED, "Login required");
            return;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, null)) {
            sendError(response, HttpServletResponse.SC_FORBIDDEN, "Prescription read privilege required");
            return;
        }
        try {
            Content content = getContent(request, loggedInInfo);

            if (content != null) {
                String download = request.getParameter("download");
                if (download != null) response.setContentType("application/octet-stream");
                else response.setContentType(content.contentType);

                logger.debug("Returning contentType=" + content.contentType + ", download override=" + response.getContentType());
                logger.debug("Returning contentLength=" + content.data.length);

                response.setContentLength(content.data.length);
                OutputStream os = response.getOutputStream();
                os.write(content.data);
                os.flush();
            } else {
                sendError(response, HttpServletResponse.SC_NOT_FOUND, "Resource not found");
            }
        } catch (Exception e) {
            if (e.getCause() instanceof SocketException) {
                logger.warn("An error we can't handle that's expected infrequently. " + e.getMessage());
            } else {
                logger.error("Unexpected error. qs=" + LogSafe.sanitize(request.getQueryString()), e);
                if (!response.isCommitted()) {
                    sendError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Internal Server Error");
                }
            }
        }
    }

    /**
     * Sends an error status. A client that has gone away cannot be told anything, so the
     * {@link IOException} that reports it ends the request quietly instead of escaping the servlet.
     */
    private static void sendError(HttpServletResponse response, int status, String message) {
        try {
            response.sendError(status, message);
        } catch (IOException clientGone) {
            logger.debug("Could not send status {}: {}", status, clientGone.getMessage());
        }
    }

    /**
     * The content the request names, or {@code null} when there is none to show it: an unknown source, a malformed
     * id, or a record that does not exist or is not the caller's to read. A failed lookup is not swallowed here:
     * it reaches {@link #doGet}, which answers 500 rather than reporting an outage as a missing record.
     */
    private Content getContent(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        String source = request.getParameter("source");
        if (Source.prescriptionQrCode.name().equals(source)) {
            return getPrescriptionQrCodeContent(request, loggedInInfo);
        }
        return null;
    }

    private Content getPrescriptionQrCodeContent(HttpServletRequest request, LoggedInInfo loggedInInfo) {
        // for prescriptions we need prescriptionId.
        int prescriptionId;
        try {
            prescriptionId = Integer.parseInt(request.getParameter("prescriptionId"));
        } catch (NumberFormatException malformed) {
            return null;
        }

        // The prescription must belong to a patient the caller may read; otherwise it is not found.
        Prescription prescription = prescriptionDao.find(prescriptionId);
        if (prescription == null || !mayReadPrescriptionsOf(loggedInInfo, prescription.getDemographicId())) {
            return null;
        }

        Content content = new Content();
        content.contentType = getServletContext().getMimeType("prescription_" + prescriptionId + "qr_code.png");
        // CARLOS Rx fetches the image after a notes save. A second window can change
        // the comment before this request arrives. Encode only the row we checked.
        String reviewed = request.getHeader("X-Carlos-Rx-Comment-Hash");
        if (reviewed != null && !RxSourceVersionValidator.commentDigest(prescription.getComments()).equals(reviewed)) {
            return null;
        }
        content.data = reviewed == null ? PrescriptionQrCodeUIBean.getPrescriptionHl7QrCodeImage(prescriptionId)
                : PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription);
        if (content.data == null) {
            // The bean has logged why (without the message's clinical values); this is a server fault.
            throw new IllegalStateException("Prescription QR code generation failed");
        }

        LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), getClass().getSimpleName(), "getPrescriptionQrCodeContent", "prescriptionId=" + prescriptionId);

        return (content);
    }

    /**
     * Whether the caller may read prescriptions of this patient and open the patient's record: the gate the Rx
     * preview and print pages ({@code RxRequestedPatientAccess}) and the prescription signature image
     * ({@link ImageRenderingServlet}) apply. A patient directive that refuses the patient is a refusal like any
     * other; any other failure of the check propagates, so it is answered as a server error.
     */
    private boolean mayReadPrescriptionsOf(LoggedInInfo loggedInInfo, Integer demographicId) {
        if (demographicId == null || demographicId <= 0) {
            return false;
        }
        try {
            return securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ,
                    String.valueOf(demographicId))
                    && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicId);
        } catch (PatientDirectiveException directive) {
            return false;
        }
    }
}
