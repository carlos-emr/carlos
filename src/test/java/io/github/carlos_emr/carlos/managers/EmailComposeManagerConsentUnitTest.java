/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** What the recorded email consent of a patient means for the staff and for the send. */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@Tag("email")
@DisplayName("EmailComposeManager patient consent")
class EmailComposeManagerConsentUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 7311;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private UserPropertyDAO userPropertyDAO;
    @Mock private PatientConsentManager patientConsentManager;
    @Mock private LoggedInInfo user;
    private EmailComposeManager emailComposeManager;
    private final ConsentType type = new ConsentType();

    @BeforeEach
    void trackConsent() {
        emailComposeManager = new EmailComposeManager(securityInfoManager);
        injectDependency(emailComposeManager, "userPropertyDAO", userPropertyDAO);
        injectDependency(emailComposeManager, "patientConsentManager", patientConsentManager);
        type.setName("FAKE email consent");
        type.setActive(true);
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_email"), eq("r"), nullable(String.class))).thenReturn(true);
        UserProperty tracked = new UserProperty();
        tracked.setValue("email_consent");
        lenient().when(userPropertyDAO.getProp(UserProperty.EMAIL_COMMUNICATION)).thenReturn(tracked);
        lenient().when(patientConsentManager.getConsentType("email_consent")).thenReturn(type);
    }

    private void record(boolean explicit, boolean refused) {
        Consent consent = new Consent();
        consent.setExplicit(explicit);
        consent.setOptout(refused);
        when(patientConsentManager.getConsentByDemographicAndConsentType(user, PATIENT, type)).thenReturn(consent);
    }

    @ParameterizedTest
    @CsvSource({
        "true,  false, Explicit Opt-In,  false",
        "false, false, Implied Opt-In,   false",
        "true,  true,  Explicit Opt-Out, true",
        "false, true,  Explicit Opt-Out, true"})
    @DisplayName("should tell implied consent from explicit consent, and see every refusal")
    void shouldNameTheRecordedConsent_forEveryRecord(boolean explicit, boolean optout, String status, boolean refused) {
        record(explicit, optout);

        assertThat(emailComposeManager.getEmailConsentStatus(user, PATIENT)).containsExactly("FAKE email consent", status);
        assertThat(emailComposeManager.hasRefusedEmail(user, PATIENT)).isEqualTo(refused);
    }

    @Test
    @DisplayName("should not read a missing consent record, or consent that is not tracked, as a refusal")
    void shouldStayUnknown_withoutARecordedDecision() {
        assertThat(emailComposeManager.getEmailConsentStatus(user, PATIENT)).containsExactly("FAKE email consent", "Unknown");
        assertThat(emailComposeManager.hasRefusedEmail(user, PATIENT)).isFalse();

        type.setActive(false);
        assertThat(emailComposeManager.getEmailConsentStatus(user, PATIENT)).containsExactly("", "Unknown");
        assertThat(emailComposeManager.hasRefusedEmail(user, PATIENT)).isFalse();
        assertThat(emailComposeManager.isEmailConsentConfigured()).isFalse();
    }
}
