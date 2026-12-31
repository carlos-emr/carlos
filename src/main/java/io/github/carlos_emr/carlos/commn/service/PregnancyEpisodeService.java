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
 * Modifications by CARLOS Contributors, 2026: rewritten from Pregnancy2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.model.Episode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.http.HttpStatus;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The pregnancies of a patient. Each is an episode with one of four codes; a patient has one current pregnancy at most.
 *
 * <p>The caller has checked the rights for the patient. Every method takes the patient and never touches an episode of
 * another one.</p>
 *
 * @since 2026-12-31
 */
@Service
public class PregnancyEpisodeService {
    /** The status of a pregnancy that is not over. */
    private static final String CURRENT = "Current";

    private static final String CODING_SYSTEM = "SnomedCore";
    private static final Map<String, String> TYPES = Map.of(
            "72892002", "Normal", "47200007", "High Risk", "16356006", "Multiple", "34801009", "Ectopic");

    private final EpisodeDao episodeDao;
    private final PlatformTransactionManager transactionManager;
    private final EntityManagerFactory entityManagerFactory;

    public PregnancyEpisodeService(EpisodeDao episodeDao, PlatformTransactionManager transactionManager,
                                   EntityManagerFactory entityManagerFactory) {
        this.episodeDao = episodeDao;
        this.transactionManager = transactionManager;
        this.entityManagerFactory = entityManagerFactory;
    }

    /** @return the description of a type of pregnancy, or {@code null} for a code that is none */
    public String describe(String code) {
        return code == null ? null : TYPES.get(code);
    }

    /** @return the current pregnancy first, then the completed ones */
    public List<Episode> history(int patient) {
        List<Episode> episodes = new ArrayList<>(episodeDao.findCurrentByCodeTypeAndCodes(patient, CODING_SYSTEM, TYPES.keySet()));
        episodes.addAll(episodeDao.findCompletedByCodeTypeAndCodes(patient, CODING_SYSTEM, TYPES.keySet()));
        return episodes;
    }

    /** @throws ResponseStatusException 404 if the patient has no such pregnancy */
    public Episode find(int patient, int id) {
        return pregnancyOf(patient, episodeDao.find(id));
    }

    /**
     * Records a new current pregnancy. The change is committed when this method returns.
     *
     * @param beforeWriting told once nothing more can refuse the pregnancy, just before it is stored
     * @throws ResponseStatusException 409 if the patient has a current pregnancy, 404 if there is no such patient
     */
    public void create(int patient, String code, LocalDate start, String notes, String provider, Runnable beforeWriting) {
        inPatientTransaction(patient, em -> {
            if (!em.createQuery("SELECT e FROM Episode e WHERE e.demographicNo=:patient "
                            + "AND e.status='Current' AND e.codingSystem=:system AND e.code IN :codes", Episode.class)
                    .setParameter("patient", patient).setParameter("system", CODING_SYSTEM)
                    .setParameter("codes", TYPES.keySet()).setMaxResults(1).getResultList().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A current pregnancy already exists.");
            }
            Episode episode = new Episode();
            episode.setDemographicNo(patient);
            episode.setCode(code);
            episode.setCodingSystem(CODING_SYSTEM);
            episode.setDescription(TYPES.get(code));
            episode.setStatus(CURRENT);
            episode.setStartDate(asDate(start));
            episode.setNotes(notes == null ? "" : notes);
            episode.setLastUpdateUser(provider);
            beforeWriting.run();
            em.persist(episode);
            em.flush();
        });
    }

    /**
     * Completes the current pregnancy. The change is committed when this method returns.
     *
     * @throws ResponseStatusException 404 if the patient has no such pregnancy, 409 if it is complete already, 400 if it
     *                                 would end before it started
     */
    public void complete(int patient, int id, LocalDate end, String notes, String provider) {
        inPatientTransaction(patient, em -> {
            Episode episode = pregnancyOf(patient, em.find(Episode.class, id, LockModeType.PESSIMISTIC_WRITE));
            if (!CURRENT.equals(episode.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This pregnancy is already complete.");
            }
            if (episode.getStartDate() == null || end.isBefore(LocalDate.parse(episode.getStartDateStr()))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Completion date cannot precede the start date.");
            }
            episode.setStatus("Complete");
            episode.setEndDate(asDate(end));
            episode.setNotes(notes == null ? "" : notes);
            episode.setLastUpdateUser(provider);
            em.flush();
        });
    }

    private void inPatientTransaction(int patient, Consumer<EntityManager> change) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            EntityManager em = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory);
            if (em == null) throw new IllegalStateException("Pregnancy transaction has no entity manager");
            // Lock an existing row even for the first pregnancy: locking an empty Episode
            // query cannot serialize concurrent creates. The same lock orders completion.
            // Loading Demographic invokes legacy property getters that can dirty null fields.
            // A scalar, parameterized row lock establishes ownership/existence without hydration.
            if (em.createNativeQuery("SELECT demographic_no FROM demographic WHERE demographic_no=:patient FOR UPDATE")
                    .setParameter("patient", patient).getResultList().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found");
            }
            change.accept(em);
        });
    }

    private static Episode pregnancyOf(int patient, Episode episode) {
        if (episode != null && episode.getDemographicNo() == patient
                && CODING_SYSTEM.equals(episode.getCodingSystem()) && TYPES.containsKey(episode.getCode())
                && (CURRENT.equals(episode.getStatus()) || "Complete".equals(episode.getStatus()))) {
            return episode;
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pregnancy not found");
    }

    private static Date asDate(LocalDate date) {
        return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
