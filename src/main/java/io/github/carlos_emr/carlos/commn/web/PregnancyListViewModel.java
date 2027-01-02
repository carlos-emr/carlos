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
import java.util.List;

/**
 * View model for the patient pregnancy history page ({@code WEB-INF/jsp/pregnancy/list.jsp}).
 *
 * @param demographicNo String the authorized patient identifier
 * @param saved         boolean whether the page follows a completed create or complete POST/redirect/GET
 * @param canWrite      boolean whether the viewer holds write access to {@code _pregnancy} for this patient
 * @param addChoices    List&lt;AddChoice&gt; pregnancy types offered when {@code canWrite} is {@code true}
 * @param episodes      List&lt;EpisodeRow&gt; recorded pregnancy episodes, current first
 * @since 2027-01-01
 */
public record PregnancyListViewModel(
        String demographicNo,
        boolean saved,
        boolean canWrite,
        List<AddChoice> addChoices,
        List<EpisodeRow> episodes) {

    private static final List<String[]> PREGNANCY_TYPES = List.of(
            new String[]{"72892002", "Normal"},
            new String[]{"47200007", "High Risk"},
            new String[]{"16356006", "Multiple"},
            new String[]{"34801009", "Ectopic"});

    public PregnancyListViewModel {
        demographicNo = nonNull(demographicNo);
        addChoices = List.copyOf(addChoices);
        episodes = List.copyOf(episodes);
    }

    /**
     * Builds the immutable list view model for an authorized patient.
     *
     * @param contextPath String the servlet context path
     * @param patient     int the authorized patient identifier
     * @param saved       boolean whether the save confirmation notice should be displayed
     * @param canWrite    boolean whether new pregnancy links should be offered
     * @param episodes    List&lt;Episode&gt; the patient's pregnancy episodes
     * @return PregnancyListViewModel ready for rendering
     */
    public static PregnancyListViewModel of(
            String contextPath, int patient, boolean saved, boolean canWrite, List<Episode> episodes) {
        String root = nonNull(contextPath);
        String patientId = Integer.toString(patient);
        List<AddChoice> choices = canWrite
                ? PREGNANCY_TYPES.stream()
                        .map(type -> new AddChoice(
                                type[0],
                                type[1],
                                LocalAddress.of(root + "/PregnancyNew")
                                        .with("demographicNo", patient)
                                        .with("code", type[0])
                                        .toString()))
                        .toList()
                : List.of();
        List<EpisodeRow> rows = episodes == null ? List.of() : episodes.stream()
                .map(episode -> {
                    String episodeId = episode.getId() == null ? "" : episode.getId().toString();
                    String editUrl = LocalAddress.of(root + "/PregnancyEdit")
                            .with("demographicNo", patient)
                            .with("episodeId", episode.getId())
                            .toString();
                    return new EpisodeRow(
                            episodeId,
                            nonNull(episode.getDescription()),
                            nonNull(episode.getStatus()),
                            nonNull(episode.getStartDateStr()),
                            nonNull(episode.getEndDateStr()),
                            editUrl);
                })
                .toList();
        return new PregnancyListViewModel(patientId, saved, canWrite, choices, rows);
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * A link to open the new-pregnancy form for one SNOMED pregnancy type.
     *
     * @param code  String the SNOMED code
     * @param label String the display label
     * @param url   String the context-relative URL built with {@link LocalAddress}
     */
    public record AddChoice(String code, String label, String url) { }

    /**
     * One row in the pregnancy history table.
     *
     * @param id          String the episode identifier for {@code data-episode-id}
     * @param description String the pregnancy type description
     * @param status      String the episode status
     * @param startDate   String the formatted start date
     * @param endDate     String the formatted completion date
     * @param url         String the context-relative edit/view URL built with {@link LocalAddress}
     */
    public record EpisodeRow(
            String id, String description, String status, String startDate, String endDate, String url) { }
}
