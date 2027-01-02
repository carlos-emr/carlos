/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.Episode;

/**
 * Immutable page model for {@code episode/episodeForm.jsp}.
 *
 * @param demographicNo String patient demographic number
 * @param episodeId     String episode ID, or empty for a new episode
 * @param code          String diagnosis code
 * @param description   String episode description
 * @param codingSystem  String saved coding system (empty for new episodes)
 * @param startDate     String start date formatted as {@code yyyy-MM-dd}
 * @param endDate       String end date formatted as {@code yyyy-MM-dd}
 * @param status        String episode status (defaults to {@code Current})
 * @param codingSystems List&lt;String&gt; active coding systems plus any historical saved coding system
 * @since 2027-01-01
 */
public record EpisodeFormViewModel(
        String demographicNo,
        String episodeId,
        String code,
        String description,
        String codingSystem,
        String startDate,
        String endDate,
        String status,
        List<String> codingSystems) {

    /** Copies the coding systems list defensively. */
    public EpisodeFormViewModel {
        codingSystems = List.copyOf(codingSystems);
    }

    /**
     * Builds the form view model for a new or existing episode.
     *
     * @param demographicNo int authorized patient demographic number
     * @param episode       Episode stored record or {@code null} for creation
     * @param activeSystems List&lt;String&gt; active diagnosis coding systems
     * @return EpisodeFormViewModel ready for rendering
     */
    public static EpisodeFormViewModel of(int demographicNo, Episode episode, List<String> activeSystems) {
        List<String> systems = new ArrayList<>(activeSystems);
        if (episode == null) {
            return new EpisodeFormViewModel(
                    Integer.toString(demographicNo), "", "", "", "", "", "", "Current", systems);
        }
        String savedSystem = StringUtils.defaultString(episode.getCodingSystem());
        if (!savedSystem.isEmpty() && !systems.contains(savedSystem)) {
            systems.add(savedSystem);
        }
        String status = StringUtils.defaultIfEmpty(episode.getStatus(), "Current");
        return new EpisodeFormViewModel(
                Integer.toString(episode.getDemographicNo()),
                episode.getId() == null ? "" : episode.getId().toString(),
                StringUtils.defaultString(episode.getCode()),
                StringUtils.defaultString(episode.getDescription()),
                savedSystem,
                StringUtils.defaultString(episode.getStartDateStr()),
                StringUtils.defaultString(episode.getEndDateStr()),
                status,
                systems);
    }
}
