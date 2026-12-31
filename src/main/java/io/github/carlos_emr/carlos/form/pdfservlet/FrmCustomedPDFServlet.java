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


package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;

import java.io.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.*;
import java.util.List;

import javax.imageio.ImageIO;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.openpdf.text.*;
import org.openpdf.text.pdf.*;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.prescript.data.RxSatelliteClinicAddress;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.FaxJob.Direction;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.prescript.data.RxPharmacyData;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Servlet that generates customized prescription PDF documents with support for faxing.
 *
 * <p>This servlet handles two primary workflows:
 * <ul>
 *   <li><strong>PDF Generation</strong> -- Renders prescription content into a bordered PDF
 *       with clinic/patient headers, prescriber signature, and optional QR codes using OpenPDF
 *       direct content rendering.</li>
 *   <li><strong>Fax Submission</strong> -- Persists the generated PDF and creates a
 *       {@link FaxJob} record for asynchronous fax delivery to a pharmacy.</li>
 * </ul>
 *
 * <p>PDF layout is constructed entirely through {@link PdfContentByte} direct drawing
 * (lines, text, images) and {@link PdfPTable} cell placement, rather than template-based
 * AcroForm filling. Page events are handled by the inner {@link EndPage} class which
 * extends {@link PdfPageEventHelper}.
 *
 * @see FrmPDFServlet
 * @see io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean
 * @since 2001 (McMaster University)
 */
public class FrmCustomedPDFServlet extends HttpServlet {

    private static Logger logger = MiscUtils.getLogger();
    private static final String LINE_SEPARATOR_PROPERTY = "line.separator";
    private static final String PRESCRIPTION_FILE_PREFIX = "prescription_";
    private static final String TELEPHONE_LABEL = "RxPreview.msgTel";
    /** Distance from the page top to the patient heading's top edge. */
    private static final float PATIENT_HEADER_TOP_OFFSET = 110f;
    /** Historical distance from the page top to the narrow-page pharmacy block. */
    private static final float NARROW_PHARMACY_TOP_OFFSET = 170f;
    /** Vertical clearance kept between the patient heading and what a long heading displaces. */
    private static final float NARROW_PHARMACY_GAP = 5f;
    /** Prescription body top margin when no narrow-page pharmacy block and no long patient heading reach it. */
    private static final float DEFAULT_BODY_TOP_MARGIN = 185f;
    private static final float MIN_BODY_HEIGHT = 120f;
    private static final float SIGNATURE_HEIGHT = 40f;
    private static final float BELOW_SIGNATURE_LINE = 30f;
    private static final float BOTTOM_CLEARANCE = 8f;
    /** Two lines of prescription text must still fit after all repeated page elements. */
    private static final float MIN_TEXT_HEIGHT = 24f;
    private final FaxConfigDao faxConfigDao = SpringUtils.getBean(FaxConfigDao.class);
    private final FaxJobDao faxJobDao = SpringUtils.getBean(FaxJobDao.class);
    private final FaxManager faxManager = SpringUtils.getBean(FaxManager.class);
    private final PrescriptionDao prescriptionDao = SpringUtils.getBean(PrescriptionDao.class);
    private final DigitalSignatureManager digitalSignatureManager = SpringUtils.getBean(DigitalSignatureManager.class);
    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private final ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    private final DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);

    private static final String PARAM_PATIENT_NAME = "patientName";
    private static final String PARAM_PATIENT_DOB = "patientDOB";
    private static final String PARAM_PATIENT_ADDRESS = "patientAddress";
    private static final String PARAM_PATIENT_CITY_POSTAL = "patientCityPostal";
    private static final String PARAM_PATIENT_HIN = "patientHIN";
    private static final String PARAM_PATIENT_PHONE = "patientPhone";
    private static final String PARAM_PATIENT_CHART_NO = "patientChartNo";

    private static final String PARAM_CLINIC_NAME = "clinicName";
    private static final String PARAM_CLINIC_FAX = "clinicFax";
    private static final String PARAM_SATELLITE_CLINIC_ADDRESS = "scAddress";
    private static final String PARAM_SCRIPT_ID = "scriptId";
    private static final String PARAM_RX_REPRINT = "rxReprint";
    private static final String PARAM_ORIGINAL_PRINT_DATE = "origPrintDate";
    private static final String PARAM_PRINT_COUNT = "numPrints";
    private static final String PARAM_METHOD = "__method";

    /** Every request parameter that names or locates the patient on the rendered page. */
    private static final List<String> IDENTITY_PARAMETERS = List.of(
            PARAM_PATIENT_NAME, PARAM_PATIENT_DOB, PARAM_PATIENT_ADDRESS,
            PARAM_PATIENT_CITY_POSTAL, PARAM_PATIENT_HIN, PARAM_PATIENT_PHONE, PARAM_PATIENT_CHART_NO);

    /**
     * The fax reply for a prescription that is unsigned, does not exist, or is not the caller's to
     * read: one wording for all three, so it cannot be used to tell an existing script from a
     * missing one.
     */
    private static final String FAX_NOT_SIGNED_REPLY =
            "<div id='fax-failure'><h3>Error: the prescription is not signed. Sign it before faxing.</h3></div>";

    /**
     * Sends 401 for a request without a session and 403 for a caller without {@code _rx} read, each
     * with a refusal key the error page shows as the reason, as {@link PrescriptionPdfServlet}'s input
     * check does. The per-patient checks (patient gate, signature, fax rights, identity binding) still
     * follow for a caller who passes.
     *
     * @return true when the refusal has been sent
     */
    private boolean refusesCaller(HttpServletRequest req, LoggedInInfo loggedInInfo, HttpServletResponse res)
            throws java.io.IOException {
        if (loggedInInfo == null) {
            RefusalNotice.send(req, res, HttpServletResponse.SC_UNAUTHORIZED, "error.refusal.loginRequired",
                    "Login required");
            return true;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, null)) {
            RefusalNotice.send(req, res, HttpServletResponse.SC_FORBIDDEN, "error.refusal.prescriptionReadRequired",
                    "Prescription read privilege required");
            return true;
        }
        return false;
    }

    /**
     * Whether the caller may read prescriptions of the loaded prescription's own patient and open that
     * patient's record: the gate the Rx preview and print pages ({@code RxRequestedPatientAccess}) and
     * {@code ImageRenderingServlet} apply. Both paths render the prescription's page, and a print also
     * its QR code, an HL7 message with the patient's identity and medications, so neither may start
     * without it. A missing prescription, or one with no patient, never passes.
     *
     * <p>A patient directive that refuses the patient is a refusal like any other. Any other failure of
     * the check propagates: the print answers it as a server error and the fax reports it as a failed
     * preparation, never as a missing prescription.</p>
     */
    private boolean mayReadPrescriptionPatient(Prescription prescription, LoggedInInfo loggedInInfo) {
        Integer patient = prescription == null ? null : prescription.getDemographicId();
        if (patient == null || patient <= 0) {
            return false;
        }
        try {
            return securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, String.valueOf(patient))
                    && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patient);
        } catch (PatientDirectiveException e) {
            logger.warn("A directive refused the prescription's patient; refusing the render ({})",
                    e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Lets a subclass refuse a request's input once the caller is authorized and before any record
     * is read or anything is rendered. This renderer accepts every input here.
     *
     * @param req the render or fax request
     * @param res the response to send a refusal on
     * @return true when the subclass has sent a refusal
     * @throws java.io.IOException if sending the refusal fails
     */
    protected boolean refusesRenderInput(HttpServletRequest req, HttpServletResponse res) throws java.io.IOException {
        return false;
    }

    /** Parses a positive script number (prescription.script_no is a signed int); -1 when invalid. */
    private static int parsePositiveInt(String value) {
        if (value == null || !value.matches("\\d{1,10}")) {
            return -1;
        }
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException _) {
            return -1;
        }
    }

    /** True when the bytes decode as an image OpenPDF can render; guards against a non-image upload. */
    private static boolean isRenderableImage(byte[] image) {
        try {
            org.openpdf.text.Image.getInstance(image);
            return true;
        } catch (Exception _) {
            return false;
        }
    }

    /**
     * Main entry point for prescription PDF generation and fax submission.
     * Parses request parameters, generates the PDF, and either streams it directly
     * to the response or persists it for asynchronous fax delivery.
     *
     * @param req HttpServletRequest containing prescription form parameters and fax details
     * @param res HttpServletResponse to write the PDF or fax status HTML to
     * @throws jakarta.servlet.ServletException if a servlet error occurs
     * @throws java.io.IOException if an I/O error occurs during PDF generation
     */
    @Override
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    // FindSecBugs XSS_SERVLET: fax branch writes fixed status HTML and encodes dynamic values; PDF branch writes binary content
    @SuppressFBWarnings(value = {"XSS_SERVLET", "PATH_TRAVERSAL_IN"}, justification = "XSS_SERVLET: fax branch writes fixed status HTML and encodes dynamic values; PDF branch writes binary content. PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use")
    public void service(HttpServletRequest req, HttpServletResponse res) throws jakarta.servlet.ServletException, java.io.IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(req);
        boolean isFax = "oscarRxFax".equals(req.getParameter(PARAM_METHOD));
        boolean responseOutputStreamOpened = false;

        // The fax path is a mutation with an outbound side effect: it writes the PDF under
        // DOCUMENT_DIR, persists a FaxJob and hands a signed prescription to the fax provider at a
        // caller-chosen number. This servlet answers every HTTP method through service(), and
        // CSRFGuard protects POST only (ProtectedMethods=POST,PUT,DELETE,PATCH), so a GET carrying
        // __method=oscarRxFax would be a token-free, cross-site-triggerable fax of a real patient's
        // prescription to an attacker's number. Refuse anything but POST before any of that runs.
        // The page's own Fax button submits a POST form, so nothing legitimate is turned away.
        // Method tokens are case-sensitive (RFC 9110) and every browser sends "POST"; no case fold.
        if (isFax && !"POST".equals(req.getMethod())) {
            res.setHeader("Allow", "POST");
            res.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Faxing a prescription requires POST");
            return;
        }

        // Defence in depth: LoginFilter answers an anonymous request first, but both paths read the
        // prescription, its signature and the patient, so the renderer refuses on its own before any
        // of that (and before a subclass's input check) should the filter ever be bypassed.
        if (refusesCaller(req, loggedInInfo, res) || refusesRenderInput(req, res)) {
            return;
        }

        PreparedRender render = prepareRender(req, res, loggedInInfo, isFax);
        if (render == null) {
            return;
        }

        try (ByteArrayOutputStream baosPDF = generatePDFDocumentBytesOrReportFaxFailure(
                render, loggedInInfo, isFax, res)) {
            if (baosPDF == null) {
                return;
            }

            if (isFax) {
                submitFax(req, res, loggedInInfo, render.prescription, baosPDF);
            } else {
                res.setHeader("Cache-Control", "no-store");
                res.setDateHeader("Expires", 0);
                res.setContentType("application/pdf");
                res.setHeader("Content-disposition", "inline; filename=filename_.pdf");
                res.setContentLength(baosPDF.size());
                ServletOutputStream sos = res.getOutputStream();
                responseOutputStreamOpened = true;
                baosPDF.writeTo(sos);

                sos.flush();
            }
        } catch (DocumentException dex) {
            if (responseOutputStreamOpened) {
                throw new IOException("PDF response failed after output stream was opened", dex);
            }
            logger.error("PDF generation error in FrmCustomedPDFServlet ({})", dex.getClass().getSimpleName());

            // The PDF was never produced. Do not acknowledge this as a successful print.
            res.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            res.setContentType("text/html");
            PrintWriter writer = res.getWriter();
            writer.println("<html><body>");
            writer.println("<h3>An error occurred generating the PDF.</h3>");
            writer.println("<p>Please try again or contact support if the problem persists.</p>");
            writer.println("</body></html>");
        } catch (java.io.FileNotFoundException dex) {
            if (responseOutputStreamOpened) {
                throw dex;
            }
            // Log the error
            logger.debug("Signature file not found ({})", dex.getClass().getSimpleName());

            res.setContentType("text/html");
            PrintWriter writer = res.getWriter();
            writer.println("<script>alert('Signature not found. Please sign the prescription.');</script>");
        }
    }

    /** The same prescription underlies authorization, signature lookup, rendering and fax audit. */
    private static final class PreparedRender {
        private final Prescription prescription;
        private final HttpServletRequest request;
        private final byte[] signatureImage;

        private PreparedRender(Prescription prescription, HttpServletRequest request, byte[] signatureImage) {
            this.prescription = prescription;
            this.request = request;
            this.signatureImage = signatureImage;
        }
    }

    /** Returns null once the response has been sent. */
    private static final class StaleFaxPreview extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private PreparedRender prepareRender(HttpServletRequest req, HttpServletResponse res, LoggedInInfo loggedInInfo,
                                         boolean isFax) throws IOException {
        try {
            // The prescription named by scriptId is loaded ONCE here and shared by the privilege
            // pre-check, the signature gate and the fax content binding below.
            Prescription prescription = requestedPrescription(req);
            if (refusesPrescription(req, res, loggedInInfo, prescription, isFax)) {
                return null;
            }

            // Half Letter renders a fresh PDF, unlike browser printing of the displayed page.
            // Never put a later signature on the earlier preview, even if it was unsigned.
            if (!isFax && "/carlosrx/createcustomedpdf".equals(req.getServletPath())) {
                // An order can be voided without invalidating the stored signature. Recheck
                // the whole script before placing the signature or QR on a Half Letter PDF.
                var lines = new RxPrescriptionData().getPrescriptionsByScriptNo(
                        prescription.getId(), prescription.getDemographicId());
                if (lines.isEmpty() || lines.stream().anyMatch(RxPrescriptionData.Prescription::isVoidedOrSuperseded)) {
                    res.setStatus(HttpServletResponse.SC_CONFLICT);
                    res.setContentType("text/plain;charset=UTF-8");
                    res.getWriter().println(LocaleUtils.getMessage(req.getLocale(),
                            lines.isEmpty() ? "SearchDrug.js.previewUnavailable" : "carlosrx.print.voidedOrder"));
                    return null;
                }
                Integer signatureId = prescription.getDigitalSignatureId();
                String expected = signatureId == null ? "" : signatureId.toString();
                if (!expected.equals(req.getParameter("previewSignatureId"))
                        || !RxPreviewSnapshot.printReview(prescription, lines).equals(req.getParameter("previewReview"))) {
                    res.setStatus(HttpServletResponse.SC_CONFLICT);
                    res.setContentType("text/plain;charset=UTF-8");
                    res.getWriter().println("Prescription changed. Reopen it before printing.");
                    return null;
                }
            }

            // Resolve the prescriber's signature before touching the document: a fax is an outbound
            // legal copy and must never leave unsigned, whatever the page's Fax button gating said.
            byte[] signatureImage = resolveSignatureImage(req, loggedInInfo, prescription);
            if (isFax && signatureImage == null) {
                res.setContentType("text/html");
                res.getWriter().println(FAX_NOT_SIGNED_REPLY);
                return null;
            }

            // A fax is rendered from the prescription RECORD, never from the request body: the stored
            // signature drawn on it belongs to that record, so the drug lines above it and the signing
            // name must be the record's too (see bindFaxContentToRecord).
            HttpServletRequest pdfRequest = req;
            if (isFax) {
                // CARLOS Rx confirms the signature and notes shown by the parent window, including edits
                // acknowledged after the preview loaded. A different window may have changed
                // them since then. Compare against the very row used for the outgoing PDF.
                if ("/carlosrx/createcustomedpdf".equals(req.getServletPath())
                        && (!RxSourceVersionValidator.commentDigest(prescription.getComments())
                                .equals(req.getParameter("previewCommentHash"))
                        || !String.valueOf(prescription.getDigitalSignatureId()).equals(req.getParameter("previewSignatureId")))) {
                    throw new StaleFaxPreview();
                }
                pdfRequest = bindFaxContentToRecord(req, prescription);
                if (pdfRequest == null) {
                    res.setContentType("text/html");
                    res.getWriter().println("<div id='fax-failure'><h3>Error: the prescription record is incomplete and cannot be faxed.</h3></div>");
                    return null;
                }
            }
            return new PreparedRender(prescription, pdfRequest, signatureImage);
        } catch (StaleFaxPreview stale) {
            res.setStatus(HttpServletResponse.SC_CONFLICT);
            res.setContentType("text/html;charset=UTF-8");
            res.getWriter().println("<div id='fax-failure' data-stale-preview='true'>"
                    + "The prescription changed. Reopen it and review it before faxing.</div>");
            return null;
        } catch (RuntimeException failure) {
            if (!isFax) {
                throw failure;
            }
            // No PDF/file/queue writes have started: unlike a failed persistence response,
            // a record/signature/provider lookup failure is definitely safe to retry.
            res.setContentType("text/html");
            reportFaxFailure(res, res.getWriter(), "Prescription fax record preparation failed", failure);
            return null;
        }
    }

    private boolean refusesPrescription(HttpServletRequest req, HttpServletResponse res, LoggedInInfo loggedInInfo,
                                        Prescription prescription, boolean isFax) throws IOException {
        // Neither PDF is generated for a prescription whose own patient the caller may not read, or
        // that does not exist. Withholding the signature alone left a print rendering the rest of the
        // page and the prescription's QR code. The print answers as for a missing prescription; the
        // fax keeps its single "not signed" reply, which never told the two apart.
        if (!mayReadPrescriptionPatient(prescription, loggedInInfo)) {
            if (isFax) {
                res.setContentType("text/html");
                res.getWriter().println(FAX_NOT_SIGNED_REPLY);
            } else {
                RefusalNotice.send(req, res, HttpServletResponse.SC_NOT_FOUND,
                        "error.refusal.prescriptionUnavailable", "Prescription not found");
            }
            return true;
        }

        // An authorization refusal must be reported as one. resolveSignatureImage withholds the
        // signature for a caller without _rx write on the patient, and reporting that as "not
        // signed" would send a read-only user to sign a script that IS signed (and that they could
        // not sign anyway). Only a caller who may already READ the script gets that specific
        // message. A caller WITHOUT read has already had the "not signed" reply above — the very
        // same answer an id that matches no prescription produces — so the wording cannot be used
        // to tell an existing script from one that does not exist.
        if (isFax && isFaxDeniedByPrivilege(prescription, loggedInInfo)) {
            res.setContentType("text/html");
            res.getWriter().println("<div id='fax-failure'><h3>Error: you do not have permission to fax this prescription.</h3></div>");
            return true;
        }
        return false;
    }

    private void submitFax(HttpServletRequest req, HttpServletResponse res, LoggedInInfo loggedInInfo,
                           Prescription prescription, ByteArrayOutputStream baosPDF) throws IOException {
        res.setContentType("text/html");
        PrintWriter writer = res.getWriter();
        String rawFaxNo = req.getParameter("pharmaFax");
        String pharmaName = req.getParameter("pharmaName");
        String faxNumber = FaxDestination.accountNumber(req.getParameter(PARAM_CLINIC_FAX));
        if (rawFaxNo == null || rawFaxNo.isBlank()) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            writer.println("<div id='fax-failure'><h3>Error: Valid fax number not found!</h3></div>");
            writer.flush();
            return;
        }

        String pdfid = req.getParameter("pdfId");
        // Reject, rather than rewrite, an invalid identifier. A missing identifier used
        // to create prescription_null.pdf and rewriting could make two distinct caller
        // values collide on one already-signed clinical document.
        if (pdfid == null || !pdfid.matches("[a-zA-Z0-9_-]{1,128}")) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            writer.println("<div id='fax-failure'><h3>Error: Unable to generate fax.</h3></div>");
            writer.flush();
            return;
        }
        FaxConfig selectedFaxConfig;
        try {
            selectedFaxConfig = faxConfigDao.getActiveConfigByNumber(faxNumber);
        } catch (RuntimeException failure) {
            reportFaxFailure(res, writer, "Prescription fax account lookup failed", failure);
            return;
        }
        if (selectedFaxConfig == null) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            writer.println("<div id='fax-failure'><h3>Error: the selected fax line is not configured.</h3></div>");
            writer.flush();
            return;
        }

        FaxRecipient recipient = resolveFaxRecipient(req, res, writer, selectedFaxConfig, rawFaxNo, pharmaName);
        if (recipient == null) {
            return;
        }

        String pdfFile = PRESCRIPTION_FILE_PREFIX + pdfid + ".pdf";
        String documentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

        PreparedFaxFiles preparedFiles = prepareValidatedFaxFilesOrReportFailure(documentDir, pdfid, pdfFile, recipient.number(),
                baosPDF, res, writer);
        if (preparedFiles == null) {
            return;
        }

        persistFax(res, writer, loggedInInfo, prescription, preparedFiles, recipient, pdfFile);
    }

    private record FaxRecipient(String name, String number, FaxConfig account) {
    }

    private FaxRecipient resolveFaxRecipient(HttpServletRequest req, HttpServletResponse res, PrintWriter writer,
                                              FaxConfig selectedFaxConfig, String rawFaxNo, String pharmaName) {
        try {
            String pharmacyId = req.getParameter("faxPharmacyId");
            PhoneNumber destination;
            if (pharmacyId == null) {
                // Older open previews have no verified pharmacy id.
                destination = FaxDestination.readTyped(rawFaxNo);
            } else {
                PharmacyInfo selected = lookupPharmacy(pharmacyId, rawFaxNo, res, writer);
                if (selected == null) {
                    return null;
                }
                destination = selected.faxAsNumber();
                pharmaName = selected.getName();
            }
            String faxNo = FaxDestination.forQueue(destination, selectedFaxConfig.getProviderType());
            return new FaxRecipient(pharmaName, faxNo, selectedFaxConfig);
        } catch (io.github.carlos_emr.carlos.fax.provider.FaxProviderException | io.github.carlos_emr.carlos.fax.provider.FaxNumberRefusedException _) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            writer.println("<div id='fax-failure'><h3>Error: Valid fax number not found!</h3></div>");
            writer.flush();
            return null;
        }
    }

    private PharmacyInfo lookupPharmacy(String pharmacyId, String rawFaxNo, HttpServletResponse res, PrintWriter writer) {
        PharmacyInfo selected;
        try {
            selected = new RxPharmacyData().getPharmacy(pharmacyId);
        } catch (RuntimeException failure) {
            reportFaxFailure(res, writer, "Prescription pharmacy lookup failed", failure);
            return null;
        }
        if (selected == null || !java.util.Objects.equals(selected.getFax(), rawFaxNo)) {
            res.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            writer.println("<div id='fax-failure'><h3>Error: Pharmacy fax changed. Reload the preview.</h3></div>");
            writer.flush();
            return null;
        }
        return selected;
    }

    // FindSecBugs XSS_SERVLET: writes fixed status HTML with all dynamic recipient fields encoded via SafeEncode
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "Writes fixed status HTML; recipient name and number are HTML-encoded with SafeEncode")
    private void persistFax(HttpServletResponse res, PrintWriter writer, LoggedInInfo loggedInInfo,
                            Prescription prescription, PreparedFaxFiles preparedFiles, FaxRecipient recipient, String pdfFile) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        boolean persistenceAttempted = false;
        FaxJob faxJob;
        try {
            faxJob = buildFaxJob(preparedFiles, recipient, pdfFile, providerNo, prescription);

            // A commit acknowledgement can be lost after the job becomes visible.
            // Once persistence starts, an exception does not prove rollback: retain
            // the files and report uncertainty rather than inviting a duplicate fax.
            persistenceAttempted = true;
            faxManager.persistAndLogFaxJob(loggedInInfo, faxJob, TransactionType.RX, prescription.getId());
        } catch (IOException | RuntimeException e) {
            if (persistenceAttempted) {
                reportFaxUncertain(res, writer, e);
            } else {
                preparedFiles.cleanupAfterFailure(e);
                reportFaxFailure(res, writer, "Prescription fax preparation failed", e);
            }
            return;
        }

        // The fax is committed and queueable now. A secondary legacy audit failure must
        // not turn the response into a failure (which would invite a duplicate retry),
        // and its document must not be removed out from under FaxSender. The
        // transaction above already wrote the correlated FaxClientLog audit row.
        try {
            LogAction.addLog(providerNo, LogConst.SENT, LogConst.CON_FAX, "PRESCRIPTION " + pdfFile);
        } catch (RuntimeException e) {
            logger.error("Prescription fax was queued, but the legacy SENT audit entry failed ({})",
                    e.getClass().getSimpleName());
        }
        writer.println("<div id='fax-success' data-queued-at='" + faxJob.getStamp().toInstant() + "' style='color:green;'><h3>Fax successfully generated</h3><p>" + SafeEncode.forHtml(recipient.name()) + " (" + SafeEncode.forHtml(recipient.number()) + ")</p><br><p>This window will close after follow-up processing completes.</p></div>"); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- recipient name and number are HTML-encoded with SafeEncode on this line
        writer.flush();
    }

    private static FaxJob buildFaxJob(PreparedFaxFiles preparedFiles, FaxRecipient recipient, String pdfFile,
                                      String providerNo, Prescription prescription) throws IOException {
        int numPages;
        try (PdfReader pdfReader = new PdfReader(preparedFiles.getDocumentPdf().toString())) {
            numPages = pdfReader.getNumberOfPages();
        }

        FaxJob faxJob = new FaxJob();
        faxJob.setDestination(recipient.number());
        faxJob.setFax_line(recipient.account().getFaxNumber());
        faxJob.setFile_name(pdfFile);
        faxJob.setUser(recipient.account().getFaxUser());
        faxJob.setRecipient(recipient.name());
        faxJob.setNumPages(numPages);
        faxJob.setStamp(Date.from(Instant.now()));
        faxJob.setStatus(FaxJob.STATUS.WAITING);
        faxJob.setOscarUser(providerNo);
        faxJob.setDemographicNo(prescription.getDemographicId());
        faxJob.setSenderEmail(recipient.account().getSenderEmail());
        faxJob.setDirection(Direction.OUT);
        return faxJob;
    }

    private ByteArrayOutputStream generatePDFDocumentBytesOrReportFaxFailure(PreparedRender render,
            LoggedInInfo loggedInInfo, boolean isFax, HttpServletResponse response)
            throws DocumentException, IOException {
        try {
            boolean printQr = PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider(
                    loggedInInfo.getLoggedInProviderNo());
            // The browser posts the displayed notes with form line endings. A second window
            // may have saved a different version since this preview was opened.
            // A stale signed copy is unsafe even when no QR was requested.
            if (!isFax && "/carlosrx/createcustomedpdf".equals(render.request.getServletPath())
                    && !normalizedNotes(render.prescription.getComments())
                            .equals(normalizedNotes(render.request.getParameter("additNotes")))) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.setContentType("text/plain;charset=UTF-8");
                response.getWriter().println("Prescription notes changed. Review the saved notes before printing.");
                return null;
            }
            return generatePDFDocumentBytes(render, loggedInInfo, printQr);
        } catch (IOException | RuntimeException failure) {
            // org.openpdf.text.DocumentException in OpenPDF 3 is a RuntimeException,
            // so this includes it (unlike the separate legacy com.lowagie API).
            if (!isFax) {
                throw failure;
            }
            // This boundary is strictly before file preparation and persistence. Rendering
            // failures are safe to retry, unlike a lost acknowledgement of the queue commit.
            response.setContentType("text/html");
            reportFaxFailure(response, response.getWriter(), "Prescription fax PDF generation failed", failure);
            return null;
        }
    }

    private PreparedFaxFiles prepareValidatedFaxFilesOrReportFailure(String documentDir, String pdfid, String pdfFile,
            String faxNo, ByteArrayOutputStream baosPDF, HttpServletResponse res, PrintWriter writer) {
        // A missing file does not mean its name is unowned: an older WAITING job
        // may still reference it after partial cleanup. Never republish new clinical
        // content under that job's filename, even if every artifact is missing.
        try {
            if (!faxJobDao.findByFileName(pdfFile).isEmpty()) {
                reportFaxUncertain(res, writer, new IllegalStateException("Fax artifact name is already owned by a job"));
                return null;
            }
        } catch (RuntimeException e) {
            reportFaxUncertain(res, writer, e);
            return null;
        }
        try {
            return prepareValidatedFaxFiles(documentDir, pdfid, pdfFile, faxNo, baosPDF);
        } catch (FileAlreadyExistsException e) {
            // A replay can collide with artifacts from an already queued job. Reject
            // without overwriting them, but never claim that another send is safe.
            reportFaxUncertain(res, writer, e);
            return null;
        } catch (IOException | RuntimeException e) {
            reportFaxFailure(res, writer, "Prescription fax file preparation failed", e);
            return null;
        }
    }

    private PreparedFaxFiles prepareValidatedFaxFiles(String documentDir, String pdfid, String pdfFile, String faxNo,
            ByteArrayOutputStream baosPDF) throws IOException {
        // Resolve and validate EVERY target before the first write. A bad spool directory must not
        // leave a valid-looking orphan in DOCUMENT_DIR that rejects a retry of the same attempt id.
        File baseDirFile = PathValidationUtils.resolveConfiguredDirectory(documentDir, "DOCUMENT_DIR");
        File validatedPdfFile = PathValidationUtils.validatePath(pdfFile, baseDirFile);
        Path filepath = validatedPdfFile.toPath();

        String tempPath = CarlosProperties.getInstance().getProperty("fax_file_location", System.getProperty("java.io.tmpdir"));
        File tempDirFile = PathValidationUtils.resolveConfiguredDirectory(tempPath, "fax_file_location");
        File validatedTempPdf = PathValidationUtils.validatePath(PRESCRIPTION_FILE_PREFIX + pdfid + ".pdf", tempDirFile);
        Path tempPdf = validatedTempPdf.toPath();
        File validatedTxtFile = PathValidationUtils.validatePath(PRESCRIPTION_FILE_PREFIX + pdfid + ".txt", tempDirFile);
        Path trackingFile = validatedTxtFile.toPath();

        List<Path> createdFiles = new ArrayList<>(3);
        try {
            // Claim the spool names first. Publishing DOCUMENT_DIR before a later
            // collision would briefly expose new content to an older queue entry.
            // CREATE_NEW retains exclusive ownership for concurrent submissions,
            // including when spool and document directories are the same target.
            if (!sameFileTarget(filepath, tempPdf)) {
                writeNewPdfFile(tempPdf, baosPDF, createdFiles);
            }
            writeFaxTrackingFile(trackingFile, faxNo, createdFiles);
            writeNewPdfFile(filepath, baosPDF, createdFiles);
            return new PreparedFaxFiles(filepath, createdFiles);
        } catch (IOException | RuntimeException e) {
            cleanupCreatedFiles(createdFiles, e);
            throw e;
        }
    }

    private boolean sameFileTarget(Path first, Path second) throws IOException {
        if (first.toAbsolutePath().normalize().equals(second.toAbsolutePath().normalize())) {
            return true;
        }
        return first.getFileName().equals(second.getFileName())
                && Files.isSameFile(first.getParent(), second.getParent());
    }

    private void writeNewPdfFile(Path filepath, ByteArrayOutputStream baosPDF, List<Path> createdFiles)
            throws IOException {
        try (OutputStream fileOut = Files.newOutputStream(filepath,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            createdFiles.add(filepath);
            baosPDF.writeTo(fileOut); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- PDF bytes written to file, not HTTP response
        }
    }

    private void writeFaxTrackingFile(Path trackingFile, String faxNo, List<Path> createdFiles) throws IOException {
        try (BufferedWriter out = Files.newBufferedWriter(trackingFile, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            createdFiles.add(trackingFile);
            if (faxNo != null) {
                out.write(faxNo);
            }
        }
    }

    private void reportFaxUncertain(HttpServletResponse res, PrintWriter writer, Exception failure) {
        logger.error("Prescription fax outcome is uncertain; preserving existing fax artifacts ({})", failure.getClass().getSimpleName());
        res.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        writer.println("<div id='fax-uncertain'><h3>The fax result could not be confirmed.</h3>"
                + "<p>The job may already be queued. Check the fax outbox before sending again.</p></div>");
        writer.flush();
    }

    private void reportFaxFailure(HttpServletResponse res, PrintWriter writer, String stage, Exception failure) {
        logger.warn("{}: type={}", stage, failure.getClass().getSimpleName());
        res.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        writer.println("<div id='fax-failure'><h3>Error: Unable to generate fax.</h3><p>Please try again or contact support if the problem persists.</p></div>");
        writer.flush();
    }

    private static void cleanupCreatedFiles(List<Path> createdFiles, Throwable originalFailure) {
        ListIterator<Path> iterator = createdFiles.listIterator(createdFiles.size());
        while (iterator.hasPrevious()) {
            Path createdFile = iterator.previous();
            try {
                Files.deleteIfExists(createdFile);
            } catch (IOException | RuntimeException cleanupFailure) {
                originalFailure.addSuppressed(cleanupFailure);
                logger.warn("Unable to clean up failed prescription fax artifact ({})",
                        cleanupFailure.getClass().getSimpleName());
            }
        }
    }

    private static final class PreparedFaxFiles {
        private final Path documentPdf;
        private final List<Path> createdFiles;

        private PreparedFaxFiles(Path documentPdf, List<Path> createdFiles) {
            this.documentPdf = documentPdf;
            this.createdFiles = List.copyOf(createdFiles);
        }

        private Path getDocumentPdf() {
            return documentPdf;
        }

        private void cleanupAfterFailure(Throwable failure) {
            cleanupCreatedFiles(createdFiles, failure);
        }
    }


    private record ClinicHeader(String name, String tel, String fax) {
    }

    private record PatientHeader(String name, String dob, String phone, String address, String cityPostal,
                                 String hin, String chartNo) {
    }

    private record PrescriptionHeader(String doctorName, String practitionerNo, String date, PdfPTable signatureFooter) {
    }

    /** Measure the signer and optional reprint attribution together, keeping their identities separate. */
    private static PdfPTable signatureFooter(HttpServletRequest request, LoggedInInfo caller, Locale locale,
                                             BaseFont font, String prescriber) {
        // The frame ends at x=285. Leave x=254..280 for the page number on every sheet.
        PdfPTable footer = new PdfPTable(1);
        footer.setTotalWidth(236f);
        PdfPCell nameCell = new PdfPCell(PdfFonts.phrase(nz(prescriber), new Font(font, 10)));
        nameCell.setBorder(Rectangle.NO_BORDER);
        nameCell.setPadding(0);
        nameCell.setPaddingLeft(72f); // Start under the signature line at x=90.
        nameCell.setPaddingBottom(3f);
        nameCell.setLeading(12f, 0);
        footer.addCell(nameCell);
        if (!"true".equals(request.getParameter(PARAM_RX_REPRINT))) return footer;
        String name = RxReprintWorkspace.reprintedBy(caller);
        String date = request.getParameter(PARAM_ORIGINAL_PRINT_DATE);
        String count = request.getParameter(PARAM_PRINT_COUNT);
        if (name.isEmpty() || date == null || count == null) {
            throw new DocumentException("Incomplete prescription reprint details");
        }
        if (date.isEmpty()) date = LocaleUtils.getMessage(locale, "WriteScript.msgUnknown");
        String text = LocaleUtils.getMessage(locale, "RxPreview.msgReprintBy") + " " + name
                + "; " + LocaleUtils.getMessage(locale, "RxPreview.msgOrigPrinted") + ": " + date
                + "; " + LocaleUtils.getMessage(locale, "RxPreview.msgTimesPrinted") + ": " + count;
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(text, new Font(font, 6)));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(0);
        cell.setLeading(7f, 0);
        footer.addCell(cell);
        return footer;
    }

    /**
     * OpenPDF page event handler that renders the prescription page layout on each page end.
     *
     * <p>Draws the complete prescription frame including:
     * <ul>
     *   <li>Rx logo and prescriber information header</li>
     *   <li>Pharmacy attention block (when a pharmacy is selected)</li>
     *   <li>Patient demographics (name, DOB, address, HIN, chart number)</li>
     *   <li>Black border around the prescription area</li>
     *   <li>Signature line with optional signature image overlay</li>
     *   <li>Reprint information and page numbers</li>
     *   <li>Fax confidentiality disclaimer</li>
     * </ul>
     *
     * <p>All coordinates use the OpenPDF coordinate system where (0,0) is the
     * bottom-left corner of the page, measured in points (1/72 inch).
     */
    class EndPage extends PdfPageEventHelper {

        private String clinicName;
        private String clinicTel;
        private String clinicFax;
        private String patientPhone;
        private String patientCityPostal;
        private String patientAddress;
        private String patientName;
        private String patientDOB;
        private String patientHIN;
        private String patientChartNo;
        private String pracNo;
        private String sigDoctorName;
        private String rxDate;
        private PdfPTable signatureFooter;
        private PdfPTable prescriberHeading;
        private float patientTop = PATIENT_HEADER_TOP_OFFSET;
        private byte[] signatureImage;
        private final PdfPTable disclaimer = new PdfPTable(1);
        private Paragraph overflowDisclaimer;
        private PdfPTable flowingPharmacy;
        private int pharmacyEndPage;
        private float pharmacyBottom;

        private void addPharmacy(Document document, PdfWriter writer) throws DocumentException {
            if (flowingPharmacy == null) return;
            document.add(flowingPharmacy);
            pharmacyEndPage = writer.getPageNumber();
            pharmacyBottom = writer.getVerticalPosition(true);
        }
        Locale locale = null;

        private PharmacyInfo pharmacyInfo;

        public EndPage() {
        }

        /**
         * Constructs an EndPage event handler with prescription layout data including
         * clinic info, patient demographics, prescriber signature, and pharmacy details.
         */
        private EndPage(ClinicHeader clinic, PatientHeader patient, PrescriptionHeader prescription,
                        byte[] signatureImage, Locale locale, String pharmacyInfo) {
            this.clinicName = nz(clinic.name());
            this.clinicTel = nz(clinic.tel());
            this.clinicFax = nz(clinic.fax());
            this.patientPhone = nz(patient.phone());
            this.patientCityPostal = nz(patient.cityPostal());
            this.patientAddress = nz(patient.address());
            this.patientName = patient.name();
            this.patientDOB = patient.dob();
            this.sigDoctorName = nz(prescription.doctorName());
            this.rxDate = prescription.date();
            this.signatureFooter = prescription.signatureFooter();
            this.signatureImage = signatureImage;
            this.patientHIN = nz(patient.hin());
            this.patientChartNo = nz(patient.chartNo());
            this.pracNo = nz(prescription.practitionerNo());
            this.locale = locale;

            if (pharmacyInfo != null && !pharmacyInfo.isEmpty()) {
                RxPharmacyData pharmacyData = new RxPharmacyData();
                this.pharmacyInfo = pharmacyData.getPharmacy(pharmacyInfo);
            }
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            renderPage(writer, document);
        }

        private String geti18nTagValue(Locale locale, String tag) {
            return LocaleUtils.getMessage(locale, tag);
        }

        /** Build a wrapping pharmacy block, reserving its height above the drugs on narrow paper. */
        private PdfPTable createPharmacyTable(Rectangle page) throws DocumentException, IOException {
            BaseFont bf = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            List<String> pharmacy = new ArrayList<>();
            pharmacy.add("ATTENTION:");
            pharmacy.add(pharmacyInfo.getName());
            pharmacy.add(pharmacyInfo.getAddress());
            pharmacy.add(java.util.stream.Stream.of(pharmacyInfo.getCity(), pharmacyInfo.getProvince(), pharmacyInfo.getPostalCode())
                    .filter(java.util.Objects::nonNull).map(String::trim).filter(value -> !value.isEmpty())
                    .collect(java.util.stream.Collectors.joining(", ")));
            // Both numbers, under the same localized label as the clinic's phone, and only
            // when one is on file: the bare getPhone1() line dropped phone2 and wrote a null
            // item for a pharmacy without phone1 (issue #3974).
            String pharmacyPhone = RxPharmacyData.composePharmacyPhone(pharmacyInfo);
            if (!pharmacyPhone.isEmpty()) {
                pharmacy.add(geti18nTagValue(locale, TELEPHONE_LABEL) + ": " + pharmacyPhone);
            }
            pharmacy.add(pharmacyInfo.getFax());
            PdfPTable pharmacyTable = new PdfPTable(1);
            // Narrow paper uses a 15pt left origin; keep the same margin on the right.
            pharmacyTable.setTotalWidth(page.getWidth() < 400f ? Math.min(272f, page.getWidth() - 30f) : page.getWidth() - 313f);
            for (String pharmacyItem : pharmacy) {
                // Omit absent fields so they neither reserve space nor print as "null".
                if (pharmacyItem != null && !pharmacyItem.isBlank()) {
                    PdfPCell pharmacyCell = new PdfPCell(PdfFonts.phrase(pharmacyItem, new Font(bf, 10)));
                    pharmacyCell.setBorder(0);
                    pharmacyCell.setPadding(0);
                    pharmacyCell.setLeading(11f, 0);
                    pharmacyTable.addCell(pharmacyCell);
                }
            }
            return pharmacyTable;
        }

        /**
         * Builds the patient heading (Rx date, name, DOB, address, phone, HIN, chart number)
         * at its rendered 272-point width, so its height can be measured before it is drawn.
         */
        private PdfPTable createPatientHeadingTable() throws DocumentException, IOException {
            BaseFont bf = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            BaseFont bfBold = PdfFonts.createFont(BaseFont.HELVETICA_BOLD, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            String newline = System.getProperty(LINE_SEPARATOR_PROPERTY);
            boolean showPatientDOB = this.patientDOB != null && !this.patientDOB.isEmpty();

            PdfPTable patientHeadingTable = new PdfPTable(1);

            // Rx date at top right, over the patient heading.
            PdfPCell dateCell = new PdfPCell(PdfFonts.phrase(this.rxDate, new Font(bfBold, 10)));
            dateCell.setBorder(0);
            dateCell.setHorizontalAlignment(PdfContentByte.ALIGN_RIGHT);
            patientHeadingTable.addCell(dateCell);

            StringBuilder patientHeading = new StringBuilder(this.patientName);
            if (showPatientDOB) {
                patientHeading.append(newline).append(geti18nTagValue(locale, "RxPreview.msgDOB")).append(": ").append(this.patientDOB);
            }
            patientHeading.append(newline).append(this.patientAddress).append(newline).append(this.patientCityPostal).append(newline).append(this.patientPhone);

            // Preserve the legacy trim test, including its treatment of control characters.
            String trimmedHin = nz(patientHIN).trim();
            if (!trimmedHin.isEmpty()) {
                patientHeading.append(newline).append(geti18nTagValue(locale, "io.github.carlos_emr.carlos.rx.hin")).append(" ").append(patientHIN);
            }

            if (patientChartNo != null && !patientChartNo.isEmpty()) {
                String chartNoTitle = geti18nTagValue(locale, "io.github.carlos_emr.carlos.rx.chartNo");
                patientHeading.append(newline).append(chartNoTitle).append(patientChartNo);
            }

            patientHeadingTable.addCell(PdfFonts.phrase(patientHeading.toString(), new Font(bf, 10)));
            patientHeadingTable.setTotalWidth(272f);
            return patientHeadingTable;
        }

        /**
         * Distance from the page top to the narrow-page pharmacy block. The block keeps its
         * historical position unless the measured patient heading reaches further down.
         */
        private float narrowPharmacyTopOffset() throws DocumentException, IOException {
            float patientBottom = patientTop + createPatientHeadingTable().getTotalHeight();
            return Math.max(NARROW_PHARMACY_TOP_OFFSET, patientBottom + NARROW_PHARMACY_GAP);
        }

        /**
         * Top margin for the prescription body. It keeps the fixed default unless the measured patient
         * heading reaches further down. On A6 and half-letter the pharmacy sits below the patient
         * heading, so there the body starts beneath the pharmacy block's measured bottom.
         */
        private float bodyTopMargin(Rectangle page, BaseFont bf) throws DocumentException, IOException {
            // The same long name can also push the clinic details into the patient heading.
            prescriberHeading = createPrescriberHeadingTable(bf, System.lineSeparator());
            patientTop = Math.max(PATIENT_HEADER_TOP_OFFSET, 13f + prescriberHeading.getTotalHeight() + NARROW_PHARMACY_GAP);
            if (pharmacyInfo == null || page.getWidth() >= 400f) {
                float patientBottom = patientTop + createPatientHeadingTable().getTotalHeight();
                return Math.max(DEFAULT_BODY_TOP_MARGIN, patientBottom + NARROW_PHARMACY_GAP);
            }
            float pharmacyTop = narrowPharmacyTopOffset();
            PdfPTable pharmacy = createPharmacyTable(page);
            float clearance = DEFAULT_BODY_TOP_MARGIN - NARROW_PHARMACY_TOP_OFFSET;
            float margin = pharmacyTop + pharmacy.getTotalHeight() + clearance;
            if (page.getHeight() - margin - fixedFooterHeight() < MIN_BODY_HEIGHT) {
                // A repeated pharmacy block can leave too little room for even one QR
                // code on A6. Flow it once before the drugs, retaining patient details
                // and the signature on every continuation page.
                pharmacy.setWidthPercentage(100f);
                pharmacy.setSpacingAfter(clearance);
                flowingPharmacy = pharmacy;
                return pharmacyTop;
            }
            return margin;
        }

        private float signatureLineOffset() {
            // Leave space above and below the image. Unsigned copies keep their writing space.
            return signatureImage == null ? 30f : SIGNATURE_HEIGHT + 8f;
        }

        private float belowSignatureLine() {
            return Math.max(BELOW_SIGNATURE_LINE, signatureFooter.getTotalHeight() + 4f);
        }

        private float fixedFooterHeight() {
            return signatureLineOffset() + belowSignatureLine() + BOTTOM_CLEARANCE;
        }

        /** Reserve the signature and footer on every page, including pages ending with a QR code. */
        private float prepareFooter(Rectangle page, BaseFont bf, float topMargin) {
            String text = CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "");
            disclaimer.setTotalWidth(page.getWidth() - 25f);
            if (!text.isBlank()) {
                PdfPCell cell = new PdfPCell(PdfFonts.phrase(text, new Font(bf, 9)));
                cell.setBorder(Rectangle.NO_BORDER);
                cell.setHorizontalAlignment(Element.ALIGN_CENTER);
                cell.setLeading(10f, 0);
                cell.setPaddingTop(4f);
                disclaimer.addCell(cell);
            }
            float fixedHeight = fixedFooterHeight();
            // Never print a clipped prescription when the repeated blocks exhaust the sheet.
            if (page.getHeight() - topMargin - fixedHeight < MIN_TEXT_HEIGHT) {
                throw new DocumentException("Prescription headings and signature exceed the available page height");
            }
            // Keep room for medication lines and a legible QR code on narrow paper.
            // A long disclaimer flows after the prescription instead of consuming every page.
            if (disclaimer.getTotalHeight() > 0 && page.getHeight() - topMargin - fixedHeight - disclaimer.getTotalHeight() < MIN_BODY_HEIGHT) {
                disclaimer.deleteBodyRows();
                overflowDisclaimer = new Paragraph(PdfFonts.phrase(text, new Font(bf, 9)));
                overflowDisclaimer.setAlignment(Element.ALIGN_CENTER);
                overflowDisclaimer.setSpacingBefore(4f);
                return fixedHeight;
            }
            return fixedHeight + disclaimer.getTotalHeight();
        }

        private PdfPTable createPrescriberHeadingTable(BaseFont bf, String newline) {
            PdfPTable prescriberHeadingTable = new PdfPTable(1);
            prescriberHeadingTable.setTotalWidth(180f);
            StringBuilder prescriberHeading = new StringBuilder();
            prescriberHeading.append(this.sigDoctorName);
            if (pracNo != null && !pracNo.isEmpty()) {
                prescriberHeading.append(newline).append("College ID: ").append(this.pracNo);
            }
            prescriberHeading.append(newline);
            prescriberHeading.append(newline).append(clinicName);
            if (this.clinicTel != null && !this.clinicTel.isEmpty()) {
                prescriberHeading.append(newline).append(geti18nTagValue(locale, TELEPHONE_LABEL)).append(": ").append(this.clinicTel);
            }
            if (this.clinicFax != null && !this.clinicFax.isEmpty()) {
                prescriberHeading.append(newline).append(geti18nTagValue(locale, "RxPreview.msgFax")).append(": ").append(this.clinicFax);
            }
            PdfPCell cell = new PdfPCell(PdfFonts.phrase(prescriberHeading.toString(), new Font(bf, 10)));
            cell.setBorder(0);
            prescriberHeadingTable.addCell(cell);
            return prescriberHeadingTable;
        }

        /**
         * Renders the prescription page frame: prescriber info, patient demographics,
         * border lines, signature block, and fax disclaimer. Draws all content using
         * PdfContentByte direct positioning in PDF points from bottom-left origin.
         */
        public void renderPage(PdfWriter writer, Document document) {
            Rectangle page = document.getPageSize();
            float height = page.getHeight();
            PdfContentByte cb = writer.getDirectContent();
            try {
                BaseFont bf = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);

                /*
                 *  Create the special CARLOS Rx logo at the top
                 *  left side of the prescription
                 */
                PdfFonts.showTextAligned(cb, PdfContentByte.ALIGN_LEFT, "c a r l o s", new Font(bf, 12), 21, height - 60, 90);
                // draw R
                PdfFonts.showTextAligned(cb, PdfContentByte.ALIGN_LEFT, "P", new Font(bf, 50), 24, height - 53, 0);
                // draw X
                PdfFonts.showTextAligned(cb, PdfContentByte.ALIGN_LEFT, "X", new Font(bf, 43), 38, height - 69, 0);

                /*
                 * put the Pharmacy info at the top offset next to the prescribers name
                 */
                if (this.pharmacyInfo != null && flowingPharmacy == null) {
                    PdfPTable pharmacyTable = createPharmacyTable(page);
                    if (page.getWidth() < 400f) {
                        pharmacyTable.writeSelectedRows(0, -1, 15, height - narrowPharmacyTopOffset(), cb);
                    } else {
                        pharmacyTable.writeSelectedRows(0, -1, 300, height - 16f, cb);
                    }
                }

                prescriberHeading.writeSelectedRows(0, -1, 80f, height - 13f, cb);

                PdfPTable patientHeadingTable = createPatientHeadingTable();
                patientHeadingTable.writeSelectedRows(0, -1, 13f, height - patientTop, cb);
                patientHeadingTable.setSpacingAfter(10f);

                // Keep-together can move the first medication to the next sheet.
                // A pharmacy address alone must never receive a prescriber signature.
                if (flowingPharmacy != null && (pharmacyEndPage == 0
                        || (writer.getPageNumber() == pharmacyEndPage && writer.getVerticalPosition(true) >= pharmacyBottom))) {
                    disclaimer.writeSelectedRows(0, -1, 13f, disclaimer.getTotalHeight() + BOTTOM_CLEARANCE, cb);
                    return;
                }

                // While splitting a flowing paragraph OpenPDF reports the previous baseline.
                // Use the reserved margin for overflow pages so the final line stays clear.
                float signatureLine = (overflowDisclaimer == null ? writer.getVerticalPosition(true) : document.bottom())
                        - signatureLineOffset();
                float frameBottom = signatureLine - belowSignatureLine();
                cb.setRGBColorStrokeF(0f, 0f, 0f);
                cb.setLineWidth(0.5f);
                cb.rectangle(13f, frameBottom, 272f, height - 15f - frameBottom);
                cb.moveTo(75f, signatureLine);
                cb.lineTo(280f, signatureLine);
                cb.stroke();

                PdfFonts.showTextAligned(cb, PdfContentByte.ALIGN_LEFT, geti18nTagValue(locale, "RxPreview.msgSignature"),
                        new Font(bf, 10), 20f, signatureLine, 0);
                if (signatureImage != null) {
                    cb.addImage(Image.getInstance(signatureImage), 185f, 0, 0, SIGNATURE_HEIGHT, 75f, signatureLine + 2f);
                }
                signatureFooter.writeSelectedRows(0, -1, 18f, signatureLine, cb);
                PdfFonts.showTextAligned(cb, PdfContentByte.ALIGN_RIGHT, String.valueOf(writer.getPageNumber()),
                        new Font(bf, 10), 280, frameBottom + 3f, 0);
                disclaimer.writeSelectedRows(0, -1, 13f, disclaimer.getTotalHeight() + BOTTOM_CLEARANCE, cb);
            } catch (Exception e) {
                // Never release a partially drawn prescription as a completed print or fax.
                throw new DocumentException(e);
            }
        }
    }

    /**
     * Parses a satellite clinic address from an HTML-formatted string.
     *
     * <p>Expects a format with bold name followed by {@code <br>}-delimited address lines
     * containing clinic name (3 lines), telephone, and fax.
     *
     * @param s String the HTML-formatted satellite clinic address
     * @return HashMap containing "clinicName", "clinicTel", and "clinicFax" entries
     */
    static HashMap<String, String> parseSCAddress(String s) {
        HashMap<String, String> hm = new HashMap<String, String>();
        String[] ar = s.split("</b>", 2);
        String[] ar2 = ar[1].split("<br>", -1);
        ArrayList<String> lst = new ArrayList<String>(Arrays.asList(ar2));
        lst.remove(0);
        // Values may literally contain <br>, </b> or entity text. Split only the
        // composed structure, then decode each field exactly once for plain PDF text.
        lst.replaceAll(org.apache.commons.text.StringEscapeUtils::unescapeHtml4);
        // The block carries the page's LOCALIZED labels ("Tel", "Tél", "Telefone"...) and the header
        // adds its own localized label when it prints these, so strip whatever label precedes the
        // first colon rather than the English ones only -- the French page used to fax "Tél: Tél: ...".
        String tel = lst.get(3).replaceFirst("^[^:]*:\\s*", "");
        String fax = lst.get(4).replaceFirst("^[^:]*:\\s*", "");
        String clinicName = lst.get(0) + "\n" + lst.get(1) + "\n" + lst.get(2);
        logger.debug("Prescription PDF clinic header details loaded");
        hm.put(PARAM_CLINIC_NAME, clinicName);
        hm.put("clinicTel", tel);
        hm.put(PARAM_CLINIC_FAX, fax);

        return hm;

    }

    /**
     * Binds an outbound fax to the prescription RECORD named by {@code scriptId}. The drug lines
     * are regenerated from the script's drugs rows (the same {@code getFullOutLine} text
     * Preview2.jsp built the request from) and the signing name from the script's prescriber, so
     * the stored signature the fax is drawn with can only ever appear above that prescriber's own
     * prescription. Every other field (pharmacy, clinic, patient header) is still taken from the
     * request as before. When the request body is exactly a reordering of the record, its order is
     * kept so an honest fax is what the prescriber previewed; anything else is replaced by the
     * record and logged, because {@code scriptId} and the body are independent request parameters
     * and a caller with {@code _rx} write on the patient could otherwise fax arbitrary text under
     * another prescriber's stored signature.
     *
     * @return the request to render the fax from, or {@code null} when the record has no drugs
     *         (nothing legitimate to fax) or cannot be loaded
     */
    HttpServletRequest bindFaxContentToRecord(HttpServletRequest req) {
        return bindFaxContentToRecord(req, requestedPrescription(req), false);
    }

    /** As {@link #bindFaxContentToRecord(HttpServletRequest)} with the prescription already loaded. */
    HttpServletRequest bindFaxContentToRecord(HttpServletRequest req, Prescription prescription) {
        return bindFaxContentToRecord(req, prescription, true);
    }

    private HttpServletRequest bindFaxContentToRecord(HttpServletRequest req, Prescription prescription,
            boolean requirePatientIdentity) {
        if (prescription == null || prescription.getDemographicId() == null) {
            return null;
        }
        // The row was loaded by this very id (requestedPrescription), so it is the script number.
        int scriptNo = parsePositiveInt(req.getParameter(PARAM_SCRIPT_ID));
        String newline = System.getProperty(LINE_SEPARATOR_PROPERTY);
        List<String> recordLines = new ArrayList<>();
        List<RxPrescriptionData.Prescription> recordDrugs =
                new RxPrescriptionData().getPrescriptionsByScriptNo(scriptNo, prescription.getDemographicId());
        for (RxPrescriptionData.Prescription drug : recordDrugs) {
            // Voiding an order can leave its text unchanged. Refuse the entire signed
            // prescription instead of silently removing a line from the reviewed fax.
            if (drug.isVoidedOrSuperseded()) throw new StaleFaxPreview();
            String line = recordBlock(drug, newline);
            if (line == null || line.isBlank()) {
                logger.warn("Refusing to fax prescription with an incomplete drug line");
                return null;
            }
            recordLines.add(line);
        }
        if (recordLines.isEmpty()) {
            logger.warn("Refusing to fax prescription: its record has no drug lines");
            return null;
        }

        List<String> ordered;
        boolean carlosRx = "/carlosrx/createcustomedpdf".equals(req.getServletPath());
        if (carlosRx) {
            // Reuse the rows just loaded for rendering. A concurrent edit may add a copy of
            // an existing drug while the notes and signature on the script stay unchanged.
            if (!RxPreviewSnapshot.printReview(prescription, recordDrugs).equals(req.getParameter("previewReview"))) {
                throw new StaleFaxPreview();
            }
            ordered = reviewedFaxLines(req.getParameterValues("previewMedication"), recordDrugs, recordLines);
        } else {
            ordered = inPreviewOrder(recordLines, splitRxBlocks(req.getParameter("rx"), newline));
        }

        // The notes and prescriber identifiers, like the drug lines, must come from the
        // record. Otherwise a caller could add instructions above someone else's signature.
        Map<String, String> bound = new HashMap<>();
        bound.put("rx", renderFaxBody(ordered, newline));
        bindPrescriberAndNotes(prescription, bound);
        if (!bindPatientIdentity(req, prescription.getDemographicId(), bound) && requirePatientIdentity) {
            return null;
        }
        bindFaxHeaderToRecord(req, prescription, recordDrugs, bound);
        if (carlosRx) requireReviewedReprint(req, bound);
        return new RecordBoundRequest(req, bound);
    }

    /** A second window can replace the reprint for this patient without changing any medication. */
    private static void requireReviewedReprint(HttpServletRequest req, Map<String, String> bound) {
        // Preview2 omits all three fields on a first print. Compare the preview only, never
        // use its values to render the footer in place of the server's print history.
        String reviewed = java.util.Objects.toString(req.getParameter(PARAM_RX_REPRINT), "false");
        // A reprint with no recorded original date still submits an explicit empty field.
        String reviewedDate = req.getParameter(PARAM_ORIGINAL_PRINT_DATE);
        if (!reviewed.equals(bound.get(PARAM_RX_REPRINT))
                || !bound.get(PARAM_ORIGINAL_PRINT_DATE).equals("true".equals(reviewed) ? reviewedDate : nz(reviewedDate))
                || !nz(req.getParameter(PARAM_PRINT_COUNT)).equals(bound.get(PARAM_PRINT_COUNT))) {
            throw new StaleFaxPreview();
        }
    }

    /** Match each displayed outline once, in preview order. Only stored lines go to the PDF. */
    private static List<String> reviewedFaxLines(String[] preview, List<RxPrescriptionData.Prescription> drugs,
                                                 List<String> recordLines) {
        if (preview == null || preview.length != drugs.size()) throw new StaleFaxPreview();
        Map<String, Deque<String>> byOutline = new HashMap<>();
        for (int i = 0; i < drugs.size(); ++i) {
            byOutline.computeIfAbsent(drugs.get(i).getFullOutLine(), key -> new ArrayDeque<>()).add(recordLines.get(i));
        }
        List<String> ordered = new ArrayList<>(preview.length);
        for (String line : preview) {
            Deque<String> matches = byOutline.get(line);
            if (matches == null || matches.isEmpty()) throw new StaleFaxPreview();
            ordered.add(matches.removeFirst());
        }
        return ordered;
    }

    /** Keep the preview order only where the request is an exact reordering of the record. */
    private static List<String> inPreviewOrder(List<String> recordLines, List<String> requestBlocks) {
        List<String> remaining = new ArrayList<>(recordLines);
        List<String> ordered = new ArrayList<>();
        for (String block : requestBlocks) {
            String wanted = normalizeRxBlock(block);
            for (Iterator<String> it = remaining.iterator(); it.hasNext(); ) {
                String candidate = it.next();
                if (normalizeRxBlock(candidate).equals(wanted)) {
                    ordered.add(candidate);
                    it.remove();
                    break;
                }
            }
        }
        if (!remaining.isEmpty() || ordered.size() != requestBlocks.size()) {
            // Anything but an exact reordering of the record is discarded wholesale: the fax is the
            // record in the record's own order, never a partially request-shaped body.
            logger.warn("Fax body did not match its prescription record; faxing the record instead");
            return recordLines;
        }
        return ordered;
    }

    private static String renderFaxBody(List<String> ordered, String newline) {
        StringBuilder body = new StringBuilder();
        for (String line : ordered) {
            // Preserve semicolons in the instructions, including "1 tab PO BID; hold if SBP<100".
            // A blank line separates drugs in splitRenderedRxBlocks.
            body.append(line.replace("\r\n", "\n").replace("\n", newline)).append(newline).append(newline);
        }
        return body.toString();
    }

    private void bindPrescriberAndNotes(Prescription prescription, Map<String, String> bound) {
        String prescriber = prescription.getProviderNo();
        String signingName = "";
        String collegeId = "";
        String billingNo = "";
        if (prescriber != null && !prescriber.isBlank()) {
            ProSignatureData signatureData = new ProSignatureData();
            Provider provider = providerDao.getProvider(prescriber);
            if (signatureData.hasSignature(prescriber)) {
                signingName = signatureData.getSignature(prescriber);
            } else if (provider != null) {
                signingName = (nz(provider.getFirstName()) + " " + nz(provider.getLastName())).trim();
            }
            if (provider != null) {
                collegeId = nz(provider.getPractitionerNo());
                billingNo = nz(provider.getBillingNo());
            }
        }
        bound.put("sigDoctorName", nz(signingName));
        bound.put("additNotes", nz(prescription.getComments()));
        bound.put("pracNo", collegeId);
        bound.put("billingNumber", billingNo);
    }

    /**
     * Binds the remaining printed header of the fax to the record: the prescription date, the clinic
     * block (name, address, telephone) and the reprint annotation.
     *
     * <p>With the drugs, prescriber, patient identity and notes already record-bound, these were the
     * last rendered values still read straight from the request. Each is text on a document that
     * goes out under the prescriber's stored signature: a forged {@code rxDate} back- or post-dates a
     * controlled-substance script, a forged clinic block routes the pharmacy's call-back to a phone
     * the caller chose, and {@code rxReprint}/{@code origPrintDate}/{@code numPrints} print verbatim
     * as "Orig printed: ...; times printed: ..." above the signature. Each has the record source
     * {@code rx/Preview2.jsp} itself renders from, so bind them the same way.</p>
     *
     * <ul>
     *   <li>{@code rxDate}: the latest {@code rx_date} among the script's drugs, in the page's
     *       {@code "MMMM d, yyyy"} format — the same "latest in the stash" rule the preview uses.</li>
     *   <li>Clinic block: the prescriber's clinic as {@code RxProviderData} resolves it (clinic
     *       table, overridden by the prescriber's own rxAddress/rxPhone/faxnumber preferences),
     *       composed as the preview composes its {@code clinicName}; the printed fax is the
     *       clinic's official number, never the outgoing line the request names in
     *       {@code clinicFax} (that value still selects the sending line in {@code service()}). The preview's other branch — a program
     *       address from an {@code infirmaryView_programAddress} attribute — has no remaining
     *       setter in CARLOS, so it is not reproduced here. A satellite clinic ({@code useSC=true})
     *       is honoured only when the posted {@code scAddress}
     *       is one of the blocks the page could have offered this provider
     *       ({@link RxSatelliteClinicAddress#blocksFor}); anything else falls back to the main
     *       clinic and is logged, because {@code parseSCAddress} would otherwise print whatever the
     *       caller sent as the clinic.</li>
     *   <li>Reprint annotation: present only when this session is reprinting this prescription,
     *       with the record's print count and original date when known.</li>
     * </ul>
     */
    private void bindFaxHeaderToRecord(HttpServletRequest req, Prescription prescription,
                                       List<RxPrescriptionData.Prescription> recordDrugs, Map<String, String> bound) {
        Date latest = null;
        for (RxPrescriptionData.Prescription drug : recordDrugs) {
            Date rxDate = drug.getRxDate();
            if (rxDate != null && (latest == null || rxDate.after(latest))) {
                latest = rxDate;
            }
        }
        bound.put("rxDate", latest == null ? "" : RxUtil.DateToString(latest, "MMMM d, yyyy"));

        String prescriber = prescription.getProviderNo();
        HttpSession session = req.getSession(false);
        RxProviderData.Provider clinic = prescriber == null ? null : new RxProviderData().getProvider(prescriber);
        // The preview strips the "(nnnnnn)" clinic-number suffix from the name and joins name,
        // address and "city   postal" with line breaks; RxProviderData has already applied the
        // prescriber's rxAddress/rxPhone preferences to the clinic values.
        String clinicName = clinic == null ? "" : nz(clinic.getClinicName()).replaceAll("\\(\\d{6}\\)", "") + "\n"
                + nz(clinic.getClinicAddress()) + "\n"
                + nz(clinic.getClinicCity()) + "   " + nz(clinic.getClinicPostal());
        bound.put(PARAM_CLINIC_NAME, clinicName);
        bound.put("clinicPhone", clinic == null ? "" : nz(clinic.getClinicPhone()));
        // The header's "Fax:" is the clinic's OFFICIAL fax number -- the clinic row's fax, or the
        // prescriber's own "faxnumber" preference, exactly as RxProviderData resolves it for the
        // preview -- not the outgoing line. The request's clinicFax is the fax_config line the fax
        // is SENT from; service() still reads that from the original request to pick the line, but
        // an outgoing line is only that, and it must not print as the pharmacy's call-back number.
        bound.put(PARAM_CLINIC_FAX, clinic == null ? "" : nz(clinic.getClinicFax()));

        // useSC/scAddress select a satellite clinic block that generatePDFDocumentBytes parses INSTEAD
        // of clinicName/clinicPhone/clinicFax. The flag is ALWAYS rebound, never read: it is true
        // exactly when scAddress is a block this provider's page could have sent, so neither a
        // differently-cased flag nor a made-up block can reach parseSCAddress. Anything else renders
        // the main clinic bound above.
        String offeredBlock = null;
        if (RxSatelliteClinicAddress.clinicPart(req.getParameter(PARAM_SATELLITE_CLINIC_ADDRESS)) != null) {
            String tel = SafeEncode.forHtml(LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(req), TELEPHONE_LABEL));
            String fax = SafeEncode.forHtml(LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(req), "RxPreview.msgFax"));
            // A covering provider may legitimately refax this stored prescription. The callback
            // header still belongs to the persisted prescriber whose name and signature are on the
            // document, never to the covering provider who happened to open the fax dialog.
            offeredBlock = RxSatelliteClinicAddress.offeredBlock(
                    RxSatelliteClinicAddress.blocksFor(prescriber, tel, fax), req.getParameter(PARAM_SATELLITE_CLINIC_ADDRESS));
            if (offeredBlock == null) {
                logger.warn("Fax named a satellite clinic block its prescriber is not offered; using the main clinic header");
            }
        }
        // Render the original encoded OFFERED block, not the request's copy: the parser
        // separates structural delimiters before decoding each field exactly once.
        bound.put("useSC", offeredBlock != null ? "true" : "false");
        bound.put(PARAM_SATELLITE_CLINIC_ADDRESS, offeredBlock != null ? offeredBlock : "");
        bindReprint(session, prescription, recordDrugs, bound);
    }

    private static void bindReprint(HttpSession session, Prescription prescription,
                                    List<RxPrescriptionData.Prescription> recordDrugs, Map<String, String> bound) {
        // Reprint annotation. The preview decides "is this a reprint" from the reprint the
        // reprint action recorded for THIS prescription's patient (per patient, #3908: a reprint
        // open in another patient's window must not annotate this fax), and prints the first
        // drug's stored print date and count.
        RxReprintWorkspace.Entry reprint = RxReprintWorkspace.find(session, prescription.getDemographicId());
        boolean reprinting = reprint != null && reprint.bean().getStashSize() > 0
                && String.valueOf(prescription.getId()).equals(reprint.bean().getStashItem(0).getScript_no());
        RxPrescriptionData.Prescription first = recordDrugs.isEmpty() ? null : recordDrugs.get(0);
        if (reprinting && first != null) {
            bound.put(PARAM_RX_REPRINT, "true");
            bound.put(PARAM_ORIGINAL_PRINT_DATE, java.util.Objects.toString(first.getPrintDate(), ""));
            bound.put(PARAM_PRINT_COUNT, String.valueOf(first.getNumPrints()));
        } else {
            bound.put(PARAM_RX_REPRINT, "false");
            bound.put(PARAM_ORIGINAL_PRINT_DATE, "");
            bound.put(PARAM_PRINT_COUNT, "");
        }
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    /**
     * Binds the patient block of the fax to the prescription's own demographic.
     *
     * <p>The drugs, the signing name and the prescriber's numbers are already taken from the
     * record, and {@link #resolveSignatureImage} has established that the caller holds {@code _rx}
     * write for the prescription's patient and that {@code demographic_no} names that same patient.
     * The identity PRINTED on the page was still whatever the request said: {@code patientName},
     * {@code patientDOB}, {@code patientHIN}, {@code patientAddress}, {@code patientCityPostal} and
     * {@code patientPhone} were read straight from parameters. A stale preview, or a tampered post
     * from a caller who legitimately holds {@code _rx} write on the patient, could therefore send
     * the verified drugs under the prescriber's stored signature while heading the page with a
     * different person's name, date of birth and health number — a correctly signed prescription
     * for the wrong patient. Bind them the same way as everything else.</p>
     *
     * <p>The formats reproduce what {@code rx/Preview2.jsp} posts for a legitimate render, so a
     * bound fax is byte-identical to an untampered one: the city/province/postal line uses the
     * page's own spacing rules, and the phone carries the localized {@code RxPreview.msgTel} label
     * the page prefixes. {@code showPatientDOB} is deliberately NOT bound — it selects whether the
     * clinic prints dates of birth at all, which is a display preference rather than identity, and
     * the value it gates is now the record's either way.</p>
     *
     * <p>{@code patientChartNo} is bound to empty because the Rx preview never populates it: the
     * faxed script has never shown a chart number, so the only thing the parameter could carry is
     * text an attacker chose. Leaving it caller-controlled would reopen the same hole in the one
     * identity slot that has no record source here.</p>
     */
    private boolean bindPatientIdentity(HttpServletRequest req, Integer demographicId, Map<String, String> bound) {
        // Every identity slot is overridden, including the ones that come back empty. A field left
        // unbound is a field the request still controls, so the blanks are part of the control:
        // absent demographic data must print as absent, never as whatever the caller supplied.
        for (String field : IDENTITY_PARAMETERS) {
            bound.put(field, "");
        }
        // rx/Preview2.jsp reaches the same row through RxPatientData, which is a pass-through over
        // DemographicManager; going straight to the manager keeps the consent and audit behaviour
        // of the preview without RxPatientData's static bean plumbing.
        Demographic demographic;
        try {
            demographic = demographicManager.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(req), demographicId);
        } catch (PatientDirectiveException e) {
            // The manager's read is gated by its own privilege check, which surfaces a consent directive
            // as PatientDirectiveException. resolveSignatureImage has already authorized this caller for
            // this patient on the same check, so this is defence in depth rather than an expected path.
            // Fail closed: a signed prescription without patient identity is not a valid outbound fax.
            logger.warn("Refusing to fax prescription: a directive refused the demographic read ({})",
                    e.getClass().getSimpleName());
            return false;
        }
        if (demographic == null) {
            logger.warn("Refusing to fax prescription: its demographic row is missing");
            return false;
        }
        String first = demographic.getFirstName() == null ? "" : demographic.getFirstName();
        String surname = demographic.getLastName() == null ? "" : demographic.getLastName();
        String city = demographic.getCity() == null ? "" : demographic.getCity();
        String province = demographic.getProvince() == null ? "" : ISO36612.forAddress(demographic.getProvince());
        String postal = demographic.getPostal() == null ? "" : demographic.getPostal();
        String phone = demographic.getPhone() == null ? "" : demographic.getPhone();
        Date dob = demographic.getBirthDay() == null ? null : demographic.getBirthDay().getTime();

        bound.put(PARAM_PATIENT_NAME, (first + " " + surname).trim());
        bound.put(PARAM_PATIENT_DOB, RxUtil.DateToString(dob, "MMM d, yyyy"));
        bound.put(PARAM_PATIENT_ADDRESS, demographic.getAddress() == null ? "" : demographic.getAddress());
        bound.put(PARAM_PATIENT_CITY_POSTAL, formatCityPostal(city, province, postal));
        bound.put(PARAM_PATIENT_HIN, demographic.getHin() == null ? "" : demographic.getHin());
        bound.put(PARAM_PATIENT_PHONE, LocaleUtils.getMessage(LocaleUtils.resolveBundleLocale(req), TELEPHONE_LABEL) + ": " + phone);
        return true;
    }

    /**
     * The city/province/postal line exactly as {@code rx/Preview2.jsp} composes it, separator
     * chosen by which of the two parts are present:
     *
     * <ul>
     *   <li>both city and province: {@code ", "} — {@code "Hamilton, ON L8S 4L8"};</li>
     *   <li>province only: nothing, so the line starts at the province — {@code "ON L8S 4L8"};</li>
     *   <li>city only (or neither): a single space, which the empty province leaves as a double
     *       space before the postal code — {@code "Hamilton  L8S 4L8"}.</li>
     * </ul>
     *
     * <p>That last case looks like a typo and is not: it is what the page emits today, and the
     * point of reproducing the rule rather than tidying it is that binding this field must not
     * visibly change a legitimate fax. Fix it in {@code Preview2.jsp} and here together, or not at
     * all.</p>
     */
    static String formatCityPostal(String city, String province, String postal) {
        int check = (city.trim().isEmpty() ? 0 : 1) | (province.trim().isEmpty() ? 0 : 2);
        String separator = switch (check) {
            case 3 -> ", ";
            case 2 -> "";
            default -> " ";
        };
        return String.format("%s%s%s %s", city, separator, province, postal);
    }


    /**
     * One drug's fax block, with the record's own line breaks restored.
     *
     * <p>{@code getFullOutLine()} flattens {@code special + "\n" + extra} by joining every line
     * with {@code "; "}, which makes a structural separator indistinguishable from a semicolon a
     * prescriber typed inside an instruction. Un-substituting semicolons therefore cannot be
     * correct in both directions: it either breaks "1 tab PO BID; hold if SBP&lt;100" across lines,
     * or leaves a genuinely multi-line direction collapsed onto one.</p>
     *
     * <p>So this rebuilds from the same source rather than decoding the flattened form: the
     * {@code special} field still carries its real line breaks, and whatever {@code getFullOutLine}
     * appended beyond it (refill and substitution notes) is recovered as the trailing remainder. A
     * shape that does not match falls back to the canonical single line, which is never wrong —
     * only less pretty.</p>
     */
    static String recordBlock(RxPrescriptionData.Prescription drug, String newline) {
        String flat = drug.getFullOutLine();
        if (flat == null || flat.isBlank()) {
            return flat;
        }
        String special = drug.getSpecial();
        if (special == null || special.isBlank()) {
            return flat;
        }
        String flatSpecial = RxPrescriptionData.getFullOutLine(special);
        if (flatSpecial.isEmpty() || !flat.startsWith(flatSpecial)) {
            return flat;
        }
        List<String> lines = new ArrayList<>();
        for (String specialLine : special.split("\n")) {
            if (!specialLine.isBlank()) {
                lines.add(specialLine.trim());
            }
        }
        String extra = flat.substring(flatSpecial.length()).replaceFirst("^;\\s*", "").trim();
        if (!extra.isEmpty()) {
            lines.add(extra);
        }
        return lines.isEmpty() ? flat : String.join(newline, lines);
    }

    /**
     * The blank-line-separated blocks of a posted {@code rx} body. Only a blank or whitespace-only
     * line (which includes a stray {@code \r} from CRLF input) separates blocks; a one-character
     * line such as a quantity of "1" is content and stays inside its block.
     */
    static List<String> splitRxBlocks(String rx, String newline) {
        List<String> blocks = new ArrayList<>();
        if (rx == null) {
            return blocks;
        }
        StringBuilder current = new StringBuilder();
        for (String s : rx.split(newline)) {
            if (s.isBlank()) {
                if (!current.isEmpty()) {
                    blocks.add(current.toString());
                }
                current.setLength(0);
            } else {
                current.append(s).append(newline);
            }
        }
        if (!current.isEmpty()) {
            blocks.add(current.toString());
        }
        return blocks;
    }

    /** Whitespace- and separator-insensitive form of a drug block ("; " and line breaks both collapse). */
    static String normalizeRxBlock(String block) {
        return block == null ? "" : block.replace(";", " ").replaceAll("\\s+", " ").trim();
    }

    /** A request whose {@code rx} and {@code sigDoctorName} come from the prescription record. */
    private static final class RecordBoundRequest extends HttpServletRequestWrapper {
        private final Map<String, String> overrides;

        RecordBoundRequest(HttpServletRequest request, Map<String, String> overrides) {
            super(request);
            this.overrides = overrides;
        }

        @Override
        public String getParameter(String name) {
            return overrides.containsKey(name) ? overrides.get(name) : super.getParameter(name);
        }

        @Override
        public String[] getParameterValues(String name) {
            return overrides.containsKey(name) ? new String[] {overrides.get(name)} : super.getParameterValues(name);
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            Map<String, String[]> merged = new LinkedHashMap<>(super.getParameterMap());
            overrides.forEach((key, value) -> merged.put(key, new String[] {value}));
            return Collections.unmodifiableMap(merged);
        }
    }

    /**
     * Checks fax privileges for a prescription that the caller has
     * already loaded. Returns true only for a caller who holds {@code _rx} READ but lacks one of the
     * rights required to send the prescription.
     *
     * <p>A caller without READ answers {@code false} here and is therefore told the prescription is
     * "not signed" — identical to the answer for a {@code scriptId} that matches no prescription at
     * all, since both reach that reply with no signature resolved. That collision is deliberate: it
     * is what stops the permission wording from revealing whether a script id exists.</p>
     */
    boolean isFaxDeniedByPrivilege(Prescription prescription, LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null || prescription == null || prescription.getDemographicId() == null) {
            return false;
        }
        String patient = String.valueOf(prescription.getDemographicId());
        try {
            // The fax heads the page with the patient's name, date of birth and health number read
            // from the demographic record (bindPatientIdentity), so faxing needs _demographic READ
            // on the patient as well as _rx WRITE. Deciding that here, before any side effect, turns
            // what would otherwise surface as DemographicManager's bare RuntimeException — a 500
            // half-way through the fax — into the same deliberate permission refusal.
            return securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.READ, patient)
                    && (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", SecurityInfoManager.WRITE, patient)
                        || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, patient)
                        || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null));
        } catch (PatientDirectiveException e) {
            // hasPrivilege rethrows PatientDirectiveException (SecurityInfoManagerImpl); unguarded it
            // would crash the servlet instead of refusing the fax. Answer "not denied HERE" so the
            // request falls through to resolveSignatureImage, whose own guard withholds the signature
            // and produces the generic "not signed" reply. Nothing is authorized by this answer — it
            // only declines to emit the specific permission wording, which is right under a directive:
            // that wording would confirm the script exists. ONLY the directive is absorbed: a database
            // or wiring failure in the privilege lookup must abort the request, not let it proceed to
            // the later gates as if the caller had simply lacked a privilege.
            logger.warn("A directive refused the fax permission check; deferring to the signature gate ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Splits the {@code rx} body the PDF renders into one entry per drug block.
     *
     * <p>A block ends at an empty line, a line that is just the separator, or a one-character line —
     * the last of those because a browser-posted body is CRLF-normalised on submit, so each
     * separator arrives as a lone {@code \r}.</p>
     *
     * <p><strong>The tail must be flushed explicitly.</strong> {@code String.split} drops TRAILING
     * empty strings, so a body ending with its own separator loses that separator from the array
     * entirely and the final block would never be added: a one-drug script would render with no
     * drug lines at all, above a real signature. The browser body hides this because its trailing
     * separator survives as that lone {@code \r}; the record-bound fax body is built server-side
     * with plain newlines and has no such sentinel. {@link #splitRxBlocks} flushes its tail the
     * same way.</p>
     *
     * @param rx      the body to split
     * @param newline the platform line separator the body was written with
     * @return one entry per block, in order; empty when {@code rx} holds no content
     */
    static List<String> splitRenderedRxBlocks(String rx, String newline) {
        List<String> listRx = new ArrayList<String>();
        if (rx == null) {
            return listRx;
        }
        StringBuilder listElem = new StringBuilder();
        for (String s : rx.split(newline)) {
            // ONLY the lone carriage return is a separator, never any one-character line. The
            // sentinel this looks for is the "\r" left behind when a browser-submitted CRLF body is
            // split on a "\n" platform separator; a bare one-character line cannot occur that way,
            // because every line of such a body still carries its own trailing "\r". The
            // record-bound fax body (bindFaxContentToRecord) is built server-side with plain
            // newlines and has no sentinel at all, so under the old "s.length() == 1" test a
            // genuine one-character prescription line -- a standalone dose such as "1" -- was
            // treated as a block break and silently dropped from the faxed script.
            //
            // The former "s.equals(newline)" branch is gone with it: split(newline) never yields a
            // segment equal to its own delimiter, so it was unreachable and only made the separator
            // contract read as though a literal newline token could arrive here.
            if (s.isEmpty() || s.equals("\r")) {
                listRx.add(listElem.toString());
                listElem.setLength(0);
            } else {
                listElem.append(s).append(newline);
            }
        }
        if (!listElem.isEmpty()) {
            listRx.add(listElem.toString());
        }
        return listRx;
    }

    /** The prescription named by the request's {@code scriptId}, or {@code null} when absent or malformed. */
    Prescription requestedPrescription(HttpServletRequest req) {
        int scriptNo = parsePositiveInt(req.getParameter(PARAM_SCRIPT_ID));
        return scriptNo > 0 ? prescriptionDao.find(scriptNo) : null;
    }

    /**
     * Resolves the prescriber's signature image for the PDF.
     *
     * <p>Authorization comes first and is derived from the prescription itself: the script named by
     * {@code scriptId} is loaded, and everything below is released only to a caller holding
     * {@code _rx} read for THAT prescription's patient — the same gate {@code ImageRenderingServlet}
     * applies to the on-screen preview. Neither the caller-supplied {@code demographic_no} nor the
     * caller-supplied {@code imgFile} can widen that: the patient context is the prescription's.</p>
     *
     * <p>With that established, the image is, in priority order:</p>
     * <ol>
     *   <li>the signature-pad capture named by {@code imgFile} — only THIS provider's capture
     *       (a session-owned prescription capture), and
     *       only if it decodes as an image;</li>
     *   <li>the {@link DigitalSignature} stored on the prescription: a hand-drawn signature saved
     *       earlier, or the stamp applied on write. This is also what a reprint renders. It is used
     *       only when it is a prescription signature for the same patient.</li>
     * </ol>
     *
     * @return decoded image bytes, or {@code null} when no signature applies or the caller is not
     *         authorized for the prescription's patient
     */
    byte[] resolveSignatureImage(HttpServletRequest req, LoggedInInfo loggedInInfo) {
        return resolveSignatureImage(req, loggedInInfo, loggedInInfo == null ? null : requestedPrescription(req));
    }

    /** As {@link #resolveSignatureImage(HttpServletRequest, LoggedInInfo)} with the prescription already loaded. */
    byte[] resolveSignatureImage(HttpServletRequest req, LoggedInInfo loggedInInfo, Prescription prescription) {
        // The fax gate and the page renderer both distinguish an absent signature by null.
        return findSignatureImage(req, loggedInInfo, prescription).orElse(null);
    }

    private Optional<byte[]> findSignatureImage(HttpServletRequest req, LoggedInInfo loggedInInfo, Prescription prescription) {
        if (loggedInInfo == null || prescription == null) {
            return Optional.empty();
        }
        Integer demographicId = prescription.getDemographicId();
        if (!mayRenderSignature(req, loggedInInfo, demographicId)) {
            return Optional.empty();
        }

        // 1. the signature-pad capture written for this signing session.
        // The pad is only honoured for the prescriber's OWN script. The rendered document names the
        // persisted prescriber (bindFaxContentToRecord takes the name from the record), so accepting
        // another provider's fresh capture here would put provider B's ink under provider A's name.
        // A non-prescriber falls through to the stored signature, which is the designed
        // reprint/refax path: it renders the signature the prescriber themselves left on the script.
        String imgFile = req.getParameter("imgFile");
        String signingProviderNo = loggedInInfo.getLoggedInProviderNo();
        String prescribingProviderNo = prescription.getProviderNo();
        if (imgFile != null && !imgFile.isBlank() && signingProviderNo != null && !signingProviderNo.isBlank()
                && signingProviderNo.equals(prescribingProviderNo)) {
            var capture = io.github.carlos_emr.carlos.utility.DigitalSignatureUtils.find(
                    req.getSession(false), signingProviderNo, imgFile);
            if (capture != null && capture.module() == ModuleType.PRESCRIPTION
                    && capture.patient() == demographicId && capture.writable(loggedInInfo, securityInfoManager)) {
                try {
                    byte[] image = capture.take();
                    if (image != null && isRenderableImage(image)) {
                        return Optional.of(image);
                    }
                } catch (IOException _) {
                    logger.warn("Unable to read prescription capture");
                } finally {
                    capture.discard();
                }
            }
        }

        return storedSignature(prescription, demographicId, prescribingProviderNo);
    }

    private boolean mayRenderSignature(HttpServletRequest req, LoggedInInfo loggedInInfo, Integer demographicId) {
        // Authorize once, up front, by the prescription's OWN patient. Both the pad capture and the
        // stored signature are gated behind this, so a caller cannot fax another patient's (or a
        // stray) signature by supplying a different demographic_no or imgFile. Faxing persists a
        // FaxJob (an outbound mutation), so it requires _rx WRITE; a print/preview requires READ.
        boolean isFax = "oscarRxFax".equals(req.getParameter(PARAM_METHOD));
        String requiredRight = isFax ? SecurityInfoManager.WRITE : SecurityInfoManager.READ;
        boolean authorized;
        try {
            authorized = demographicId != null
                    && securityInfoManager.hasPrivilege(loggedInInfo, "_rx", requiredRight, String.valueOf(demographicId));
        } catch (RuntimeException e) {
            // hasPrivilege rethrows PatientDirectiveException; unguarded it would abort PDF generation
            // with a 500 instead of the deliberate refusal below. Any failure to establish the right
            // means the signature is not released — the same outcome as lacking it outright.
            logger.warn("Privilege check failed while resolving a prescription signature; withholding it ({})",
                    e.getClass().getSimpleName());
            authorized = false;
        }
        if (!authorized) {
            logger.debug("Denied prescription signature render: caller lacks _rx {} for its patient", requiredRight);
            return false;
        }
        // The caller-supplied demographic_no is validation input only; the fax branch stamps the
        // loaded prescription's patient onto FaxJob for its audit linkage. For a FAX the parameter
        // MUST still be present, positive, and equal to that patient so the submitted form cannot
        // cross records. For a print/preview the value is not persisted, so only a positive mismatch
        // is rejected (an absent one is harmless).
        int requestDemographic = parsePositiveInt(req.getParameter("demographic_no"));
        boolean badDemographic = isFax
                ? (requestDemographic <= 0 || demographicId.intValue() != requestDemographic)
                : (requestDemographic > 0 && demographicId.intValue() != requestDemographic);
        if (badDemographic) {
            logger.debug("Denied prescription signature render: demographic_no missing or does not match its patient");
            return false;
        }
        return true;
    }

    private Optional<byte[]> storedSignature(Prescription prescription, Integer demographicId, String prescribingProviderNo) {
        if (prescription.getDigitalSignatureId() == null) {
            return Optional.empty();
        }
        int signatureId = prescription.getDigitalSignatureId();
        DigitalSignature metadata = digitalSignatureManager.getDigitalSignatureMetadata(signatureId);
        if (metadata == null || metadata.getModuleType() != ModuleType.PRESCRIPTION
                || metadata.getDemographicId() == null
                || !metadata.getDemographicId().equals(demographicId)
                || prescribingProviderNo == null || prescribingProviderNo.isBlank()
                || !prescribingProviderNo.equals(metadata.getProviderNo())) {
            logger.debug("Stored signature does not belong to the prescription; not rendering it");
            return Optional.empty();
        }
        DigitalSignature signature = digitalSignatureManager.getDigitalSignature(signatureId);
        if (signature == null || signature.getSignatureImage() == null || signature.getSignatureImage().length == 0) {
            return Optional.empty();
        }
        // Same bar as the pad capture: a stored blob that OpenPDF cannot decode would pass the
        // "signed" gate here and then be dropped silently in EndPage, sending a fax reported as
        // signed with a blank signature line. Treat undecodable bytes as no signature at all.
        if (!isRenderableImage(signature.getSignatureImage())) {
            logger.warn("Stored prescription signature is not a readable image; treating the script as unsigned");
            return Optional.empty();
        }
        return Optional.ofNullable(signature.getSignatureImage());
    }

    /**
     * Generates the prescription PDF document as a byte array output stream.
     *
     * <p>Extracts all prescription parameters from the HTTP request (clinic info, patient
     * demographics, prescription text, QR code settings), constructs
     * an OpenPDF {@link Document} with the appropriate page size and margins, and writes
     * prescription entries as paragraphs with an {@link EndPage} event handler for the
     * page frame rendering.
     *
     * @param render the reviewed prescription, form parameters and optional signature image
     * @param loggedInInfo authorized caller's session context
     * @param printQr whether the caller has enabled prescription QR codes
     * @return ByteArrayOutputStream containing the generated PDF bytes
     * @throws DocumentException if an OpenPDF document error occurs during PDF generation
     * @throws IOException if an I/O error occurs during PDF generation
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private ByteArrayOutputStream generatePDFDocumentBytes(PreparedRender render,
            LoggedInInfo loggedInInfo, boolean printQr) throws DocumentException, IOException {
        HttpServletRequest req = render.request;
        byte[] signatureImage = render.signatureImage;
        logger.debug("***in generatePDFDocumentBytes2 FrmCustomedPDFServlet.java***");

        String newline = System.getProperty(LINE_SEPARATOR_PROPERTY);
        String clinicName;
        String clinicTel;
        String clinicFax;
        // check if satellite clinic is used
        String useSatelliteClinic = req.getParameter("useSC");
        if (useSatelliteClinic != null && useSatelliteClinic.equalsIgnoreCase("true")) {
            String scAddress = req.getParameter(PARAM_SATELLITE_CLINIC_ADDRESS);
            HashMap<String, String> hm = parseSCAddress(scAddress);
            clinicName = hm.get(PARAM_CLINIC_NAME);
            clinicTel = hm.get("clinicTel");
            clinicFax = hm.get(PARAM_CLINIC_FAX);
        } else {
            // parameters need to be passed to header and footer
            clinicName = req.getParameter(PARAM_CLINIC_NAME);
            clinicTel = req.getParameter("clinicPhone");
            // The main clinic's display setting is independent of the outgoing fax account.
            clinicFax = "yes".equals(CarlosProperties.getInstance().getProperty("RXFAX"))
                    ? req.getParameter(PARAM_CLINIC_FAX) : "";
        }
        String patientPhone = req.getParameter(PARAM_PATIENT_PHONE);
        String patientCityPostal = req.getParameter(PARAM_PATIENT_CITY_POSTAL);
        String patientAddress = req.getParameter(PARAM_PATIENT_ADDRESS);
        String patientName = req.getParameter(PARAM_PATIENT_NAME);
        String sigDoctorName = req.getParameter("sigDoctorName");
        String rxDate = req.getParameter("rxDate");
        String rx = req.getParameter("rx");
        String patientDOB = req.getParameter(PARAM_PATIENT_DOB);
        String showPatientDOB = req.getParameter("showPatientDOB");
        // Apply the same display preference as Preview2 to both printed and faxed pages.
        // The bound request still carries the patient's recorded identity.
        String patientHIN = "false".equals(CarlosProperties.getInstance().getProperty("showRxHin", ""))
                ? "" : req.getParameter(PARAM_PATIENT_HIN);
        String patientChartNo = req.getParameter(PARAM_PATIENT_CHART_NO);
        String pracNo = req.getParameter("pracNo");
        Locale locale = LocaleUtils.resolveBundleLocale(req);
        String pharmacyInfo = req.getParameter("pharmacyInfo");
        String title = req.getParameter("__title") != null ? req.getParameter("__title") : "Unknown";
        String additNotes = req.getParameter("additNotes");

        if (!"true".equalsIgnoreCase(showPatientDOB)) {
            patientDOB = "";
        }

        List<String> listRx = splitRenderedRxBlocks(nz(rx), newline);
        Rectangle pageSize = switch (req.getParameter("rxPageSize")) {
            case "PageSize.HALFLETTER" -> PageSize.HALFLETTER;
            case "PageSize.A6" -> PageSize.A6;
            case "PageSize.A4" -> PageSize.A4;
            case null, default -> PageSize.LETTER;
        };

        ByteArrayOutputStream baosPDF = new ByteArrayOutputStream();

        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, baosPDF);

        document.setPageSize(pageSize);

        BaseFont bf = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        EndPage pageHeader = new EndPage(new ClinicHeader(clinicName, clinicTel, clinicFax),
                new PatientHeader(patientName, patientDOB, patientPhone, patientAddress, patientCityPostal,
                        patientHIN, patientChartNo),
                new PrescriptionHeader(sigDoctorName, pracNo, rxDate, signatureFooter(req, loggedInInfo, locale, bf, sigDoctorName)),
                signatureImage, locale, pharmacyInfo);
        // The prescription body is 270 points wide; narrow paper places the pharmacy below
        // the patient header instead of outside the page, and reserves that block's full height.
        float topMargin = pageHeader.bodyTopMargin(pageSize, bf);
        document.setMargins(15, pageSize.getWidth() - 285f + 5f, topMargin,
                pageHeader.prepareFooter(pageSize, bf, topMargin));
        writer.setPageEvent(pageHeader);
        document.addTitle(title);
        document.addSubject("");
        document.addKeywords("pdf");
        document.addCreator("CARLOS EMR");
        document.addAuthor("");
        document.addHeader("Expires", "0");

        document.open();
        document.newPage();

        PdfContentByte cb = writer.getDirectContent();
        cb.setRGBColorStroke(0, 0, 255);
        pageHeader.addPharmacy(document, writer);
        renderPrescriptions(document, bf, listRx, additNotes);
        // A short final QR chunk must never overtake a larger deferred chunk.
        writer.setStrictImageSequence(true);
        if (printQr) renderQrCode(document, render.prescription);
        if (pageHeader.overflowDisclaimer != null) {
            // Finish the last prescription with its signature. The separate notice
            // must never create a signed, otherwise empty prescription sheet.
            document.setMargins(15f, 15f, 20f, 20f);
            document.newPage();
            writer.setPageEvent(null);
            document.add(pageHeader.overflowDisclaimer);
        }
        document.close();

        logger.debug("***END in generatePDFDocumentBytes2 FrmCustomedPDFServlet.java***");
        return baosPDF;
    }

    private static void renderPrescriptions(Document document, BaseFont bf, List<String> listRx, String additNotes)
            throws DocumentException {
        // A leading spacer would move the cursor even when the whole first
        // medication is deferred. The pharmacy already supplies its own clearance.
        boolean first = true;
        for (String drug : listRx) {
            Paragraph rxEntry = new Paragraph(PdfFonts.phrase(drug, new Font(bf, 10)));
            rxEntry.setKeepTogether(true);
            if (!first) rxEntry.setSpacingBefore(1f);
            first = false;
            document.add(rxEntry);
        }

        if (additNotes != null && !additNotes.isEmpty()) {
            Paragraph p = new Paragraph(PdfFonts.phrase(additNotes, new Font(bf, 10)));
            p.setKeepTogether(true);
            if (!first) p.setSpacingBefore(10f);
            document.add(p);
        }
    }

    private static String normalizedNotes(String notes) {
        return nz(notes).replace("\r\n", "\n").replace('\r', '\n');
    }

    private static void renderQrCode(Document document, Prescription prescription)
            throws DocumentException, IOException {
        byte[] qrCodeImage = PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription);
        if (qrCodeImage == null) {
            throw new DocumentException("Could not generate the prescription QR code");
        }

        // QrCodeUtils stacks opaque squares with transparent gaps. Add each square to
        // the document separately so page breaks never shrink or split a whole stack.
        var strip = ImageIO.read(new ByteArrayInputStream(qrCodeImage));
        int top = 0;
        while (top < strip.getHeight()) {
            int bottom = top;
            while (bottom < strip.getHeight() && (strip.getRGB(0, bottom) >>> 24) != 0) {
                bottom++;
            }
            int size = bottom - top;
            Image qrCode = Image.getInstance(strip.getSubimage(0, top, size, size), null);
            // Even on a fresh page OpenPDF adds half a line of leading above the image.
            qrCode.scaleToFit(Math.min(size, document.right() - document.left()),
                    document.top() - document.bottom() - 8f);
            document.add(qrCode);
            top = bottom;
            while (top < strip.getHeight() && (strip.getRGB(0, top) >>> 24) == 0) {
                top++;
            }
        }
    }
}
