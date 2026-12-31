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

import java.util.Arrays;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import io.github.carlos_emr.CarlosProperties;

/**
 * Lists and edits episodes, which are coded diagnoses, for users with read/write rights on both
 * the patient ({@code _demographic}) and the chart ({@code _eChart}).
 * Stored patient ownership is immutable; validation precedes managed-entity changes.
 */
@PageController
public class EpisodeController extends PageSupport {
    private static final String INVALID_PATIENT_IDENTIFIER = "Invalid patient identifier";
    private static final String DEMOGRAPHIC_NO = "demographicNo";


    private final EpisodeDao episodeDao;
    private final SecurityInfoManager securityInfoManager;

    public EpisodeController(EpisodeDao episodeDao, SecurityInfoManager securityInfoManager) {
        this.episodeDao = episodeDao;
        this.securityInfoManager = securityInfoManager;
    }

    /** Dispatches the requested episode operation, defaulting to the patient list. */
    @GetOrPostMapping("/Episode")
    @RequiresSignIn("checks _demographic and _eChart, for the patient when the request names one")
    @Outcome(name = "list", view = "/WEB-INF/jsp/episode/episodeList.jsp")
    @Outcome(name = "form", view = "/WEB-INF/jsp/episode/episodeForm.jsp")
    @Outcome(view = "/WEB-INF/jsp/episode/success.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if ("save".equals(request.getParameter("method"))) {
            return save(request, response);
        }
        if ("edit".equals(request.getParameter("method"))) {
            return edit(request, response);
        }
        return this.list(request, response);
    }

    /** Lists episodes only after validating the patient ID and the patient and chart read rights. */
    public String list(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Integer demographicNo = positiveInteger(request.getParameter(DEMOGRAPHIC_NO));
        if (demographicNo == null) return reject(response, 400, INVALID_PATIENT_IDENTIFIER);

        requirePatientAccess(request, demographicNo, "r");

        List<Episode> episodes = episodeDao.findAll(demographicNo);
        request.setAttribute("episodes", episodes);
        return "list";
    }

    /**
     * Opens an episode form after patient read authorization and stored ownership checks.
     * Links containing only episode.id authorize the patient recorded on that episode.
     */
    public String edit(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String requestedPatient = request.getParameter(DEMOGRAPHIC_NO);
        Integer demographicNo = positiveInteger(requestedPatient);
        if (requestedPatient != null && demographicNo == null) return reject(response, 400, INVALID_PATIENT_IDENTIFIER);
        if (demographicNo != null) requirePatientAccess(request, demographicNo, "r");
        String rawId = request.getParameter("episode.id");
        if (rawId != null && !rawId.isBlank()) {
            Integer id = positiveInteger(rawId);
            if (id == null) return reject(response, 400, "Invalid episode identifier");
            Episode stored = episodeDao.find(id);
            if (stored == null || (demographicNo != null && stored.getDemographicNo() != demographicNo)) {
                return reject(response, 404, "Episode not found");
            }
            // Existing list/navbar links carry only episode.id. Authorize the
            // stored patient before exposing the record through those links.
            if (demographicNo == null) {
                demographicNo = stored.getDemographicNo();
                try {
                    requirePatientAccess(request, demographicNo, "r");
                } catch (SecurityException hidden) {
                    return reject(response, 404, "Episode not found");
                }
            }
            request.setAttribute("episode", stored);
        } else if (demographicNo == null) {
            return reject(response, 400, INVALID_PATIENT_IDENTIFIER);
        }
        String[] codingSystems = CarlosProperties.getInstance().getProperty("dxResearch_coding_sys", "").split(",");
        request.setAttribute("codingSystems", Arrays.asList(codingSystems));
        request.setAttribute(DEMOGRAPHIC_NO, demographicNo.toString());
        return "form";
    }

    /**
     * Creates or updates an episode on POST with patient write access. Description,
     * status and calendar dates must be valid before copying submitted fields.
     * Existing episodes cannot move to another patient; audit ownership is server-set.
     */
    public String save(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"POST".equals(request.getMethod())) return reject(response, 405, "POST required");
        if (episode == null || episode.getDemographicNo() <= 0) return reject(response,
                400, INVALID_PATIENT_IDENTIFIER);
        requirePatientAccess(request, episode.getDemographicNo(), "w");
        String rawId = request.getParameter("episode.id");
        boolean creating = rawId == null || rawId.isBlank() || "0".equals(rawId);
        Integer id = creating ? null : positiveInteger(rawId);
        if (!creating && id == null) return reject(response, 400, "Invalid episode identifier");
        Episode stored = creating ? new Episode() : episodeDao.find(id);
        if (stored == null || (!creating && stored.getDemographicNo() != episode.getDemographicNo())) {
            return reject(response, 404, "Episode not found");
        }
        if (!validEpisode(request)) return reject(response, 400, "Check the episode description, status and dates");

        // Do not copy bound properties onto a managed entity until ownership,
        // permission and validation have all succeeded. Patient identity is immutable.
        if (creating) stored.setDemographicNo(episode.getDemographicNo());
        stored.setStartDate(episode.getStartDate());
        stored.setEndDate(episode.getEndDate());
        stored.setCode(episode.getCode());
        stored.setCodingSystem(episode.getCodingSystem());
        stored.setDescription(episode.getDescription());
        stored.setStatus(episode.getStatus());
        // The form does not carry the notes: only the page of a pregnancy, which is stored as an episode, shows them.
        stored.setLastUpdateUser(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
        if (creating) episodeDao.persist(stored);
        else episodeDao.merge(stored);
        request.setAttribute("parentAjaxId", "episode");
        return SUCCESS;
    }

    private boolean validEpisode(HttpServletRequest request) {
        if (episode.getDescription() == null || episode.getDescription().isBlank() || episode.getStartDate() == null) return false;
        if (episode.getStatus() == null || !List.of("Current", "Complete", "Deleted").contains(episode.getStatus())) return false;
        if ("Complete".equals(episode.getStatus()) && episode.getEndDate() == null) return false;
        if (episode.getEndDate() != null && episode.getEndDate().before(episode.getStartDate())) return false;
        return validDateInput(request, "episode.startDateStr", episode.getStartDateStr())
                && validDateInput(request, "episode.endDateStr", episode.getEndDateStr());
    }

    private boolean validDateInput(HttpServletRequest request, String parameter, String formatted) {
        String value = request.getParameter(parameter);
        if (value == null) return true;
        if (value.isBlank()) return formatted.isEmpty();
        try {
            return LocalDate.parse(value).toString().equals(formatted);
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private void requirePatientAccess(HttpServletRequest request, int demographicNo, String right) {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(login, "_demographic", right, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        // Reception staff hold _demographic for the patient's record; a diagnosis belongs to the chart.
        PatientRecordAccess.require(securityInfoManager, login, String.valueOf(demographicNo), "_eChart", right);
    }

    private static Integer positiveInteger(String value) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String reject(HttpServletResponse response, int status, String message) throws IOException {
        response.sendError(status, message);
        return NONE;
    }

    @FormField
    private Episode episode;

    public Episode getEpisode() {
        return episode;
    }

    public void setEpisode(Episode episode) {
        this.episode = episode;
    }
}
