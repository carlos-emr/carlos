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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Runs the search of the OLIS page. The answer is always JSON.
 *
 * @since 2026-12-20
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OlisQueryController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OlisRequestResolver requests;
    private final OlisFeatureAvailability availability;
    // Created on first use, because not every clinic has OLIS.
    private final ObjectProvider<OlisPatientSearchService> searches;

    public OlisQueryController(OlisRequestResolver requests, OlisFeatureAvailability availability,
            ObjectProvider<OlisPatientSearchService> searches) {
        this.requests = requests;
        this.availability = availability;
        this.searches = searches;
    }

    /**
     * Searches over FHIR, or over HL7 where this release offers it. A search over anything else is refused before
     * something is sent or logged.
     */
    @PostMapping("/olis/query")
    @RequiresSignIn("checks _lab, _olis and _demographic, for the patient when the request names one")
    public void query(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Locale locale,
            @ModelAttribute OlisQueryForm form) throws IOException {
        var asked = requests.clinical(request, user, "r");
        String transport = StringUtils.trimToEmpty(form.transport()).toUpperCase(Locale.ROOT);
        boolean overHl7 = "HL7_SOAP".equals(transport) && availability.isHl7TransportOffered();
        if (!overHl7 && !transport.isEmpty() && !"FHIR_R4".equals(transport)) {
            throw new OlisRefusedException(HttpStatus.BAD_REQUEST, "TRANSPORT_NOT_OFFERED",
                    LocaleUtils.getMessage(locale, "olis.search.transport.notOffered"));
        }
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, overHl7
                ? searches.getObject().searchOverHl7(asked, form, request, locale)
                : searches.getObject().searchOverFhir(asked, form, request, locale));
    }

    @ExceptionHandler
    public void refuse(OlisRefusedException refused, HttpServletResponse response) throws IOException {
        refused.answer(response);
    }

    /** Says what is wrong with the question. The texts are those of CARLOS. */
    @ExceptionHandler
    public void explain(OlisValidationException invalid, HttpServletResponse response) throws IOException {
        new OlisRefusedException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", invalid.getMessage()).answer(response);
    }

    /** Says that the answer of OLIS cannot be read. The texts are those of CARLOS. */
    @ExceptionHandler
    public void explain(OlisParseException unreadable, HttpServletResponse response) throws IOException {
        new OlisRefusedException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", unreadable.getMessage()).answer(response);
    }

    @ExceptionHandler
    public void reportOutage(OlisTransportException failed, HttpServletResponse response) throws IOException {
        LOGGER.warn("OLIS query transport error: category={}", failed.getErrorCategory());
        new OlisRefusedException(HttpStatus.BAD_GATEWAY, failed.getErrorCategory(),
                "OLIS query could not be completed due to a transport error.").answer(response);
    }
}
