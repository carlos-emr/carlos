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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

/**
 * Makes the PDF of a consultation request with its attachments, as the browser gets it for a print preview.
 *
 * @since 2026-12-31
 */
@Component
public class ConsultationPreviewComposer {

    static final String FAILED =
            "A print preview of this consultation could not be generated. Please try again or contact support.";

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy_MM_dd");

    private final DocumentAttachmentManager documentAttachmentManager;
    private final DemographicManager demographicManager;

    /**
     * @param pdf the file in Base64
     * @param failure why there is no file, as a text for the user; otherwise {@code null}
     */
    record Preview(String pdf, String fileName, String failure) {

        static Preview failed(String failure) {
            return new Preview(null, null, failure);
        }
    }

    public ConsultationPreviewComposer(DocumentAttachmentManager documentAttachmentManager,
                                       DemographicManager demographicManager) {
        this.documentAttachmentManager = documentAttachmentManager;
        this.demographicManager = demographicManager;
    }

    /** @param request gets the names of the attachments that the file could not include, as attributes */
    Preview compose(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, int requestId,
                    int demographicId) {
        request.setAttribute("reqId", String.valueOf(requestId));
        request.setAttribute("demographicId", String.valueOf(demographicId));
        String lastName = demographicManager.getDemographicFormattedName(user, demographicId).split(", ")[0];
        try {
            Path pdf = documentAttachmentManager.renderConsultationFormWithAttachments(request, response);
            return new Preview(documentAttachmentManager.convertPDFToBase64(pdf),
                    LocalDate.now().format(DAY) + "_" + lastName + ".pdf", null);
        } catch (PDFGenerationException e) {
            // Neither the log nor the browser may get the paths and texts that the renderer names.
            logger.error("Consultation attachment rendering failed ({})", LogSafe.exceptionTrace(e));
            String unsupportedImage = UnsupportedImageFormatException.describe(e, request);
            return Preview.failed(unsupportedImage == null ? FAILED : unsupportedImage);
        }
    }
}
