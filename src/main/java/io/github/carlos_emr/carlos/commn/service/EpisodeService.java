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
 * Modifications by CARLOS Contributors, 2026: rewritten from Episode2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.model.Episode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The episodes of a patient: coded diagnoses with a beginning, an end and a status.
 *
 * <p>The caller has checked the rights for the patient. An episode never moves to another patient.</p>
 *
 * @since 2026-12-31
 */
@Service
public class EpisodeService {

    /** What a user may say about an episode; the rest of the row is not on the page. */
    public record Entry(String description, String code, String codingSystem, String status, LocalDate start, LocalDate end) {
    }

    private final EpisodeDao episodeDao;

    public EpisodeService(EpisodeDao episodeDao) {
        this.episodeDao = episodeDao;
    }

    public List<Episode> episodes(int patient) {
        return episodeDao.findAll(patient);
    }

    /** @return {@code null} if there is no such episode */
    public Episode find(int id) {
        return episodeDao.find(id);
    }

    /**
     * Stores a new episode or changes one. The notes of a stored one stay: a pregnancy keeps its notes in this row, and
     * the page for episodes does not show them.
     *
     * @param id {@code null} for a new episode
     * @throws ResponseStatusException 404 if the patient has no such episode
     */
    @Transactional
    public void save(int patient, Integer id, Entry entry, String provider) {
        // The whole row is written back: locked before it is read, it keeps the notes that a colleague is just saving.
        Episode episode = id == null ? new Episode() : episodeDao.findForUpdate(id);
        if (episode == null || id != null && episode.getDemographicNo() != patient) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Episode not found");
        }
        episode.setDemographicNo(patient);
        episode.setDescription(entry.description());
        episode.setCode(entry.code());
        episode.setCodingSystem(entry.codingSystem());
        episode.setStatus(entry.status());
        episode.setStartDate(asDate(entry.start()));
        episode.setEndDate(asDate(entry.end()));
        episode.setLastUpdateUser(provider);
        if (id == null) {
            episodeDao.persist(episode);
        } else {
            episodeDao.merge(episode);
        }
    }

    private static Date asDate(LocalDate date) {
        return date == null ? null : Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
