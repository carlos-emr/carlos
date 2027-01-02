/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@Tag("unit")
@Tag("security")
@DisplayName("Access to the patient whom a request names")
class NamedPatientAccessUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final NamedPatientAccess patients = new NamedPatientAccess(security);

    @ParameterizedTest
    @ValueSource(strings = {"demographic_no", "demographicNo", "demographicId", "demographicID", "demoNo"})
    void shouldAskForThePatient_underEachName(String name) {
        request.setParameter(name, "10");
        when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(true);
        assertThat(patients.require(request, user)).isEqualTo(10);

        when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(false);
        assertThatThrownBy(() -> patients.require(request, user)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldAskNothing_whenNoPatientIsNamed() {
        assertThat(patients.require(request, user)).isNull();

        verifyNoInteractions(security);
    }

    @Test
    void shouldRefuse_whenTwoPatientsAreNamed() {
        request.setParameter("demographicNo", "10");
        request.setParameter("demoNo", "11");
        assertThatThrownBy(() -> patients.require(request, user)).isInstanceOf(SecurityException.class);

        request.removeParameter("demoNo");
        request.setParameter("demographicNo", "10", "11");
        assertThatThrownBy(() -> patients.require(request, user)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(security);
    }

    @Test
    void shouldAccept_theSameNumberWrittenInTwoWays() {
        request.setParameter("demographicNo", "010");
        request.setParameter("demographicId", "10");
        when(security.isAllowedAccessToPatientRecord(user, 10)).thenReturn(true);

        assertThat(patients.require(request, user)).isEqualTo(10);
    }

    @Test
    void shouldAccept_theLargestNumber() {
        request.setParameter("demographic_no", "2147483647");
        when(security.isAllowedAccessToPatientRecord(user, Integer.MAX_VALUE)).thenReturn(true);

        assertThat(patients.require(request, user)).isEqualTo(Integer.MAX_VALUE);
        verify(security).isAllowedAccessToPatientRecord(user, Integer.MAX_VALUE);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "invalid", "0", "-1", "2147483648", "10 OR 1=1", " 10", "10 ", "+10", "1.5", "00000000010"})
    void shouldAnswerBadRequest_forANumberThatIsNoPatient(String value) {
        for (String name : new String[]{"demographic_no", "demographicNo", "demographicId", "demographicID", "demoNo"}) {
            request.setParameter(name, new String[]{value});
            assertThatThrownBy(() -> patients.require(request, user)).as(name)
                    .isInstanceOfSatisfying(ResponseStatusException.class, refused -> assertThat(refused.getStatusCode().value()).isEqualTo(400));
            request.removeParameter(name);
        }
        verifyNoInteractions(security);
    }
}
