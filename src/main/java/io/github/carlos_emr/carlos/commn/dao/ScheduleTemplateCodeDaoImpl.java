/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.config.CacheConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Repository;

@Repository
public class ScheduleTemplateCodeDaoImpl extends AbstractDaoImpl<ScheduleTemplateCode> implements ScheduleTemplateCodeDao {
    private static final String ALL_KEY = "all";
    private static final String TEMPLATE_CODES_KEY = "templateCodes";
    private static final String CODE_KEY_PREFIX = "codeChar:";

    /*
     * Reads use CacheManager directly instead of @Cacheable so cache hits can return
     * fresh entity copies. @Cacheable would return the cached entity/list instance.
     */
    private final CacheManager cacheManager;

    @Autowired
    public ScheduleTemplateCodeDaoImpl(CacheManager cacheManager) {
        super(ScheduleTemplateCode.class);
        this.cacheManager = cacheManager;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<ScheduleTemplateCode> findAll() {
        List<ScheduleTemplateCode> cached = getCachedList(ALL_KEY);
        if (cached != null) {
            return copyScheduleTemplateCodes(cached);
        }

        // In id order: the schedule pages fill a map with these, so a letter that has two rows means its
        // last one, which is the row the editor saves to (rowInForce).
        Query query = entityManager.createQuery("select s from ScheduleTemplateCode s order by s.id");
        List<ScheduleTemplateCode> results = query.getResultList();
        List<ScheduleTemplateCode> snapshot = copyScheduleTemplateCodes(results);
        List<ScheduleTemplateCode> response = copyScheduleTemplateCodes(results);
        cache().put(ALL_KEY, Collections.unmodifiableList(snapshot));
        return response;
    }

    /**
     * Returns the template code whose letter matches {@code code} exactly, case included.
     *
     * <p>Clinics give the two cases of a letter different meanings: the seed data has {@code s}
     * for 15 minutes and {@code S} for 30. The {@code scheduletemplatecode.code} column uses the
     * schema's case-insensitive collation, so the database answers {@code code = 'S'} with both
     * rows. The row with the requested case is chosen here, so that the next-appointment search
     * books the right length and the code editor's Save and Delete change only the row the user
     * named (#6920, #7346). When two rows share the same letter in the same case, the last one
     * by id is used, as on the day sheet.
     *
     * @param code the one-character template code, case-sensitive
     * @return a copy of the matching row, or {@code null} when no row has that letter in that case
     */
    @Override
    public ScheduleTemplateCode getByCode(char code) {
        String cacheKey = CODE_KEY_PREFIX + code;
        ScheduleTemplateCode cached = getCachedScheduleTemplateCode(cacheKey);
        if (cached != null) {
            return ScheduleTemplateCode.copyOf(cached);
        }

        ScheduleTemplateCode result = rowInForce(code);
        if (result == null) {
            return null;
        }
        cache().put(cacheKey, ScheduleTemplateCode.copyOf(result));
        return ScheduleTemplateCode.copyOf(result);
    }

    @Override
    public List<ScheduleTemplateCode> findTemplateCodes() {
        List<ScheduleTemplateCode> cached = getCachedList(TEMPLATE_CODES_KEY);
        if (cached != null) {
            return copyScheduleTemplateCodes(cached);
        }

        Query query = entityManager.createQuery("select s from ScheduleTemplateCode s where s.bookinglimit > 0 and s.duration <>''");

        @SuppressWarnings("unchecked")
        List<ScheduleTemplateCode> results = query.getResultList();

        List<ScheduleTemplateCode> snapshot = copyScheduleTemplateCodes(results);
        List<ScheduleTemplateCode> response = copyScheduleTemplateCodes(results);
        cache().put(TEMPLATE_CODES_KEY, Collections.unmodifiableList(snapshot));
        return response;
    }

    /**
     * Looks a code up by the first character of {@code code}, case-sensitively, as
     * {@link #getByCode(char)} does.
     *
     * @param code the template code as submitted; only its first character is used
     * @return a copy of the matching row, or {@code null} when {@code code} is empty or unmatched
     */
    @Override
    public ScheduleTemplateCode findByCode(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        return getByCode(code.charAt(0));
    }

    @Override
    public ScheduleTemplateCode findByCodeUncached(char code) {
        // Its own query: neither a cache hit nor a deferred put (see the interface).
        ScheduleTemplateCode match = rowInForce(code);
        return match == null ? null : ScheduleTemplateCode.copyOf(match);
    }

    /**
     * The row a letter means on the schedule: its own case, and its last row by id. The column
     * compares without case on MariaDB (utf8mb4_general_ci), and a letter can have more than one
     * row: the ON and BC reference data hold both A and a, M and m, S and s, and give C twice
     * (Chart Audit Rounds, then On Call Clinic). The schedule sheets fill a map from findAll() in id
     * order, so its last row is the one painted and asked about; the editor must save to that row
     * too. Both cases are asked for on every database, so the choice is made here and is the same on
     * H2 and MariaDB.
     */
    private ScheduleTemplateCode rowInForce(char code) {
        Query query = entityManager.createQuery(
                "select s from ScheduleTemplateCode s where upper(s.code) = ?1 order by s.id");
        query.setParameter(1, String.valueOf(Character.toUpperCase(code)));

        @SuppressWarnings("unchecked")
        List<ScheduleTemplateCode> results = query.getResultList();
        ScheduleTemplateCode match = null;
        for (ScheduleTemplateCode row : results) {
            if (Character.valueOf(code).equals(row.getCode())) {
                match = row;
            }
        }
        return match;
    }

    private Cache cache() {
        Cache cache = cacheManager.getCache(CacheConfig.SCHEDULE_TEMPLATE_CODES);
        if (cache == null) {
            throw new IllegalStateException("Cache not configured: " + CacheConfig.SCHEDULE_TEMPLATE_CODES);
        }
        return cache;
    }

    @SuppressWarnings("unchecked")
    private List<ScheduleTemplateCode> getCachedList(String key) {
        Cache.ValueWrapper wrapper = cache().get(key);
        return wrapper == null ? null : (List<ScheduleTemplateCode>) wrapper.get();
    }

    private ScheduleTemplateCode getCachedScheduleTemplateCode(String key) {
        Cache.ValueWrapper wrapper = cache().get(key);
        return wrapper == null ? null : (ScheduleTemplateCode) wrapper.get();
    }

    private List<ScheduleTemplateCode> copyScheduleTemplateCodes(List<ScheduleTemplateCode> source) {
        List<ScheduleTemplateCode> copies = new ArrayList<>(source.size());
        for (ScheduleTemplateCode scheduleTemplateCode : source) {
            copies.add(ScheduleTemplateCode.copyOf(scheduleTemplateCode));
        }
        return copies;
    }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override
    public void persist(AbstractModel<?> o) { super.persist(o); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override
    public void merge(AbstractModel<?> o) { super.merge(o); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override
    public void remove(AbstractModel<?> o) { super.remove(o); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override
    public boolean remove(Object id) { return super.remove(id); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override
    public ScheduleTemplateCode saveEntity(ScheduleTemplateCode entity) { return super.saveEntity(entity); }

    // batch* methods use a separate EntityManager and invoke persist/remove on it directly,
    // bypassing the Spring proxy, so @CacheEvict on persist/remove never fires through this
    // path. Override both overloads to restore eviction at the proxied boundary.
    //
    // beforeInvocation = true: AbstractDaoImpl.batchPersist commits sub-batches inside its
    // loop, so a later sub-batch failure leaves earlier sub-batches persisted to the DB.
    // Default beforeInvocation = false would skip eviction on exception, pinning stale
    // entries in the cache until TTL.
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ScheduleTemplateCode> oList) { super.batchPersist(oList); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchPersist(List<ScheduleTemplateCode> oList, int batchSize) { super.batchPersist(oList, batchSize); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ScheduleTemplateCode> oList) { super.batchRemove(oList); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override
    public void batchRemove(List<ScheduleTemplateCode> oList, int batchSize) { super.batchRemove(oList, batchSize); }

    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override public void batchPersistAtomically(List<ScheduleTemplateCode> list) { super.batchPersistAtomically(list); }
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override public void batchPersistAtomically(List<ScheduleTemplateCode> list, int size) { super.batchPersistAtomically(list, size); }
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override public void batchRemoveAtomically(List<ScheduleTemplateCode> list) { super.batchRemoveAtomically(list); }
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true)
    @Override public void batchRemoveAtomically(List<ScheduleTemplateCode> list, int size) { super.batchRemoveAtomically(list, size); }
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ScheduleTemplateCode> list) { super.batchPersistWithIndependentCommits(list); }
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchPersistWithIndependentCommits(List<ScheduleTemplateCode> list, int size) { super.batchPersistWithIndependentCommits(list, size); }
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ScheduleTemplateCode> list) { super.batchRemoveWithIndependentCommits(list); }
    @CacheEvict(value = CacheConfig.SCHEDULE_TEMPLATE_CODES, allEntries = true, beforeInvocation = true)
    @Override public void batchRemoveWithIndependentCommits(List<ScheduleTemplateCode> list, int size) { super.batchRemoveWithIndependentCommits(list, size); }
}
