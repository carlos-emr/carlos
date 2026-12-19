/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarLayout.Coordinate;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Key;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Stored;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A failed receipt must roll back the header and both child groups, including batches already flushed by JPA. */
@Tag("integration")
@Tag("form")
@ContextConfiguration(locations = "classpath:test-context-bcar2020.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BcarRepositoryIntegrationTest extends CarlosTestBase {
    @Autowired private FormBCAR2020Dao versions;
    @Autowired private FormBCAR2020DataDao data;
    @Autowired private FormBCAR2020TextDao text;
    @Autowired private SecurityInfoManager security;
    @Autowired private PlatformTransactionManager transactions;

    @Test void rollsBackBothChildTablesAfterAReceiptFailure() {
        var tx = new TransactionTemplate(transactions);
        var repository = new BcarRepository(versions, data, text, security);
        int patient = 6123;
        Integer before = tx.execute(status -> versions.getLatestActiveFormIdByDemographic(patient));
        var candidate = new HashMap<Key, Stored>();
        for (int i = 1; i <= 55; i++) {
            var original = new Stored("999997", Instant.parse("2020-02-02T12:00:00Z"), "  original  " + i);
            candidate.put(new Key(new Coordinate(2, "t_saved" + i), false), original);
            candidate.put(new Key(new Coordinate(6, "mt_saved" + i), true), original);
        }
        var attempted = new AtomicInteger();
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            int id = repository.append(patient, "999998", candidate);
            attempted.set(id);
            assertThat(versions.getLatestActiveFormIdByDemographic(patient)).isEqualTo(id);
            assertThat(data.findFields(id)).hasSize(55);
            assertThat(text.findFields(id)).hasSize(55);
            throw new IllegalStateException("Simulated receipt failure");
        })).isInstanceOf(IllegalStateException.class).hasMessage("Simulated receipt failure");

        tx.executeWithoutResult(status -> {
            assertThat(versions.getLatestActiveFormIdByDemographic(patient)).isEqualTo(before);
            assertThat(versions.find(attempted.get())).isNull();
            assertThat(data.findFields(attempted.get())).isEmpty();
            assertThat(text.findFields(attempted.get())).isEmpty();
        });
    }
}
