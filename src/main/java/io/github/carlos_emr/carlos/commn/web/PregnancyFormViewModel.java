/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * View model for the add/edit pregnancy form page ({@code WEB-INF/jsp/pregnancy/form.jsp}).
 *
 * @param demographicNo           String the authorized patient identifier
 * @param creating                boolean {@code true} for a new pregnancy, {@code false} for an existing episode
 * @param editable                boolean whether the viewer may submit changes on this screen
 * @param actionUrl               String the POST target URL built with {@link LocalAddress}
 * @param historyUrl              String the link back to the patient's pregnancy history
 * @param description             String the pregnancy type description
 * @param status                  String the existing episode status, or empty when creating
 * @param formSubmissionParameter String the duplicate-submission guard parameter name
 * @param formSubmissionToken     String the issued patient-bound submission guard token
 * @param code                    String the SNOMED pregnancy type code when creating
 * @param episodeId               String the existing episode identifier when viewing or completing
 * @param startDate               String the {@code yyyy-MM-dd} start date
 * @param endDate                 String the {@code yyyy-MM-dd} completion date
 * @param notes                   String the episode notes
 * @since 2027-01-01
 */
public record PregnancyFormViewModel(
        String demographicNo,
        boolean creating,
        boolean editable,
        String actionUrl,
        String historyUrl,
        String description,
        String status,
        String formSubmissionParameter,
        String formSubmissionToken,
        String code,
        String episodeId,
        String startDate,
        String endDate,
        String notes) {

    public PregnancyFormViewModel {
        demographicNo = nonNull(demographicNo);
        actionUrl = nonNull(actionUrl);
        historyUrl = nonNull(historyUrl);
        description = nonNull(description);
        status = nonNull(status);
        formSubmissionParameter = nonNull(formSubmissionParameter);
        formSubmissionToken = nonNull(formSubmissionToken);
        code = nonNull(code);
        episodeId = nonNull(episodeId);
        startDate = nonNull(startDate);
        endDate = nonNull(endDate);
        notes = nonNull(notes);
    }

    /**
     * Builds the view model for adding a new pregnancy episode.
     *
     * @param contextPath String the servlet context path
     * @param patient     int the authorized patient identifier
     * @param canWrite    boolean whether the viewer has write access to {@code _pregnancy}
     * @param code        String the validated pregnancy type code
     * @param description String the human-readable description for {@code code}
     * @param startDate   String the default {@code yyyy-MM-dd} start date
     * @param token       String the issued {@link FormSubmissionGuard} token
     * @return PregnancyFormViewModel ready for rendering
     */
    public static PregnancyFormViewModel forNew(
            String contextPath,
            int patient,
            boolean canWrite,
            String code,
            String description,
            String startDate,
            String token) {
        String root = nonNull(contextPath);
        return new PregnancyFormViewModel(
                Integer.toString(patient),
                true,
                canWrite,
                LocalAddress.of(root + "/PregnancyCreate").toString(),
                historyUrl(root, patient),
                description,
                "",
                FormSubmissionGuard.PARAMETER,
                token,
                code,
                "",
                startDate,
                "",
                "");
    }

    /**
     * Builds the view model for viewing or completing an existing pregnancy episode.
     *
     * @param contextPath String the servlet context path
     * @param patient     int the authorized patient identifier
     * @param canWrite    boolean whether the viewer has write access to {@code _pregnancy}
     * @param episode     Episode the authorized episode to display
     * @return PregnancyFormViewModel ready for rendering
     */
    public static PregnancyFormViewModel forEpisode(
            String contextPath, int patient, boolean canWrite, Episode episode) {
        String root = nonNull(contextPath);
        boolean editable = canWrite && "Current".equals(episode.getStatus());
        String endDate = editable && episode.getEndDate() == null
                ? LocalDate.now(ZoneId.systemDefault()).toString()
                : nonNull(episode.getEndDateStr());
        String episodeId = episode.getId() == null ? "" : episode.getId().toString();
        return new PregnancyFormViewModel(
                Integer.toString(patient),
                false,
                editable,
                LocalAddress.of(root + "/PregnancyComplete").toString(),
                historyUrl(root, patient),
                nonNull(episode.getDescription()),
                nonNull(episode.getStatus()),
                "",
                "",
                "",
                episodeId,
                nonNull(episode.getStartDateStr()),
                endDate,
                nonNull(episode.getNotes()));
    }

    private static String historyUrl(String contextPath, int patient) {
        return LocalAddress.of(contextPath + "/Pregnancy")
                .with("demographicNo", patient)
                .toString();
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
