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

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dto.CdsImportReviewSummaryDto;
import io.github.carlos_emr.carlos.commn.model.CdsImportReview;
import io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The review summary behind the import status page and the end of a command-line run, executed with
 * the CARLOS dialect on an owned in-memory database. The SQL itself is checked as well, because the
 * oldest MariaDB the package accepts (11.4) knows less syntax than H2 or MariaDB 11.8.
 */
@Tag("integration")
@Tag("dao")
@Tag("read")
@DisplayName("CDS import review summary")
class CdsImportReviewSummaryIntegrationTest {
    private static final String RUN = "00000000-0000-4000-8000-0000000000aa";
    private static final String OTHER_RUN = "00000000-0000-4000-8000-0000000000bb";
    /** {@code (select ...) alias(column, ...)}: MariaDB reads it from 11.7 on. */
    private static final Pattern DERIVED_TABLE_COLUMN_LIST = Pattern.compile("\\)\\s*\\w+\\s*\\(\\s*c\\d+");

    private final List<String> statements = new ArrayList<>();
    private SessionFactory factory;
    private EntityManager manager;
    private CdsImportReviewDao reviews;
    private long version;

    @BeforeEach
    void openDatabase() {
        factory = new org.hibernate.cfg.Configuration()
                .addAnnotatedClass(CdsImportReview.class)
                .setProperty("jakarta.persistence.jdbc.url", "jdbc:h2:mem:cds-review-summary-" + UUID.randomUUID() + ";MODE=MySQL")
                .setProperty("jakarta.persistence.jdbc.driver", "org.h2.Driver")
                .setProperty("hibernate.dialect", OscarMySQL5Dialect.class.getName())
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setStatementInspector(sql -> {
                    statements.add(sql);
                    return sql;
                })
                .buildSessionFactory();
        manager = factory.createEntityManager();
        manager.getTransaction().begin();
        reviews = new CdsImportReviewDao();
        ReflectionTestUtils.setField(reviews, "entityManager", manager);
    }

    @AfterEach
    void closeDatabase() {
        if (manager != null) {
            manager.getTransaction().rollback();
            manager.close();
        }
        if (factory != null) factory.close();
    }

    @Test
    @DisplayName("should read the summary in one statement that MariaDB 11.4 accepts")
    void shouldUseSyntaxOfTheOldestSupportedServer_forReviewSummary() {
        review(RUN, "REQUESTED");
        manager.flush();
        statements.clear();

        reviews.summary(RUN);

        assertThat(statements).hasSize(1);
        assertThat(statements.getFirst()).doesNotContainPattern(DERIVED_TABLE_COLUMN_LIST);
    }

    @Test
    @DisplayName("should count the pending reviews of the run and stop at two")
    void shouldCapThePendingCountAtTwo_forEachRun() {
        assertThat(reviews.summary(RUN)).isEqualTo(new CdsImportReviewSummaryDto(null, "IDLE", null, 0, 0));

        review(OTHER_RUN, "VALIDATING");
        review(RUN, "REJECTED");
        assertThat(summaryAfterFlush().pending()).isZero();
        review(RUN, "REQUESTED");
        assertThat(summaryAfterFlush().pending()).isEqualTo(1);
        review(RUN, "VALIDATING");
        assertThat(summaryAfterFlush().pending()).isEqualTo(2);
        review(RUN, "OVERLAY_PUBLISHED");
        review(RUN, "PATIENT_DECLINED");
        CdsImportReview latest = review(RUN, "REVISION_PUBLISHED");
        assertThat(summaryAfterFlush().pending()).isEqualTo(2);
        assertThat(summaryAfterFlush().id()).isEqualTo(latest.getId());
    }

    private CdsImportReviewSummaryDto summaryAfterFlush() {
        manager.flush();
        return reviews.summary(RUN);
    }

    private CdsImportReview review(String run, String state) {
        CdsImportReview review = new CdsImportReview();
        review.setId(UUID.randomUUID().toString());
        review.setRunId(run);
        review.setReviewVersion(++version);
        review.setKind("CORRECT_VALUE");
        review.setState(state);
        review.setDiagnosticId(1L);
        review.setOperator("FAKE-operator");
        review.setProviderNo("999998");
        review.setCreatedAt(Instant.parse("2026-01-15T12:00:00Z"));
        review.setPayload("{}");
        review.setPayloadSha256("a".repeat(64));
        review.setPlanLocation("");
        review.setPlanSha256("");
        manager.persist(review);
        return review;
    }
}
