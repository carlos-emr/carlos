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

import java.text.SimpleDateFormat;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.Episode;

/**
 * Immutable page model for {@code episode/episodeList.jsp}.
 *
 * @param rows List&lt;Row&gt; formatted episode entries
 * @since 2027-01-01
 */
public record EpisodeListViewModel(List<Row> rows) {

    /** Copies the rows list defensively. */
    public EpisodeListViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * Converts episode entities into immutable display rows with {@code yyyy-MM-dd} dates.
     *
     * @param episodes List&lt;Episode&gt; episodes to display
     * @return EpisodeListViewModel populated for rendering
     */
    public static EpisodeListViewModel of(List<Episode> episodes) {
        SimpleDateFormat dateFormatter = new SimpleDateFormat("yyyy-MM-dd");
        List<Row> rows = episodes.stream()
                .map(episode -> new Row(
                        episode.getId() == null ? "" : episode.getId().toString(),
                        StringUtils.defaultString(episode.getDescription()),
                        episode.getStartDate() != null ? dateFormatter.format(episode.getStartDate()) : "",
                        episode.getEndDate() != null ? dateFormatter.format(episode.getEndDate()) : "",
                        StringUtils.defaultString(episode.getCode()),
                        StringUtils.defaultString(episode.getCodingSystem()),
                        StringUtils.defaultString(episode.getStatus())))
                .toList();
        return new EpisodeListViewModel(rows);
    }

    /**
     * One formatted episode table row.
     *
     * @param id           String episode ID
     * @param description  String episode description
     * @param startDate    String formatted start date
     * @param endDate      String formatted end date
     * @param code         String diagnosis code
     * @param codingSystem String diagnosis coding system
     * @param status       String episode status
     */
    public record Row(
            String id,
            String description,
            String startDate,
            String endDate,
            String code,
            String codingSystem,
            String status) {
    }
}
