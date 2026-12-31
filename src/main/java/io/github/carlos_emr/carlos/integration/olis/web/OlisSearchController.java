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
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.model.OlisRequestNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The page on which a clinician searches OLIS for the results of a patient, the lookup of its code filters and the way
 * back from ONE ID.
 *
 * @since 2026-12-20
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OlisSearchController {

    /** The most codes that one list shows; the DAOs of the code lists answer no more than this. */
    static final int MAX_LISTED_CODES = 200;

    private static final int RESUME_MAX_AGE_MINUTES = 15;

    private final SecurityInfoManager rights;
    private final OlisFeatureAvailability availability;
    private final OlisRequestResolver requests;
    private final DemographicDao patients;
    // Created on first use, because not every clinic has OLIS: each is asked for by the request that needs it.
    private final ObjectProvider<OlisNomenclatureLoaderService> codeLists;
    private final ObjectProvider<PcoiFramePolicyResolver> framePolicy;

    public OlisSearchController(SecurityInfoManager rights, OlisFeatureAvailability availability,
            OlisRequestResolver requests, DemographicDao patients,
            ObjectProvider<OlisNomenclatureLoaderService> codeLists,
            @Qualifier("pcoiFramePolicyResolver") ObjectProvider<PcoiFramePolicyResolver> framePolicy) {
        this.rights = rights;
        this.availability = availability;
        this.requests = requests;
        this.patients = patients;
        this.codeLists = codeLists;
        this.framePolicy = framePolicy;
    }

    /** The search page, with the patient of the request if it names one. The consent viewlet may be framed in it. */
    @GetMapping("/olis/search")
    @RequiresSignIn("checks _lab, _olis and _demographic, for the patient when the request names one")
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        var asked = requests.clinical(request, user, "r");
        Integer demographicNo = asked.demographicNo();
        Demographic patient = demographicNo == null ? null : patients.getDemographicById(demographicNo);
        List<String> frameOrigins = framePolicy.getObject().frameOrigins();
        OlisWebReplies.applySensitiveHeaders(response);
        OlisWebReplies.applyPagePolicy(request, response, frameOrigins);
        List<OlisRequestNomenclature> requestCodes = codeLists.getObject().searchRequestCodes("", MAX_LISTED_CODES);
        List<OlisResultNomenclature> resultCodes = codeLists.getObject().searchResultCodes("", MAX_LISTED_CODES);
        model.addAttribute("olisFhirEnabled", asked.config().isFhirEnabled());
        model.addAttribute("olisHl7SoapEnabled",
                availability.isHl7TransportOffered() && asked.config().isHl7SoapEnabled());
        model.addAttribute("olisPatient", patient);
        model.addAttribute("olisPatientBirthDate", formatIsoBirthDate(patient));
        model.addAttribute("olisDemographicNo", demographicNo);
        model.addAttribute("olisCanImport", rights.hasPrivilege(user, OlisPrivileges.LAB, "w",
                demographicNo == null ? null : demographicNo.toString()));
        model.addAttribute("olisRequestCodes", requestCodes);
        model.addAttribute("olisResultCodes", resultCodes);
        model.addAttribute("olisRequestCodesShortened", requestCodes.size() >= MAX_LISTED_CODES);
        model.addAttribute("olisResultCodesShortened", resultCodes.size() >= MAX_LISTED_CODES);
        model.addAttribute("olisFrameOrigins", frameOrigins);
        return "olis/search";
    }

    /**
     * Where ONE ID returns a window that connected again from the search page. It reads nothing about a patient: the
     * window keeps a note of its own, which sends it back to its search.
     */
    @GetMapping("/olis/resume")
    @RequiresPrivilege("_lab")
    public String resume(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Locale locale,
            Model model) {
        requests.withoutPatient(user);
        OlisWebReplies.applySensitiveHeaders(response);
        OlisWebReplies.applyPagePolicy(request, response, List.of());
        model.addAttribute("olisLocale", locale);
        model.addAttribute("olisSearchPath", request.getContextPath() + "/olis/search");
        model.addAttribute("olisMaxAgeMinutes", RESUME_MAX_AGE_MINUTES);
        return "olis/resume";
    }

    /**
     * Looks up active test codes by a part of their name or code, for the filters of the search page, which can list
     * only the first of them. Answers {@code {"ok":true,"codes":[{"code":...,"name":...}],"shortened":false}} from the
     * code lists alone.
     *
     * @param table {@code REQUEST} or {@code RESULT}
     */
    @GetMapping("/olis/codes")
    @RequiresPrivilege("_lab")
    public void findCodes(HttpServletResponse response, LoggedInInfo user, @RequestParam(required = false) String table,
            @RequestParam(defaultValue = "") String query) throws IOException {
        requests.withoutPatient(user);
        List<Map<String, String>> codes = switch (Objects.requireNonNullElse(table, "")) {
            case "REQUEST" -> codeLists.getObject().searchRequestCodes(query, MAX_LISTED_CODES).stream()
                    .map(entry -> Map.of("code", entry.getCode(), "name", entry.getName())).toList();
            case "RESULT" -> codeLists.getObject().searchResultCodes(query, MAX_LISTED_CODES).stream()
                    .map(entry -> Map.of("code", entry.getCode(), "name", entry.getName())).toList();
            default -> null;
        };
        if (codes == null) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "UNKNOWN_TABLE"));
            return;
        }
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK,
                Map.of("ok", true, "codes", codes, "shortened", codes.size() >= MAX_LISTED_CODES));
    }

    private static String formatIsoBirthDate(Demographic patient) {
        if (patient == null || patient.getYearOfBirth() == null
                || patient.getMonthOfBirth() == null || patient.getDateOfBirth() == null) {
            return "";
        }
        String year = patient.getYearOfBirth().trim();
        String month = patient.getMonthOfBirth().trim();
        String day = patient.getDateOfBirth().trim();
        if (year.length() != 4 || month.isEmpty() || day.isEmpty()) {
            return "";
        }
        String paddedMonth = month.length() == 1 ? "0" + month : month;
        String paddedDay = day.length() == 1 ? "0" + day : day;
        return year + "-" + paddedMonth + "-" + paddedDay;
    }
}
