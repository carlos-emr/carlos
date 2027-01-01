/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ConcurrentModificationException;

/**
 * Standardized refusal responses for original form actions without logging submitted values or patient identifiers.
 *
 * @since 2026-12-25
 */
public final class LegacyFormRefusal {

    private LegacyFormRefusal() {}

    /**
     * Maps a form action failure to its HTTP status and sends the error response without logging PHI.
     *
     * @param request HttpServletRequest the active servlet request
     * @param response HttpServletResponse the active servlet response
     * @param failure Exception the failure that prevented the operation
     */
    public static void reject(HttpServletRequest request, HttpServletResponse response, Exception failure) {
        int status;
        if (failure instanceof StaleFormRevisionException || failure instanceof ConcurrentModificationException) {
            if (failure instanceof StaleFormRevisionException && isLegacyEditorSave(request)) {
                request.setAttribute(RefusalNotice.KEY_ATTRIBUTE, "error.nativeForm.staleEditor");
                response.setHeader("X-Native-Reopen", "1");
            }
            status = HttpServletResponse.SC_CONFLICT;
        } else if (failure instanceof IllegalArgumentException) {
            status = HttpServletResponse.SC_BAD_REQUEST;
        } else if (failure instanceof FormStorageUnavailableException) {
            request.setAttribute("nativeFormStorageUnavailable", Boolean.TRUE);
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        } else if (failure instanceof IOException) {
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        } else {
            status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        }
        MiscUtils.getLogger().warn("Legacy form request refused (HTTP {}, {})", status,
                failure.getClass().getSimpleName());
        try {
            response.sendError(status);
        } catch (IOException _) {
            MiscUtils.getLogger().error("Could not send legacy form error response");
        }
    }

    /**
     * Refuses to print an original page. CARLOS ships no printed page of any form: it travels with the form's package, and
     * an installed package answers this address itself. Whoever reads this has not installed it.
     *
     * @param request HttpServletRequest the active servlet request
     * @param response HttpServletResponse the active servlet response
     */
    public static void withoutPrintedPage(HttpServletRequest request, HttpServletResponse response) {
        try {
            RefusalNotice.send(request, response, HttpServletResponse.SC_UNPROCESSABLE_CONTENT,
                    "error.refusal.formPrintedPageMissing", "The printed page of this form is not installed");
        } catch (IOException _) {
            MiscUtils.getLogger().error("Could not send the refusal of a form print");
        }
    }

    private static boolean isLegacyEditorSave(HttpServletRequest request) {
        if (request == null || !"POST".equals(request.getMethod())) {
            return false;
        }
        return switch (ContainerRequestPath.of(request)) {
            case "/form/SaveForm", "/form/SaveFormAndClose", "/form/AutosaveForm",
                    "/form/SubmitForm", "/form/SubmitFormAndExit" -> true;
            default -> false;
        };
    }
}
