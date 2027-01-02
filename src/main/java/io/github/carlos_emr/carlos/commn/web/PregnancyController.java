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
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.commn.service.PregnancyEpisodeService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The pregnancies of a patient in the chart: their list, and the form that records or completes one.
 *
 * <p>Reading needs {@code _eChart} and {@code _pregnancy} for the patient, writing {@code _pregnancy} with write access.</p>
 */
@Controller
@RequiresSignIn("checks _eChart and _pregnancy for the patient")
public class PregnancyController {

    private static final String LIST_ADDRESS = "/Pregnancy";
    private static final int LONGEST_NOTES = 65535;

    private final PregnancyEpisodeService pregnancies;
    private final SecurityInfoManager securityInfoManager;

    public PregnancyController(PregnancyEpisodeService pregnancies, SecurityInfoManager securityInfoManager) {
        this.pregnancies = pregnancies;
        this.securityInfoManager = securityInfoManager;
    }

    /** The page after a change as well; it then says that the pregnancy was saved. */
    @GetMapping(value = LIST_ADDRESS, params = "!method")
    public String list(HttpServletRequest request, LoggedInInfo user, Model model) {
        int patient = authorizedPatient(request, user, SecurityInfoManager.READ, model);
        boolean canWrite = Boolean.TRUE.equals(model.getAttribute("canWrite"));
        List<Episode> episodes = pregnancies.history(patient);
        model.addAttribute("episodes", episodes);
        model.addAttribute("page", PregnancyListViewModel.of(
                request.getContextPath(), patient, "true".equals(request.getParameter("saved")), canWrite, episodes));
        return "pregnancy/list";
    }

    /** Shows the form for a new pregnancy. Following or reloading the link never records one. */
    @GetMapping("/PregnancyNew")
    public String newPregnancy(@RequestParam String code, HttpServletRequest request, LoggedInInfo user, Model model) {
        int patient = authorizedPatient(request, user, SecurityInfoManager.READ, model);
        boolean canWrite = Boolean.TRUE.equals(model.getAttribute("canWrite"));
        String description = descriptionOf(code);
        String startDate = LocalDate.now(ZoneId.systemDefault()).toString();
        String token = FormSubmissionGuard.issue(requireSession(request),
                FormSubmissionGuard.Scope.PREGNANCY_CREATE, Integer.toString(patient));
        model.addAttribute("code", code);
        model.addAttribute("description", description);
        model.addAttribute("startDate", startDate);
        model.addAttribute("formSubmissionToken", token);
        model.addAttribute("page", PregnancyFormViewModel.forNew(
                request.getContextPath(), patient, canWrite, code, description, startDate, token));
        return "pregnancy/form";
    }

    /** Shows a pregnancy of this patient, a completed one without a button. */
    @GetMapping("/PregnancyEdit")
    public String edit(@RequestParam Integer episodeId, HttpServletRequest request, LoggedInInfo user, Model model) {
        int patient = authorizedPatient(request, user, SecurityInfoManager.READ, model);
        boolean canWrite = Boolean.TRUE.equals(model.getAttribute("canWrite"));
        Episode episode = pregnancies.find(patient, episodeId);
        model.addAttribute("episode", episode);
        model.addAttribute("page", PregnancyFormViewModel.forEpisode(
                request.getContextPath(), patient, canWrite, episode));
        return "pregnancy/form";
    }

    @PostMapping("/PregnancyCreate")
    public String create(@ModelAttribute PregnancyForm form, HttpServletRequest request, HttpServletResponse response,
                         LoggedInInfo user, Model model) {
        int patient = authorizedPatient(request, user, SecurityInfoManager.WRITE, model);
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(requireSession(request),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.PREGNANCY_CREATE,
                Integer.toString(patient), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> { }
            case ALREADY_SAVED -> {
                return saved(patient);
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                return "common/formSubmissionRefused";
            }
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            descriptionOf(form.code());
            LocalDate start = pastDate(form.startDate());
            requireStorable(form.notes());
            pregnancies.create(patient, form.code(), start, form.notes(), user.getLoggedInProviderNo(), () -> {
                if (claim != null) claim.storageStarted();
            });
            // The pregnancy is committed. The claim and the redirect both name this patient's list.
            if (claim != null) claim.saved(Integer.toString(patient));
            return saved(patient);
        }
    }

    @PostMapping("/PregnancyComplete")
    public String complete(@ModelAttribute PregnancyForm form, HttpServletRequest request, LoggedInInfo user, Model model) {
        int patient = authorizedPatient(request, user, SecurityInfoManager.WRITE, model);
        if (form.episodeId() == null) {
            throw refused("Invalid pregnancy identifier");
        }
        LocalDate end = pastDate(form.endDate());
        requireStorable(form.notes());
        pregnancies.complete(patient, form.episodeId(), end, form.notes(), user.getLoggedInProviderNo());
        return saved(patient);
    }

    /** The one patient that the request names, if the user has the rights for this patient. The page gets both. */
    private int authorizedPatient(HttpServletRequest request, LoggedInInfo user, String right, Model model) {
        int patient;
        try {
            patient = Integer.parseInt(EncounterPatientContext.requireDemographicNo(request));
        } catch (IllegalArgumentException _) {
            throw refused("Invalid patient identifier");
        }
        if (!securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        if (!securityInfoManager.hasPrivilege(user, "_pregnancy", right, patient)) {
            throw new SecurityException("missing required sec object (_pregnancy)");
        }
        model.addAttribute("demographicNo", Integer.toString(patient));
        model.addAttribute("canWrite", securityInfoManager.hasPrivilege(user, "_pregnancy", SecurityInfoManager.WRITE, patient));
        return patient;
    }

    private String descriptionOf(String code) {
        String description = pregnancies.describe(code);
        if (description == null) {
            throw refused("Invalid pregnancy type");
        }
        return description;
    }

    private static LocalDate pastDate(String value) {
        LocalDate date = null;
        if (value != null && value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            try {
                date = LocalDate.parse(value);
            } catch (DateTimeParseException _) {
                // A day that no calendar has is refused like any other text that is no date.
            }
        }
        if (date == null || date.getYear() < 1000 || date.isAfter(LocalDate.now(ZoneId.systemDefault()))) {
            throw refused("Check the date of the pregnancy.");
        }
        return date;
    }

    private static void requireStorable(String notes) {
        if (notes != null && notes.getBytes(StandardCharsets.UTF_8).length > LONGEST_NOTES) {
            throw refused("The notes are too long.");
        }
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private static HttpSession requireSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new SecurityException("missing session");
        }
        return session;
    }

    private static String saved(int patient) {
        return "redirect:" + LocalAddress.of(LIST_ADDRESS).with("demographicNo", patient).with("saved", "true");
    }
}
