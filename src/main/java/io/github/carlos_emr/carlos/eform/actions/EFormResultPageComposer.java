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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService.Operation;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.eform.util.EFormSavedRenderResponse;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

/**
 * Prepares the page that follows once an eForm is stored: the form with its PDF, the question whether an incomplete PDF
 * may go on, or the wait for a free renderer. Each method returns the name of that page.
 *
 * <p>A repeated try goes to {@code /eform/downloadEFormPdf} or {@code /eform/saveEFormAsEDoc} and never stores the form
 * again.</p>
 */
@Component
public class EFormResultPageComposer {

    /** The stored form. It shows {@code errorMessage} and {@code warningMessage} and starts the download of its PDF. */
    static final String STORED_FORM = "eform/efmshowform_data";
    private static final String INCOMPLETE = "eform/EFormRenderMissingContent";
    private static final String BUSY = "eform/EFormRenderCapacity";

    private static final String WARNING = "warningMessage";
    private static final String PDF = "eFormPDF";
    private static final String PDF_NAME = "eFormPDFName";
    private static final String CLOSES = "isSuccess_Autoclose";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy_MM_dd");
    private static final Logger logger = MiscUtils.getLogger();

    /**
     * A stored form that is about to be rendered.
     *
     * @param template its number in the library, which the page of the question needs for the lookups of the form (#4979);
     *                 {@code null} if it is unknown
     * @param approval what the user has agreed to leave out, or {@code null}
     * @param closes whether the window closes when all is done
     */
    record StoredEForm(int fdid, int patient, String template, EFormRenderApproval approval, boolean closes) {
    }

    private final DocumentAttachmentManager attachments;
    private final EFormRenderApprovalService approvals;
    private final DemographicManager patients;

    public EFormResultPageComposer(DocumentAttachmentManager attachments, EFormRenderApprovalService approvals,
            DemographicManager patients) {
        this.attachments = attachments;
        this.approvals = approvals;
        this.patients = patients;
    }

    /** The form with its PDF, attachments included, that the page hands to the browser as a download. */
    String download(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, StoredEForm form) {
        publish(request, form);
        Path pdf = null;
        try {
            EformDataManager.EformPdfRender rendered = attachments.renderEFormPacketWithCompleteness(request, response,
                    form.approval());
            pdf = rendered.path();
            request.setAttribute(PDF, attachments.convertPDFToBase64(pdf));
            // Only their number: the texts come from the form and can name the patient.
            request.setAttribute("advisoryIssues", rendered.completeness().advisoryIssueCount());
            request.setAttribute(PDF_NAME, fileName(user, form.patient()));
            request.setAttribute("isDownload", "true");
            if (form.closes()) {
                request.setAttribute(CLOSES, "true");
            }
            return STORED_FORM;
        } catch (PDFGenerationException failure) {
            return pageWithoutPdf(request, response, user, form, Operation.DOWNLOAD, failure);
        } finally {
            delete(pdf);
        }
    }

    /**
     * Files the PDF with the documents of the patient.
     *
     * @return {@code null} once it is filed
     */
    String addToDocuments(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, StoredEForm form) {
        publish(request, form);
        try {
            attachments.saveEFormAsEDoc(request, response, form.approval());
            return null;
        } catch (PDFGenerationException failure) {
            return pageWithoutPdf(request, response, user, form, Operation.EDOC, failure);
        }
    }

    /** The form as it is stored; the window closes. A PDF that cannot be made is only a warning. */
    String close(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, StoredEForm form) {
        publish(request, form);
        String encoded = "";
        Path pdf = null;
        try {
            pdf = attachments.renderEFormWithAttachments(request, response);
            if (pdf == null) {
                throw new PDFGenerationException("eForm PDF preview path was not generated");
            }
            encoded = attachments.convertPDFToBase64(pdf);
        } catch (PDFGenerationException | RuntimeException failure) {
            logger.warn("eForm PDF preview unavailable:{}", LogSafe.exceptionTrace(failure));
            warn(request, EFormRenderMessage.withOverflowAdvice(request, EFormRenderMessage.PREVIEW_NOT_GENERATED.text(request),
                    failure));
        } finally {
            delete(pdf);
        }
        request.setAttribute(PDF, encoded);
        request.setAttribute(PDF_NAME, fileName(user, form.patient()));
        request.setAttribute(CLOSES, "true");
        return STORED_FORM;
    }

    /** The form after its PDF has been filed with the documents; the window closes. */
    String close(HttpServletRequest request) {
        request.setAttribute(CLOSES, "true");
        return STORED_FORM;
    }

    /** The form with a message that something has not been done. */
    String fail(HttpServletRequest request, String message) {
        request.setAttribute("error", "true");
        request.setAttribute("errorMessage", message);
        return STORED_FORM;
    }

    /** The page has room for one warning, so a second one joins the first. */
    void warn(HttpServletRequest request, String message) {
        String earlier = warning(request);
        request.setAttribute(WARNING, earlier == null ? message : earlier + " " + message);
    }

    /** @return the warnings so far, or {@code null} */
    String warning(HttpServletRequest request) {
        return (String) request.getAttribute(WARNING);
    }

    /** What the renderer and the page read. */
    private static void publish(HttpServletRequest request, StoredEForm form) {
        request.setAttribute("fdid", String.valueOf(form.fdid()));
        request.setAttribute("demographicId", String.valueOf(form.patient()));
    }

    private String pageWithoutPdf(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            StoredEForm form, Operation operation, PDFGenerationException failure) {
        String patient = String.valueOf(form.patient());
        if (failure instanceof EformContentUnavailableException incomplete) {
            logger.warn("eForm PDF is incomplete: operation={} issues={}", operation, incomplete.getIssueCount());
            EFormSavedRenderResponse.missing(request, approvals, user, incomplete, form.fdid(), patient, form.template(),
                    operation, form.approval(), form.closes());
            return INCOMPLETE;
        }
        if (failure.isRetryable()) {
            EFormSavedRenderResponse.busy(request, response, approvals, user, form.fdid(), patient, operation,
                    form.approval(), form.closes());
            return BUSY;
        }
        logger.error("eForm PDF failed: operation={}{}", operation, LogSafe.exceptionTrace(failure));
        EFormRenderMessage message = operation == Operation.EDOC ? EFormRenderMessage.EDOC_FAILURE
                : EFormRenderMessage.DOWNLOAD_FAILURE;
        return fail(request, EFormRenderMessage.withOverflowAdvice(request, message.text(request), failure));
    }

    /** A form is stored and rendered by now, so a name that cannot be read must not undo that. */
    private String fileName(LoggedInInfo user, int patient) {
        String name = null;
        try {
            name = patients.getDemographicFormattedName(user, patient);
        } catch (RuntimeException failure) {
            logger.warn("The eForm PDF gets a general file name:{}", LogSafe.exceptionTrace(failure));
        }
        return LocalDate.now().format(DAY) + "_" + (name == null || name.isBlank() ? "eform" : name.split(", ")[0]) + ".pdf";
    }

    /** The whole document of a patient; the page has its own copy by now. */
    private static void delete(Path pdf) {
        try {
            if (pdf != null) {
                Files.deleteIfExists(pdf);
            }
        } catch (IOException failure) {
            logger.warn("Could not delete a temporary eForm PDF:{}", LogSafe.exceptionTrace(failure));
        }
    }
}
