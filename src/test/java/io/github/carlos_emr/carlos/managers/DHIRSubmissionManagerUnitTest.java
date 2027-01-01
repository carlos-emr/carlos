/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
class DHIRSubmissionManagerUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldReadOnlyTheStatusProjection_whenPreparingBadgesForSeveralDoses() {
        var logs = mock(DHIRSubmissionLogDao.class);
        var manager = new DHIRSubmissionManager(logs, mock(ConsentDao.class), mock(CVCImmunizationDao.class));
        var ids = List.of(37, 38, 39);
        when(logs.findLatestStatuses(ids)).thenReturn(Map.of(37, "Submitted", 39, "Pending"));

        assertThat(manager.findLatestStatuses(ids)).hasSize(2)
                .containsEntry(37, "Submitted").containsEntry(39, "Pending");
        verify(logs).findLatestStatuses(ids);
        verifyNoMoreInteractions(logs);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCheckConsentAndBlockRepeatClaims_whenPreparingAnImmunization(boolean ispa) {
        var dhirSubmissionDao = mock(DHIRSubmissionLogDao.class);
        var consents = mock(ConsentDao.class);
        var immunizations = mock(CVCImmunizationDao.class);
        var manager = new DHIRSubmissionManager(dhirSubmissionDao, consents, immunizations);
        var entry = new DHIRSubmissionLog();
        entry.setPreventionId(37);
        entry.setDemographicNo(91);
        var rows = List.of(entry);
        var record = new Prevention();
        record.setDemographicId(91);
        record.setSnomedId("code");
        var vaccine = mock(CVCImmunization.class);
        when(vaccine.isIspa()).thenReturn(ispa);
        when(dhirSubmissionDao.lockPrevention(37)).thenReturn(record);
        when(immunizations.findBySnomedConceptId("code")).thenReturn(vaccine);
        var consent = new Consent();
        consent.setOptout(true);
        when(consents.findByDemographicAndConsentType(91, ispa ? "dhir_ispa_consent" : "dhir_non_ispa_consent"))
                .thenReturn(consent);
        assertThat(manager.claim(rows)).isFalse();
        consent.setOptout(false);
        record.setDemographicId(92);
        assertThat(manager.claim(rows)).isFalse();
        record.setDemographicId(91);
        verify(dhirSubmissionDao, never()).persist(any());
        assertThat(manager.claim(rows)).isTrue();
        assertThat(entry.getStatus()).isEqualTo("pending");
        when(dhirSubmissionDao.findByPreventionId(37)).thenReturn(rows);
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
        verify(dhirSubmissionDao).merge(other);
        var retry = new DHIRSubmissionLog();
        retry.setPreventionId(37);
        retry.setDemographicNo(91);
        assertThat(manager.claim(List.of(retry))).isTrue();
        manager.acknowledge(List.of(retry), "tx", "reply");
        when(dhirSubmissionDao.findByPreventionId(37)).thenReturn(List.of(entry, retry));
        assertThat(manager.claim(rows)).isFalse();
        assertThat(retry.getStatus()).isEqualTo("Submitted");
        verify(dhirSubmissionDao).merge(entry);
        verify(dhirSubmissionDao).persist(entry);
    }

    @Test
    void shouldRecheckEligibilityAndConsent_beforeRetryingARejectedDose() {
        var logs = mock(DHIRSubmissionLogDao.class);
        var consents = mock(ConsentDao.class);
        var vaccines = mock(CVCImmunizationDao.class);
        var manager = new DHIRSubmissionManager(logs, consents, vaccines);
        var retry = new DHIRSubmissionLog();
        retry.setPreventionId(37);
        retry.setDemographicNo(91);
        var rows = List.of(retry);
        var rejected = new DHIRSubmissionLog();
        rejected.setStatus("Error");
        when(logs.findByPreventionId(37)).thenReturn(List.of(rejected));

        assertThat(manager.claim(List.of())).isFalse();
        assertThat(manager.claim(rows)).as("missing dose").isFalse();
        var record = new Prevention();
        record.setDemographicId(91);
        when(logs.lockPrevention(37)).thenReturn(record);
        record.setSnomedId("code");
        when(vaccines.findBySnomedConceptId("code")).thenReturn(mock(CVCImmunization.class));
        when(consents.findByDemographicAndConsentType(91, "dhir_non_ispa_consent")).thenReturn(new Consent());
        record.setDeleted(true);
        assertThat(manager.claim(rows)).as("deleted dose").isFalse();
        record.setDeleted(false);
        org.springframework.test.util.ReflectionTestUtils.setField(record, "refused", null);
        assertThat(manager.claim(rows)).as("unknown outcome").isFalse();
        record.setRefused(true);
        assertThat(manager.claim(rows)).as("refused dose").isFalse();
        record.setRefused(false);
        record.setSnomedId(null);
        assertThat(manager.claim(rows)).as("not an immunization").isFalse();
        record.setSnomedId("unknown");
        assertThat(manager.claim(rows)).as("unknown vaccine").isFalse();
        record.setSnomedId("code");
        when(consents.findByDemographicAndConsentType(91, "dhir_non_ispa_consent")).thenReturn(null);
        assertThat(manager.claim(rows)).as("missing consent").isFalse();
        when(consents.findByDemographicAndConsentType(91, "dhir_non_ispa_consent")).thenReturn(new Consent());
        assertThat(manager.claim(List.of(retry, retry))).as("duplicate dose").isFalse();
        verify(logs, never()).persist(any());

        assertThat(manager.claim(rows)).isTrue();
        verify(logs).persist(retry);
    }

    @Test
    void shouldHoldAnIncompleteOscarAcknowledgement_evenWhenANativeRejectionIsRetryable() {
        var dhirSubmissionDao = mock(DHIRSubmissionLogDao.class);
        var consents = mock(ConsentDao.class);
        var immunizations = mock(CVCImmunizationDao.class);
        var manager = new DHIRSubmissionManager(dhirSubmissionDao, consents, immunizations);
        var record = new Prevention();
        record.setDemographicId(91);
        record.setSnomedId("code");
        when(dhirSubmissionDao.lockPrevention(37)).thenReturn(record);
        when(immunizations.findBySnomedConceptId("code")).thenReturn(mock(CVCImmunization.class));
        when(consents.findByDemographicAndConsentType(91, "dhir_non_ispa_consent")).thenReturn(new Consent());

        // The importer preserves OSCAR's bundle ID and marks its interrupted HTTP 201 save pending.
        var interrupted = new DHIRSubmissionLog();
        interrupted.setPreventionId(37);
        interrupted.setBundleId("oscar-bundle");
        interrupted.setStatus("pending");
        var refused = new DHIRSubmissionLog();
        refused.setPreventionId(37);
        refused.setBundleId("carlos-bundle");
        refused.setClientRequestId("carlos-bundle");
        manager.reject(List.of(refused));
        when(dhirSubmissionDao.findByPreventionId(37)).thenReturn(List.of(refused, interrupted));
        var retry = new DHIRSubmissionLog();
        retry.setPreventionId(37);
        retry.setDemographicNo(91);
        assertThat(manager.claim(List.of(retry))).isFalse();
        verify(dhirSubmissionDao, never()).persist(any());

        // Only a confirmed refusal of the outstanding bundle clears the remaining hold.
        manager.reject(List.of(interrupted));
        assertThat(manager.claim(List.of(retry))).isTrue();
        verify(dhirSubmissionDao).persist(retry);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "Submitted", " pending ", " Submitted ", " PeNdInG ", " sUbMiTtEd ",
            "\tPeNdInG\r\n", "\nSubmitted\t"})
    void shouldAllowASeparateDoseReview_whenOneDoseInABundleHasAnImportedHold(String status) {
        var logs = mock(DHIRSubmissionLogDao.class);
        var consents = mock(ConsentDao.class);
        var vaccines = mock(CVCImmunizationDao.class);
        var manager = new DHIRSubmissionManager(logs, consents, vaccines);
        for (int id : List.of(36, 37)) {
            var record = new Prevention();
            record.setDemographicId(91);
            record.setSnomedId("code");
            when(logs.lockPrevention(id)).thenReturn(record);
        }
        when(vaccines.findBySnomedConceptId("code")).thenReturn(mock(CVCImmunization.class));
        when(consents.findByDemographicAndConsentType(91, "dhir_non_ispa_consent")).thenReturn(new Consent());
        var prior = new DHIRSubmissionLog();
        prior.setPreventionId(37);
        prior.setBundleId("oscar-bundle");
        prior.setStatus(status);
        when(logs.findByPreventionId(37)).thenReturn(List.of(prior));
        var refused = new DHIRSubmissionLog();
        refused.setPreventionId(36);
        refused.setStatus(" Error ");
        refused.setClientRequestId("request-36");
        when(logs.findByPreventionId(36)).thenReturn(List.of(new DHIRSubmissionLog(), refused));
        var eligible = new DHIRSubmissionLog();
        eligible.setPreventionId(36);
        eligible.setDemographicNo(91);
        var held = new DHIRSubmissionLog();
        held.setPreventionId(37);
        held.setDemographicNo(91);

        // No partial submission of the reviewed bundle, even when the eligible dose is checked first.
        assertThat(manager.claim(List.of(eligible, held))).isFalse();
        verify(logs, never()).persist(any());
        assertThat(manager.claim(List.of(eligible))).isTrue();
        verify(logs).persist(eligible);
        assertThat(manager.claim(List.of(held))).isFalse();
        verify(logs, never()).persist(held);
        assertThat(prior.getStatus()).isEqualTo(status);
        assertThat(refused.getStatus()).isEqualTo(" Error ");
    }

    @Test
    void shouldLetTheSameImmunizationBeSentAgain_afterReleasingAnUndeliveredClaim() {
        var dhirSubmissionDao = mock(DHIRSubmissionLogDao.class);
        var consents = mock(ConsentDao.class);
        var immunizations = mock(CVCImmunizationDao.class);
        var manager = new DHIRSubmissionManager(dhirSubmissionDao, consents, immunizations);
        var record = new Prevention();
        record.setDemographicId(91);
        record.setSnomedId("code");
        when(dhirSubmissionDao.lockPrevention(37)).thenReturn(record);
        when(immunizations.findBySnomedConceptId("code")).thenReturn(mock(CVCImmunization.class));
        when(consents.findByDemographicAndConsentType(91, "dhir_non_ispa_consent")).thenReturn(new Consent());
        var first = new DHIRSubmissionLog();
        first.setPreventionId(37);
        first.setDemographicNo(91);
        assertThat(manager.claim(List.of(first))).isTrue();
        when(dhirSubmissionDao.findByPreventionId(37)).thenReturn(List.of(first));
        manager.release(List.of(first));
        assertThat(first.getStatus()).isEqualTo("not sent");
        verify(dhirSubmissionDao).merge(first);
        var again = new DHIRSubmissionLog();
        again.setPreventionId(37);
        again.setDemographicNo(91);
        assertThat(manager.claim(List.of(again))).isTrue();
        assertThat(again.getStatus()).isEqualTo("pending");
    }
}
