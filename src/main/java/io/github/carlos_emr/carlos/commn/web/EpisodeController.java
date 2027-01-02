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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.commn.service.EpisodeService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lists and edits episodes, which are coded diagnoses, for users with read or write rights on both
 * the patient ({@code _demographic}) and the chart ({@code _eChart}).
 */
@Controller
@RequiresSignIn("checks _demographic and _eChart for the patient")
public class EpisodeController {
    private static final String UNREADABLE_PATIENT = "Invalid patient identifier";

    private static final Set<String> STATUSES = Set.of("Current", "Complete", "Deleted");

    private final EpisodeService episodes;
    private final SecurityInfoManager securityInfoManager;

    public EpisodeController(EpisodeService episodes, SecurityInfoManager securityInfoManager) {
        this.episodes = episodes;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping(value = "/Episode", params = "!method")
    public String list(@RequestParam Integer demographicNo, LoggedInInfo user, Model model) {
        requireAccess(user, demographicNo, SecurityInfoManager.READ);
        List<Episode> episodeList = episodes.episodes(demographicNo);
        model.addAttribute("episodes", episodeList);
        model.addAttribute("page", EpisodeListViewModel.of(episodeList));
        return "episode/episodeList";
    }

    /**
     * The form for a new episode of a patient, or for a stored one.
     *
     * @param demographicNo may be missing for a stored episode: the links in the chart and in the list name only the
     *                      episode, and the rights are then checked for the patient it belongs to
     */
    @GetMapping("/EpisodeEdit")
    public String edit(@RequestParam(required = false) Integer demographicNo, @RequestParam(required = false) Integer id,
                       LoggedInInfo user, Model model) {
        if (demographicNo != null) {
            requireAccess(user, demographicNo, SecurityInfoManager.READ);
        } else if (id == null) {
            throw refused(UNREADABLE_PATIENT);
        }
        int patient = demographicNo != null ? demographicNo : 0;
        Episode stored = null;
        if (id != null) {
            stored = episodes.find(id);
            if (stored == null || (demographicNo == null ? !isReadable(user, stored) : stored.getDemographicNo() != patient)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Episode not found");
            }
            patient = stored.getDemographicNo();
            model.addAttribute("episode", stored);
        }
        List<String> codingSystems = List.of(
                CarlosProperties.getInstance().getProperty("dxResearch_coding_sys", "").split(","));
        model.addAttribute("codingSystems", codingSystems);
        model.addAttribute("demographicNo", Integer.toString(patient));
        model.addAttribute("page", EpisodeFormViewModel.of(patient, stored, codingSystems));
        return "episode/episodeForm";
    }

    @PostMapping("/EpisodeSave")
    public String save(@ModelAttribute EpisodeForm form, LoggedInInfo user, Model model) {
        if (form.demographicNo() == null) {
            throw refused(UNREADABLE_PATIENT);
        }
        requireAccess(user, form.demographicNo(), SecurityInfoManager.WRITE);
        Integer id = form.id() == null || form.id() == 0 ? null : form.id();
        episodes.save(form.demographicNo(), id, entry(form), user.getLoggedInProviderNo());
        model.addAttribute("parentAjaxId", "episode");
        return "episode/success";
    }

    private static EpisodeService.Entry entry(EpisodeForm form) {
        LocalDate start = date(form.startDate());
        LocalDate end = date(form.endDate());
        boolean complete = "Complete".equals(form.status());
        if (form.description() == null || form.description().isBlank() || form.status() == null
                || !STATUSES.contains(form.status()) || start == null || complete && end == null
                || end != null && end.isBefore(start)) {
            throw refused("Check the episode description, status and dates");
        }
        return new EpisodeService.Entry(form.description(), form.code(), form.codingSystem(), form.status(), start, end);
    }

    private static LocalDate date(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (value.length() == "yyyy-MM-dd".length() && date.getYear() > 0) {
                return date;
            }
        } catch (DateTimeParseException _) {
            // Refused below, like a year of five digits.
        }
        throw refused("Check the episode dates");
    }

    private void requireAccess(LoggedInInfo user, int patient, String right) {
        if (patient <= 0) {
            throw refused(UNREADABLE_PATIENT);
        }
        if (!securityInfoManager.hasPrivilege(user, "_demographic", right, patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        // Reception staff hold _demographic for the patient's record; a diagnosis belongs to the chart.
        PatientRecordAccess.require(securityInfoManager, user, Integer.toString(patient), "_eChart", right);
    }

    /** Whoever may not read the patient's chart is not told that the episode exists. */
    private boolean isReadable(LoggedInInfo user, Episode stored) {
        try {
            requireAccess(user, stored.getDemographicNo(), SecurityInfoManager.READ);
            return true;
        } catch (SecurityException _) {
            return false;
        }
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
