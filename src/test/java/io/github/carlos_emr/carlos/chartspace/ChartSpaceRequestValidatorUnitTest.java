/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceRequestValidator}. They pin the check order
 * shared by every ChartSpace controller: parameter, privilege, record access,
 * program domain.
 *
 * <p>{@link Isolated}: the tests mutate the process-wide {@code CarlosProperties}
 * singleton, and Surefire runs test classes in parallel.</p>
 *
 * @since 2026-10-08
 */
@Tag("unit")
@Isolated
class ChartSpaceRequestValidatorUnitTest {

    private LoggedInInfo info;
    private SecurityInfoManager securityInfoManager;
    private CaseManagementManager caseManagementManager;
    private ChartSpaceRequestValidator validator;

    private static final String DOMAIN_KEY = "program_domain.show_echart";

    /** Raw original value on the shared singleton (null when undefined), restored after each test. */
    private Object originalDomainValue;

    @BeforeEach
    void setUp() {
        info = mock(LoggedInInfo.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        caseManagementManager = mock(CaseManagementManager.class);
        validator = new ChartSpaceRequestValidator(securityInfoManager, caseManagementManager);
        // Hashtable read: getProperty(String) would log a missing-key warning and apply defaults.
        originalDomainValue = CarlosProperties.getInstance().get(DOMAIN_KEY);
        CarlosProperties.getInstance().remove(DOMAIN_KEY);
    }

    @AfterEach
    void restoreProperty() {
        if (originalDomainValue == null) {
            CarlosProperties.getInstance().remove(DOMAIN_KEY);
        } else {
            CarlosProperties.getInstance().setProperty(DOMAIN_KEY, (String) originalDomainValue);
        }
    }

    /** Grants everything the validator checks, so a test can then withdraw one piece. */
    private void allowAll() {
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(info), anyString(), eq("r"), eq("2"))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(info, 2)).thenReturn(true);
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(true);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "0", "2,2"})
    void shouldAnswerBadRequest_whenNoPatientIsNamed(String demographicNo) {
        assertThatThrownBy(() -> validator.validate(info, demographicNo))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        refused -> assertThat(refused.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(securityInfoManager, caseManagementManager);
    }

    @Test
    void shouldThrowSecurityException_whenEChartReadMissing() {

        assertThatThrownBy(() -> validator.validate(info, "2"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eChart)");
    }

    @Test
    void shouldReturnValidated_whenEverythingChecksOut() {
        allowAll();

        ChartSpaceRequestValidator.Validated result = validator.validate(info, "2");

        assertThat(result.demographicNo()).isEqualTo(2);
        assertThat(result.loggedInInfo()).isSameAs(info);
        verify(securityInfoManager).hasPrivilege(info, "_eChart", "r", "2");
    }

    @Test
    void shouldThrow_whenDemographicReadMissing() {
        allowAll();
        when(securityInfoManager.hasPrivilege(eq(info), eq("_demographic"), eq("r"), any())).thenReturn(false);

        assertThatThrownBy(() -> validator.validate(info, "2"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(caseManagementManager);
    }

    @Test
    void shouldThrow_whenPatientRecordLocked() {
        allowAll();
        when(securityInfoManager.isAllowedAccessToPatientRecord(info, 2)).thenReturn(false);

        assertThatThrownBy(() -> validator.validate(info, "2"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("patient record access denied");
        verifyNoInteractions(caseManagementManager);
    }

    @Test
    void shouldThrow_whenPatientOutsideProgramDomain() {
        allowAll();
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(false);

        assertThatThrownBy(() -> validator.validate(info, "2"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("patient outside program domain");
    }

    @Test
    void shouldPass_whenPatientInProgramDomain() {
        allowAll();
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(true);

        assertThat(validator.validate(info, "2")).isNotNull();
    }

    @Test
    void shouldSkipDomainCheck_whenShowEChartPropertyTrue() {
        allowAll();
        CarlosProperties.getInstance().setProperty(DOMAIN_KEY, "true");

        assertThat(validator.validate(info, "2")).isNotNull();

        verifyNoInteractions(caseManagementManager);
    }

    @Test
    void shouldRefuseNotes_whenShowEChartLetsTheChartOpenOutsideTheDomain() {
        allowAll();
        CarlosProperties.getInstance().setProperty(DOMAIN_KEY, "true");
        when(caseManagementManager.isClientInProgramDomain("999998", "2")).thenReturn(false);

        ChartSpaceRequestValidator.Validated validated = validator.validate(info, "2");

        assertThatThrownBy(() -> validator.requireNotesInProgramDomain(validated))
                .isInstanceOf(SecurityException.class)
                .hasMessage("patient outside program domain");
    }
}
