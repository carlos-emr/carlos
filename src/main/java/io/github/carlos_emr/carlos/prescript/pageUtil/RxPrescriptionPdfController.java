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
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import org.apache.logging.log4j.Logger;
import org.openpdf.text.DocumentException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Makes the PDF of a prescription, to print it or to fax it to a pharmacy.
 *
 * <p>The page posts its preview, and {@code __method=oscarRxFax} asks for a fax. A print shows the preview. A fax shows the
 * record and never the preview, see {@link RxFaxContentLoader}.</p>
 *
 * <p>The two addresses belong to the two prescription screens. The preview of CARLOS Rx also sends what the user reviewed, so
 * its prints and faxes are refused if the prescription was changed since.</p>
 */
@Controller
public class RxPrescriptionPdfController {

    private static final Logger log = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final PrescriptionDao prescriptions;
    private final RxSignatureResolver signatures;
    private final RxFaxContentLoader records;
    private final RxPrescriptionPdfComposer pages;
    private final RxPrescriptionFaxService faxes;

    public RxPrescriptionPdfController(SecurityInfoManager rights, PrescriptionDao prescriptions, RxSignatureResolver signatures,
                                       RxFaxContentLoader records, RxPrescriptionPdfComposer pages,
                                       RxPrescriptionFaxService faxes) {
        this.rights = rights;
        this.prescriptions = prescriptions;
        this.signatures = signatures;
        this.records = records;
        this.pages = pages;
        this.faxes = faxes;
    }

    @GetOrPostMapping("/form/createcustomedpdf")
    @RequiresPrivilege("_rx")
    public void create(@ModelAttribute RxPrescriptionPdfForm form, LoggedInInfo user, HttpServletRequest request,
                       HttpServletResponse response) throws IOException {
        answer(form, false, user, request, response);
    }

    @GetOrPostMapping("/carlosrx/createcustomedpdf")
    @RequiresPrivilege("_rx")
    public void createReviewed(@ModelAttribute RxPrescriptionPdfForm form, LoggedInInfo user, HttpServletRequest request,
                               HttpServletResponse response) throws IOException {
        answer(form, true, user, request, response);
    }

    private void answer(RxPrescriptionPdfForm form, boolean reviewed, LoggedInInfo user, HttpServletRequest request,
                        HttpServletResponse response) throws IOException {
        if (!form.fax()) {
            print(form, reviewed, user, request, response);
        } else if ("POST".equals(request.getMethod())) {
            write(fax(form, reviewed, user, request), response);
        } else {
            // A fax leaves the clinic. Only a POST has the token that shows that the page itself asked for it.
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Faxing a prescription requires POST");
        }
    }

    private void print(RxPrescriptionPdfForm form, boolean reviewed, LoggedInInfo user, HttpServletRequest request,
                       HttpServletResponse response) throws IOException {
        if (form.useSC() && !PrintedPrescription.Clinic.isSatellite(form.scAddress())) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.invalidSatelliteClinicAddress", "Invalid satellite clinic address");
            return;
        }
        Prescription prescription = prescription(form);
        if (!mayRead(user, prescription)) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_NOT_FOUND, "error.refusal.prescriptionUnavailable",
                    "Prescription not found");
            return;
        }
        Optional<String> change = reviewed ? changeSincePreview(prescription, form, request.getLocale()) : Optional.empty();
        if (change.isPresent()) {
            refuseChanged(change.get(), response);
            return;
        }
        byte[] signature = signatures.find(prescription, form, user, request.getSession(false)).orElse(null);
        // The page posts the notes with the line ends of a form.
        if (reviewed && !lines(prescription.getComments()).equals(lines(form.additNotes()))) {
            refuseChanged("Prescription notes changed. Review the saved notes before printing.", response);
            return;
        }
        ByteArrayOutputStream pdf;
        try {
            pdf = pages.compose(form.asShown(), layout(form, request), signature, prescription, user);
        } catch (DocumentException failure) {
            log.error("Prescription PDF generation failed: {}", LogSafe.exceptionTrace(failure));
            refuseUnfinished(response);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        response.setDateHeader("Expires", 0);
        response.setContentType("application/pdf");
        response.setHeader("Content-disposition", "inline; filename=filename_.pdf");
        response.setContentLength(pdf.size());
        pdf.writeTo(response.getOutputStream());
        response.getOutputStream().flush();
    }

    /**
     * A Half Letter print is a new PDF and not the page that the user sees. An order can be voided without a change of the
     * signature, and a signature can be added after the preview was opened, so the whole prescription is compared.
     */
    private static Optional<String> changeSincePreview(Prescription prescription, RxPrescriptionPdfForm form, Locale locale) {
        var drugs = new RxPrescriptionData().getPrescriptionsByScriptNo(prescription.getId(), prescription.getDemographicId());
        if (drugs.isEmpty()) {
            return Optional.of(LocaleUtils.getMessage(locale, "SearchDrug.js.previewUnavailable"));
        }
        if (drugs.stream().anyMatch(RxPrescriptionData.Prescription::isVoidedOrSuperseded)) {
            return Optional.of(LocaleUtils.getMessage(locale, "carlosrx.print.voidedOrder"));
        }
        boolean same = Objects.toString(prescription.getDigitalSignatureId(), "").equals(form.previewSignatureId())
                && RxPreviewSnapshot.printReview(prescription, drugs).equals(form.previewReview());
        return same ? Optional.empty() : Optional.of("Prescription changed. Reopen it before printing.");
    }

    private static String lines(String notes) {
        return Objects.toString(notes, "").replace("\r\n", "\n").replace('\r', '\n');
    }

    private static void refuseChanged(String reason, HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().println(reason);
    }

    private static void refuseUnfinished(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        response.setContentType("text/html");
        response.getWriter().println("""
                <html><body>
                <h3>An error occurred generating the PDF.</h3>
                <p>Please try again or contact support if the problem persists.</p>
                </body></html>""");
    }

    /** Until the page is given to {@link RxPrescriptionFaxService}, nothing is written, and the user can try again. */
    private RxFaxResult fax(RxPrescriptionPdfForm form, boolean reviewed, LoggedInInfo user, HttpServletRequest request) {
        Prescription prescription;
        ByteArrayOutputStream pdf;
        try {
            prescription = prescription(form);
            if (!mayRead(user, prescription)) {
                return RxFaxResult.NOT_SIGNED;
            }
            if (lacksFaxRight(user, prescription.getDemographicId())) {
                return RxFaxResult.NOT_PERMITTED;
            }
            Optional<byte[]> signature = signatures.find(prescription, form, user, request.getSession(false));
            if (signature.isEmpty()) {
                return RxFaxResult.NOT_SIGNED;
            }
            if (reviewed && !hasReviewedNotesAndSignature(prescription, form)) {
                return RxFaxResult.STALE_PREVIEW;
            }
            Optional<PrintedPrescription> content = records.load(prescription, form, reviewed, user, request);
            if (content.isEmpty()) {
                return RxFaxResult.INCOMPLETE;
            }
            pdf = pages.compose(content.get(), layout(form, request), signature.get(), prescription, user);
        } catch (StalePreviewException _) {
            return RxFaxResult.STALE_PREVIEW;
        } catch (IOException | RuntimeException failure) {
            log.warn("Prescription fax page could not be prepared: {}", LogSafe.exceptionTrace(failure));
            return RxFaxResult.FAILED;
        }
        return faxes.send(user, prescription, form, pdf);
    }

    private static boolean hasReviewedNotesAndSignature(Prescription prescription, RxPrescriptionPdfForm form) {
        return RxSourceVersionValidator.commentDigest(prescription.getComments()).equals(form.previewCommentHash())
                && String.valueOf(prescription.getDigitalSignatureId()).equals(form.previewSignatureId());
    }

    // FindSecBugs XSS_SERVLET: every answer is fixed text; the name and number of the recipient are encoded in RxFaxResult
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "every answer is fixed text; the name and number of the recipient are encoded in RxFaxResult")
    private static void write(RxFaxResult result, HttpServletResponse response) throws IOException {
        response.setStatus(result.status());
        response.setContentType(result.contentType());
        response.getWriter().println(result.html()); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- fixed text; recipient name and number are HTML-encoded in RxFaxResult
        response.getWriter().flush();
    }

    private static RxPrescriptionPdfComposer.Layout layout(RxPrescriptionPdfForm form, HttpServletRequest request) {
        return new RxPrescriptionPdfComposer.Layout(form.title(), form.rxPageSize(), form.showBirthDate(), form.pharmacyInfo(),
                LocaleUtils.resolveBundleLocale(request));
    }

    private Prescription prescription(RxPrescriptionPdfForm form) {
        return form.script() > 0 ? prescriptions.find(form.script()) : null;
    }

    /**
     * The question that the preview asks as well. A directive about the patient is a refusal like every other. A failure of the
     * check is a failure, and not a missing prescription.
     */
    private boolean mayRead(LoggedInInfo user, Prescription prescription) {
        Integer patient = prescription == null ? null : prescription.getDemographicId();
        if (patient == null || patient <= 0) {
            return false;
        }
        try {
            return rights.hasPrivilege(user, "_rx", SecurityInfoManager.READ, String.valueOf(patient))
                    && rights.isAllowedAccessToPatientRecord(user, patient);
        } catch (PatientDirectiveException refused) {
            log.warn("A directive refused the prescription's patient; refusing the render ({})",
                    refused.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * The fax writes and has the patient's name, birth date and health number, so it needs three rights. A user without one of
     * them hears that, because "not signed" would send the user to sign a signed prescription.
     *
     * @return {@code false} as well if a directive refuses the patient; the signature is then withheld
     */
    private boolean lacksFaxRight(LoggedInInfo user, Integer patientNo) {
        String patient = String.valueOf(patientNo);
        try {
            return !rights.hasPrivilege(user, "_rx", SecurityInfoManager.WRITE, patient)
                    || !rights.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, patient)
                    || !rights.hasPrivilege(user, "_fax", SecurityInfoManager.WRITE, null);
        } catch (PatientDirectiveException refused) {
            log.warn("A directive refused the fax permission check; deferring to the signature gate ({})",
                    refused.getClass().getSimpleName());
            return false;
        }
    }
}
