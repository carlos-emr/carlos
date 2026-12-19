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
package io.github.carlos_emr.carlos.form.structured.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.forms.RehabStudyFormDao;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.structured.WalkFixture;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.IntegrationTestSeedService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;

/** Exercise the production patient lock and append path on the unchanged table, with test rollback. */
@Tag("integration")
@Tag("dao")
@Tag("form")
@ContextConfiguration(locations = "classpath:test-context-rehab-study.xml")
class NativeRehabDaoIntegrationTest extends CarlosTestBase {
    @Autowired private RehabStudyFormService service;
    @Autowired private RehabStudyFormDao forms;
    @PersistenceContext private EntityManager entityManager;

    @Test
    void existingNativeRecordRoundTripsThroughStructuredAndLegacyReaders() {
        int patient = 764291;
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        IntegrationTestSeedService.ensureDemographicExists(entityManager, patient);
        var definition = WalkFixture.definition();
        var type = RehabAdapter.type(definition);
        var original = new Properties();
        original.setProperty("studyID", "S-test");
        original.setProperty("formCreated", "2024/02/29");
        original.setProperty("distance", "raw");
        original.setProperty("Q1Cmt", "  original  ");
        original.setProperty("Q1tried", "on");
        int id = service.saveVersion(actor, type, patient, 0, original);
        entityManager.clear();
        assertThat(forms.latestId(type.entity(), patient)).isEqualTo(id);
        var source = service.openStructured(actor, definition, patient, id);
        assertThat(source.values().columns()).containsEntry("Q1Cmt", "  original  ").containsEntry("Q3Cmt", null);

        var post = WalkFixture.post(source);
        post.put("Q2Cmt", "follow-up");
        var submission = new RehabSubmission(source.fingerprint(), post);
        int saved = service.saveStructured(actor, definition, patient, id, submission);
        entityManager.clear();
        assertThat(saved).isGreaterThan(id);
        assertThat(forms.latestId(type.entity(), patient)).isEqualTo(saved);
        assertThat(service.openStructured(actor, definition, patient, id)).extracting(RehabSnapshot::values)
                .isEqualTo(source.values());
        var latest = service.openStructured(actor, definition, patient, saved);
        assertThat(latest.values().columns()).containsEntry("Q1Cmt", "  original  ")
                .containsEntry("Q2Cmt", "follow-up").containsEntry("Q3Cmt", null).containsEntry("distance", "raw");
        assertThat(latest.created()).isEqualTo("2024/02/29");
        assertThat(latest.studyId()).isEqualTo("S-test");
        assertThat(service.load(actor, type, patient, saved)).containsEntry("Q2Cmt", "follow-up");
        assertThatThrownBy(() -> service.saveStructured(actor, definition, patient, id, submission))
                .isInstanceOf(RehabSubmission.Stale.class);
    }
}
