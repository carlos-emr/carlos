/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.io.OutputStream;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.openpdf.text.DocumentException;

/**
 * Facade generating clinical consultation referral PDF letters either from a
 * request-free {@link ConsultationLetterDto} (e.g., CDS export) or from an
 * active {@link HttpServletRequest} consultation print/fax workflow.
 *
 * <p>Instances are strictly mode-bound at construction time: calling
 * {@link #printLetter()} on a request-constructed instance or
 * {@link #printPdf(LoggedInInfo)} on a DTO-constructed instance throws
 * {@link IllegalStateException}.</p>
 *
 * @since 2026-12-19
 */
public class ConsultationPDFCreator {

    /**
     * Image elements that were requested on a consultation letter but could not be embedded.
     */
    public enum Omission {
        LOGO,
        SIGNATURE
    }

    private final ConsultationLetterDto dtoLetter;
    private final HttpServletRequest request;
    private final OutputStream outputStream;
    private final ConsultationLetterDataAssembler.Dependencies letterDependencies;
    private final boolean dtoMode;

    /**
     * Constructs a request-free consultation letter PDF creator backed by a resolved DTO.
     *
     * @param letter ConsultationLetterDto pre-resolved consultation letter data
     * @param os     OutputStream destination stream for the generated PDF
     */
    public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os) {
        this.dtoLetter = Objects.requireNonNull(letter, "letter must not be null");
        this.outputStream = Objects.requireNonNull(os, "outputStream must not be null");
        this.request = null;
        this.letterDependencies = null;
        this.dtoMode = true;
    }

    /**
     * Constructs a request-bound consultation letter PDF creator.
     *
     * @param request            HttpServletRequest carrying consultation attributes and locale
     * @param os                 OutputStream destination stream for the generated PDF
     * @param letterDependencies Dependencies injected Spring DAOs and managers for letter assembly
     */
    public ConsultationPDFCreator(
            HttpServletRequest request, OutputStream os,
            ConsultationLetterDataAssembler.Dependencies letterDependencies) {
        this.request = request;
        this.outputStream = os;
        this.dtoLetter = null;
        this.letterDependencies = letterDependencies;
        this.dtoMode = false;
    }

    /**
     * Renders the pre-resolved {@link ConsultationLetterDto} to the output stream.
     *
     * @return Set of {@link Omission} unmodifiable set identifying any requested logo or
     *         signature that could not be embedded
     * @throws DocumentException     if PDF generation fails
     * @throws IllegalStateException if invoked on a request-constructed instance
     */
    public Set<Omission> printLetter() throws DocumentException {
        if (!dtoMode) {
            throw new IllegalStateException("printLetter() requires a ConsultationLetterDto-constructed instance");
        }
        return ConsultationLetterPdfRenderer.render(
                dtoLetter, outputStream, false, null, false, List.of());
    }

    /**
     * Loads consultation data from the bound {@link HttpServletRequest}, verifies any stored
     * signature fail-closed, and renders the consultation letter PDF.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context
     * @throws DocumentException     if signature verification fails or PDF generation fails
     * @throws IllegalStateException if invoked on a DTO-constructed instance
     */
    public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException {
        if (dtoMode) {
            throw new IllegalStateException("printPdf(LoggedInInfo) requires a request-constructed instance");
        }
        ConsultationLetterDataAssembler.AssembledLetter assembled =
                ConsultationLetterDataAssembler.assembleFromRequest(request, loggedInInfo, letterDependencies);
        ConsultationLetterPdfRenderer.render(
                assembled.letter(),
                outputStream,
                true,
                request,
                assembled.faxTransmission(),
                assembled.copyToDestinations());
    }
}
