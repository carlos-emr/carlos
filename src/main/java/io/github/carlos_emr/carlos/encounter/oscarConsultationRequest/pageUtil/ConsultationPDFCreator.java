/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.OutputStream;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import org.openpdf.text.DocumentException;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Facade generating formatted clinical consultation referral letter PDFs from either an
 * authenticated {@link HttpServletRequest} or a request-free {@link ConsultationLetterDto}.
 *
 * <p>Delegates request assembly to {@link ConsultationLetterAssembler} and OpenPDF layout
 * rendering to {@link ConsultationLetterRenderer}.</p>
 *
 * @since 2026-12-18
 */
public class ConsultationPDFCreator {

    /** Optional visual assets that could not be embedded when rendering a DTO letter. */
    public enum Omission {
        SIGNATURE,
        LOGO
    }

    private final HttpServletRequest request;
    private final ConsultationLetterDto letter;
    private final OutputStream outputStream;

    /**
     * Constructs a creator bound to an HTTP consultation request.
     *
     * @param request HTTP request carrying consultation identifiers and attributes
     * @param os      destination PDF stream
     */
    public ConsultationPDFCreator(HttpServletRequest request, OutputStream os) {
        this.request = Objects.requireNonNull(request, "request must not be null");
        this.letter = null;
        this.outputStream = Objects.requireNonNull(os, "outputStream must not be null");
    }

    /**
     * Constructs a request-free creator bound to a pre-resolved {@link ConsultationLetterDto}.
     *
     * @param letter pre-resolved consultation letter data
     * @param os     destination PDF stream
     */
    public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os) {
        this.request = null;
        this.letter = Objects.requireNonNull(letter, "letter must not be null");
        this.outputStream = Objects.requireNonNull(os, "outputStream must not be null");
    }

    /**
     * Renders the consultation letter from the request-bound constructor.
     *
     * @param loggedInInfo authenticated user context
     * @throws IllegalStateException if invoked on a DTO-constructed instance
     * @throws DocumentException     if consultation or signature rendering fails
     */
    public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException {
        if (request == null) {
            throw new IllegalStateException("printPdf(LoggedInInfo) requires a request-constructed ConsultationPDFCreator");
        }
        ConsultationLetterAssembler.AssembledLetter assembled =
                ConsultationLetterAssembler.assembleFromRequest(request, loggedInInfo);
        try {
            ConsultationLetterRenderer.render(
                    assembled.letter(),
                    outputStream,
                    true,
                    assembled.faxContext(),
                    assembled.faxCopyRecipients());
        } catch (DocumentException ex) {
            if (ConsultationLetterAssembler.SIGNATURE_ERROR_MESSAGE.equals(ex.getMessage())) {
                request.setAttribute("errorMessage", ConsultationLetterAssembler.SIGNATURE_ERROR_MESSAGE);
            }
            throw ex;
        }
    }

    /**
     * Renders the consultation letter from the request-free DTO constructor.
     *
     * @return unmodifiable set of requested visual assets that could not be embedded
     * @throws IllegalStateException if invoked on a request-constructed instance
     * @throws DocumentException     if PDF generation fails
     */
    public Set<Omission> printLetter() throws DocumentException {
        if (letter == null) {
            throw new IllegalStateException("printLetter() requires a DTO-constructed ConsultationPDFCreator");
        }
        return ConsultationLetterRenderer.render(letter, outputStream, false, false, List.of());
    }
}
