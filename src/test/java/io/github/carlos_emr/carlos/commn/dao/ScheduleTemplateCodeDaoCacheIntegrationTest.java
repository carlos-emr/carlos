/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import com.github.benmanes.caffeine.cache.Cache;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@DisplayName("ScheduleTemplateCodeDao cache invalidation")
@Tag("integration")
@Tag("dao")
@Tag("cache")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ScheduleTemplateCodeDaoCacheIntegrationTest extends CarlosTestBase {

    private static final String CACHE_NAME = CacheConfig.SCHEDULE_TEMPLATE_CODES;

    @Autowired
    private ScheduleTemplateCodeDao scheduleTemplateCodeDao;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final char[] TEST_CODES = {
            '!', '#', '$', '%', '&', '*', '+', '-', '/', ':', ';', '<', '=', '>', '?', '@', '^', '_', '~'
    };

    private final List<Integer> idsToCleanUp = new ArrayList<>();
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUpTransactionsAndCaches() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        clearCache();
    }

    @AfterEach
    void cleanUpCommittedRows() {
        clearCache();
        for (Integer id : idsToCleanUp) {
            transactionTemplate.executeWithoutResult(status -> {
                ScheduleTemplateCode entity = scheduleTemplateCodeDao.find(id);
                if (entity != null) {
                    scheduleTemplateCodeDao.remove(entity);
                }
            });
        }
    }

    @Test
    @DisplayName("should cache code lookup results when called")
    void shouldCacheCodeLookupResults_whenCalled() {
        char code = nextUnusedCode();
        Integer insertedId = transactionTemplate.execute(status -> {
            ScheduleTemplateCode entity = buildScheduleTemplateCode(code);
            scheduleTemplateCodeDao.persist(entity);
            idsToCleanUp.add(entity.getId());
            return entity.getId();
        });

        ScheduleTemplateCode cached = transactionTemplate.execute(status -> scheduleTemplateCodeDao.getByCode(code));
        ScheduleTemplateCode secondLookup = transactionTemplate.execute(status -> scheduleTemplateCodeDao.getByCode(code));

        assertThat(cached)
                .as("getByCode should return the schedule template code inserted by this test")
                .isNotNull();
        assertThat(cached.getId()).isEqualTo(insertedId);
        assertThat(cacheEntryCount())
                .as("getByCode should populate scheduleTemplateCodes cache")
                .isPositive();
        assertThat(secondLookup)
                .as("second getByCode call should return a defensive copy of the cached data")
                .isNotSameAs(cached);
        assertThat(secondLookup.getId()).isEqualTo(insertedId);

        cached.setDescription("mutated-local-copy");
        ScheduleTemplateCode thirdLookup = transactionTemplate.execute(status -> scheduleTemplateCodeDao.getByCode(code));
        assertThat(thirdLookup.getDescription())
                .as("mutating one returned entity instance must not corrupt cached scheduleTemplateCodes state")
                .isEqualTo("cache test");
    }

    @Test
    @DisplayName("should evict scheduleTemplateCodes cache when persist commits")
    void shouldEvictScheduleTemplateCodesCache_whenPersistCommits() {
        char cachedCode = nextUnusedCode();
        transactionTemplate.executeWithoutResult(status -> {
            ScheduleTemplateCode entity = buildScheduleTemplateCode(cachedCode);
            scheduleTemplateCodeDao.persist(entity);
            idsToCleanUp.add(entity.getId());
        });
        char mutationCode = nextUnusedCodeExcept(cachedCode);

        clearCache();
        transactionTemplate.executeWithoutResult(status -> {
            scheduleTemplateCodeDao.findAll();
            scheduleTemplateCodeDao.getByCode(cachedCode);
            scheduleTemplateCodeDao.findTemplateCodes();
        });
        assertThat(cacheEntryCount())
                .as("test should seed multiple scheduleTemplateCodes cache keys before mutation")
                .isGreaterThanOrEqualTo(3);

        transactionTemplate.executeWithoutResult(status -> {
            ScheduleTemplateCode entity = buildScheduleTemplateCode(mutationCode);
            scheduleTemplateCodeDao.persist(entity);
            idsToCleanUp.add(entity.getId());
        });

        assertThat(cacheEntryCount())
                .as("persist must evict scheduleTemplateCodes cache after commit")
                .isZero();
    }

    @Test
    @DisplayName("should read the stored row past an older cached copy, and leave the cache as it was")
    void shouldReadStoredRow_whenCacheHoldsOlderCopy() {
        char code = persistCode();
        transactionTemplate.execute(status -> scheduleTemplateCodeDao.getByCode(code));
        long cachedEntries = cacheEntryCount();
        // A change the DAO's eviction never saw, as a save through another server on the same
        // database would be: this server's cached copy stays the older one.
        transactionTemplate.executeWithoutResult(status -> entityManager
                .createQuery("update ScheduleTemplateCode s set s.confirm = ?1 where s.code = ?2")
                .setParameter(1, "Yes").setParameter(2, code).executeUpdate());

        ScheduleTemplateCode stored = transactionTemplate.execute(
                status -> scheduleTemplateCodeDao.findByCodeUncached(code));
        ScheduleTemplateCode cached = transactionTemplate.execute(status -> scheduleTemplateCodeDao.getByCode(code));

        assertThat(stored.getConfirm()).as("the uncached read sees the stored rule").isEqualTo("Yes");
        assertThat(cached.getConfirm()).as("the cache still holds the older copy").isNotEqualTo("Yes");
        assertThat(cacheEntryCount()).as("the uncached read neither adds nor drops cache entries")
                .isEqualTo(cachedEntries);
    }

    @Test
    @DisplayName("should not fill the cache when read inside a transaction")
    void shouldNotFillCache_whenReadInsideTransaction() {
        char code = persistCode();
        clearCache();

        ScheduleTemplateCode read = transactionTemplate.execute(
                status -> scheduleTemplateCodeDao.findByCodeUncached(code));

        assertThat(read).isNotNull();
        assertThat(read.getCode()).isEqualTo(code);
        assertThat(cacheEntryCount())
                .as("a transactional reader must not leave a put to land after a later save's eviction")
                .isZero();
    }

    @Test
    @DisplayName("should return a detached copy, so a change to it is never stored")
    void shouldReturnDetachedCopy_forUncachedRead() {
        char code = persistCode();

        transactionTemplate.executeWithoutResult(
                status -> scheduleTemplateCodeDao.findByCodeUncached(code).setDescription("FAKE changed copy"));

        assertThat(transactionTemplate.execute(status -> scheduleTemplateCodeDao.findByCodeUncached(code))
                .getDescription()).isEqualTo("cache test");
    }

    @Test
    @DisplayName("should find nothing for a letter no code has")
    void shouldReturnNull_forUnusedLetter() {
        char unused = nextUnusedCode();

        ScheduleTemplateCode found = transactionTemplate.execute(
                status -> scheduleTemplateCodeDao.findByCodeUncached(unused));

        assertThat(found).isNull();
    }

    /** The two lookups by letter: the editor's, through the cache, and the move check's, past it. */
    private ScheduleTemplateCode lookUp(boolean cached, char code) {
        return transactionTemplate.execute(status -> cached ? scheduleTemplateCodeDao.getByCode(code)
                : scheduleTemplateCodeDao.findByCodeUncached(code));
    }

    @ParameterizedTest(name = "cached={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should return the last row of a letter that has two, as the schedule sheets do")
    void shouldReturnLastRow_whenLetterHasTwoRows(boolean cached) {
        // The ON and BC reference data give C twice: Chart Audit Rounds, then On Call Clinic.
        char code = nextUnusedCode();
        persistCode(code, "FAKE first row", "No");
        persistCode(code, "FAKE second row", "Onc");

        ScheduleTemplateCode found = lookUp(cached, code);

        assertThat(found.getDescription()).isEqualTo("FAKE second row");
        assertThat(found.getConfirm()).isEqualTo("Onc");
    }

    @ParameterizedTest(name = "cached={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should match the letter's own case when the other case has a row")
    void shouldMatchOwnCase_whenOtherCaseHasRow(boolean cached) {
        // MariaDB's code column compares without case; the letter must still mean its own case.
        char upper = nextUnusedLetter();
        char lower = Character.toLowerCase(upper);
        persistCode(upper, "FAKE upper", "Wk");

        assertThat(lookUp(cached, lower)).as("a lowercase letter with no row of its own").isNull();

        persistCode(lower, "FAKE lower", "No");

        assertThat(lookUp(cached, upper).getDescription()).isEqualTo("FAKE upper");
        assertThat(lookUp(cached, lower).getDescription()).isEqualTo("FAKE lower");
    }

    @Test
    @DisplayName("should save an edit to the row in force, as the template code screen does, and leave the other row")
    void shouldEditRowInForce_whenLetterHasTwoRows() {
        char code = nextUnusedCode();
        persistCode(code, "FAKE first row", "No");
        persistCode(code, "FAKE second row", "Onc");
        ScheduleTemplateCode edited = lookUp(true, code);
        edited.setConfirm("Day");
        transactionTemplate.executeWithoutResult(status -> scheduleTemplateCodeDao.merge(edited));

        assertThat(lookUp(true, code).getConfirm()).as("the screen shows the edit").isEqualTo("Day");
        assertThat(lookUp(false, code).getConfirm()).as("a move is checked against it").isEqualTo("Day");
        for (int read = 0; read < 2; read++) {
            // The second read is served from the cache.
            List<ScheduleTemplateCode> all = transactionTemplate.execute(status -> scheduleTemplateCodeDao.findAll());
            assertThat(all).filteredOn(row -> Character.valueOf(code).equals(row.getCode()))
                    .extracting(ScheduleTemplateCode::getDescription, ScheduleTemplateCode::getConfirm)
                    .containsExactlyInAnyOrder(tuple("FAKE first row", "No"), tuple("FAKE second row", "Day"));
        }
    }

    private void persistCode(char code, String description, String confirm) {
        transactionTemplate.executeWithoutResult(status -> {
            ScheduleTemplateCode entity = buildScheduleTemplateCode(code);
            entity.setDescription(description);
            entity.setConfirm(confirm);
            scheduleTemplateCodeDao.persist(entity);
            idsToCleanUp.add(entity.getId());
        });
    }

    /** An uppercase letter that neither it nor its lowercase form names a code. */
    private char nextUnusedLetter() {
        for (char candidate : "QJXVZYKGF".toCharArray()) {
            if (scheduleTemplateCodeDao.findByCodeUncached(candidate) == null
                    && scheduleTemplateCodeDao.findByCodeUncached(Character.toLowerCase(candidate)) == null) {
                return candidate;
            }
        }
        throw new AssertionError("No unused letter in either case is available for this test");
    }

    private char persistCode() {
        char code = nextUnusedCode();
        transactionTemplate.executeWithoutResult(status -> {
            ScheduleTemplateCode entity = buildScheduleTemplateCode(code);
            scheduleTemplateCodeDao.persist(entity);
            idsToCleanUp.add(entity.getId());
        });
        return code;
    }

    private ScheduleTemplateCode buildScheduleTemplateCode(char code) {
        ScheduleTemplateCode entity = new ScheduleTemplateCode();
        entity.setCode(code);
        entity.setDuration("15");
        entity.setDescription("cache test");
        // NOT NULL in the migrated schema; "No" is its default, which the insert does not use.
        entity.setConfirm("No");
        return entity;
    }

    private char nextUnusedCode() {
        for (char candidate : TEST_CODES) {
            if (scheduleTemplateCodeDao.getByCode(candidate) == null) {
                return candidate;
            }
        }
        throw new AssertionError("No unused one-character schedule template code is available for this test");
    }

    private char nextUnusedCodeExcept(char excludedCode) {
        for (char candidate : TEST_CODES) {
            if (candidate != excludedCode && scheduleTemplateCodeDao.getByCode(candidate) == null) {
                return candidate;
            }
        }
        throw new AssertionError("No second unused one-character schedule template code is available for this test");
    }

    private void clearCache() {
        org.springframework.cache.Cache cache = cacheManager.getCache(CACHE_NAME);
        assertThat(cache).as("cache %s should exist", CACHE_NAME).isNotNull();
        cache.clear();
    }

    @SuppressWarnings("unchecked")
    private long cacheEntryCount() {
        org.springframework.cache.Cache cache = cacheManager.getCache(CACHE_NAME);
        assertThat(cache).isNotNull();
        Cache<Object, Object> nativeCache = (Cache<Object, Object>) cache.getNativeCache();
        return nativeCache.asMap().size();
    }
}
