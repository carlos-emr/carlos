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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Test suite for {@link DemographicPdfLabelController}.
 *
 * <p>Covers security enforcement (null session, missing privilege) for the
 * PDF label forwarding action, which requires read privilege on
 * {@code _demographic}.
 *
 * @since 2026-04-04
 */
@DisplayName("DemographicPdfLabelController Tests")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class DemographicPdfLabelControllerTest extends CarlosWebTestBase {

    private static final String TEST_PROVIDER = "999998";
    private DemographicPdfLabelController action;

    @BeforeEach
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
        setSessionAttribute("user", TEST_PROVIDER);
        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);

        action = new DemographicPdfLabelController();

        java.lang.reflect.Field secField = DemographicPdfLabelController.class.getDeclaredField("securityInfoManager");
        secField.setAccessible(true);
        secField.set(action, mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should throw SecurityException when session is null")
    void shouldThrowSecurityException_whenSessionIsNull() {
        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, null);

        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required session");
    }

    @Test
    @DisplayName("should throw SecurityException when user lacks demographic read privilege")
    void shouldThrowSecurityException_whenUserLacksReadPrivilege() {
        denyPrivilege("_demographic", "r");

        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_demographic)");

        verifySecurityCheck("_demographic", "r");
    }

    @Test
    @DisplayName("should return SUCCESS when user has demographic read privilege")
    void shouldReturnSuccess_whenUserHasReadPrivilege() throws Exception {
        allowPrivilege("_demographic", "r");

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    @DisplayName("should reject non-canonical demographic_no aliases and enforce patient record lockout")
    void shouldRejectNonCanonicalOrLockedPatient_whenDemographicNoProvided() throws Exception {
        allowPrivilege("_demographic", "r");
        // Record access is granted, so an alias can only be refused by canonicalization itself.
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(
                org.mockito.ArgumentMatchers.eq(mockLoggedInInfo), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        for (String alias : java.util.List.of("00123", "+123", " 123", "42,_demographic")) {
            addRequestParameter("demographic_no", alias);
            assertThatThrownBy(() -> executeAction(action))
                    .isInstanceOf(SecurityException.class);
        }
        org.mockito.Mockito.verify(mockSecurityInfoManager, org.mockito.Mockito.never())
                .isAllowedAccessToPatientRecord(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt());

        addRequestParameter("demographic_no", "123");
        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);

        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(false);
        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
    }
}
