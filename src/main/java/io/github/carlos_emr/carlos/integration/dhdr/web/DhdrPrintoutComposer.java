/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSearchResultViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrPrintCommand;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrHistoryPdfComposer;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrResultCacheService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.web.DhdrRequestResolver.PatientRequest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/** Prints the search that the user ran a moment ago (plan section 11.4). */
@Component
@Lazy
public class DhdrPrintoutComposer {

    private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    private final DhdrResultCacheService results;
    private final DhdrSearchResultViewModelAssembler assembler;
    private final DhdrHistoryPdfComposer pdf;

    public DhdrPrintoutComposer(DhdrResultCacheService results, DhdrSearchResultViewModelAssembler assembler,
            DhdrHistoryPdfComposer pdf) {
        this.results = results;
        this.assembler = assembler;
        this.pdf = pdf;
    }

    /**
     * @param token what the search answered with; it is good for the user who searched and the patient searched for
     * @return the PDF, or empty when the result is not held any more, or on another server
     * @throws IllegalStateException if what came out is not a PDF
     */
    Optional<byte[]> compose(PatientRequest asked, String token, LocalDate today) {
        DhdrPrintCommand command = new DhdrPrintCommand(asked.providerNo(), asked.demographicNo(), token);
        ZoneId zone = ZoneId.systemDefault();
        return results.find(command.printToken(), command.providerNo(), command.demographicNo()).map(result -> {
            var view = assembler.assemble(result, command.demographicNo(), asked.texts(), zone, today);
            var settings = asked.availability().settings();
            byte[] printed = pdf.compose(view, settings == null ? null : settings.disclaimerInfoUrl(),
                    DhdrDisplayDates.dateTime(Instant.now(), zone), asked.texts());
            if (printed == null || printed.length < PDF_SIGNATURE.length
                    || !Arrays.equals(printed, 0, PDF_SIGNATURE.length, PDF_SIGNATURE, 0, PDF_SIGNATURE.length)) {
                throw new IllegalStateException("The DHDR printout is not a PDF");
            }
            return printed;
        });
    }
}
