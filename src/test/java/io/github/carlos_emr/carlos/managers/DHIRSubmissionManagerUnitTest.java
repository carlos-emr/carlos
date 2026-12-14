/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.DHIRSubmissionLogDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.DHIRSubmissionLog;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
class DHIRSubmissionManagerUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCheckConsentAndBlockRepeatClaims_whenPreparingAnImmunization(boolean ispa) {
        var manager = new DHIRSubmissionManager();
        manager.dhirSubmissionDao = mock(DHIRSubmissionLogDao.class);
        manager.consents = mock(ConsentDao.class);
        manager.immunizations = mock(CVCImmunizationDao.class);
        var entry = new DHIRSubmissionLog();
        entry.setPreventionId(37);
        entry.setDemographicNo(91);
        var rows = List.of(entry);
        var record = new Prevention();
        record.setDemographicId(91);
        record.setSnomedId("code");
        var vaccine = mock(CVCImmunization.class);
        when(vaccine.isIspa()).thenReturn(ispa);
        when(manager.dhirSubmissionDao.lockPrevention(37)).thenReturn(record);
        when(manager.immunizations.findBySnomedConceptId("code")).thenReturn(vaccine);
        var consent = new Consent();
        consent.setOptout(true);
        when(manager.consents.findByDemographicAndConsentType(91, ispa ? "dhir_ispa_consent" : "dhir_non_ispa_consent"))
                .thenReturn(consent);
        assertThat(manager.claim(rows)).isFalse();
        consent.setOptout(false);
        record.setDemographicId(92);
        assertThat(manager.claim(rows)).isFalse();
        record.setDemographicId(91);
        verify(manager.dhirSubmissionDao, never()).persist(any());
        assertThat(manager.claim(rows)).isTrue();
        assertThat(entry.getStatus()).isEqualTo("pending");
        when(manager.dhirSubmissionDao.findByPreventionId(37)).thenReturn(rows);
        assertThat(manager.claim(rows)).isFalse();
        entry.setStatus("PENDING");
        assertThat(manager.claim(rows)).isFalse();
        entry.setStatus("submitted");
        assertThat(manager.claim(rows)).isFalse();
        var other = new DHIRSubmissionLog();
        other.setStatus("pending");
        manager.reject(List.of(entry, other));
        assertThat(entry.getStatus()).isEqualTo("error");
        assertThat(other.getStatus()).isEqualTo("error");
        verify(manager.dhirSubmissionDao).merge(other);
        var retry = new DHIRSubmissionLog();
        retry.setPreventionId(37);
        retry.setDemographicNo(91);
        assertThat(manager.claim(List.of(retry))).isTrue();
        manager.acknowledge(List.of(retry), "tx", "reply");
        when(manager.dhirSubmissionDao.findByPreventionId(37)).thenReturn(List.of(entry, retry));
        assertThat(manager.claim(rows)).isFalse();
        assertThat(retry.getStatus()).isEqualTo("Submitted");
        verify(manager.dhirSubmissionDao).merge(entry);
        verify(manager.dhirSubmissionDao).persist(entry);
    }

    @Test
    void shouldLetTheSameImmunizationBeSentAgain_afterReleasingAnUndeliveredClaim() {
        var manager = new DHIRSubmissionManager();
        manager.dhirSubmissionDao = mock(DHIRSubmissionLogDao.class);
        manager.consents = mock(ConsentDao.class);
        manager.immunizations = mock(CVCImmunizationDao.class);
        var record = new Prevention();
        record.setDemographicId(91);
        record.setSnomedId("code");
        when(manager.dhirSubmissionDao.lockPrevention(37)).thenReturn(record);
        when(manager.immunizations.findBySnomedConceptId("code")).thenReturn(mock(CVCImmunization.class));
        when(manager.consents.findByDemographicAndConsentType(91, "dhir_non_ispa_consent")).thenReturn(new Consent());
        var first = new DHIRSubmissionLog();
        first.setPreventionId(37);
        first.setDemographicNo(91);
        assertThat(manager.claim(List.of(first))).isTrue();
        when(manager.dhirSubmissionDao.findByPreventionId(37)).thenReturn(List.of(first));
        manager.release(List.of(first));
        assertThat(first.getStatus()).isEqualTo("not sent");
        verify(manager.dhirSubmissionDao).merge(first);
        var again = new DHIRSubmissionLog();
        again.setPreventionId(37);
        again.setDemographicNo(91);
        assertThat(manager.claim(List.of(again))).isTrue();
        assertThat(again.getStatus()).isEqualTo("pending");
    }
}
