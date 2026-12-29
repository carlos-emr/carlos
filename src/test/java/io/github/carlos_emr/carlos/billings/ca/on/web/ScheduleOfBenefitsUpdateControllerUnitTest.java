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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleAppliedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ScheduleOfBenefitsUpdateController}. Pins
 * {@code _admin.billing/w} privilege gate; verifies the fee-schedule import
 * service is not invoked when privilege is denied.
 *
 * @since 2026-04-29
 */
@DisplayName("ScheduleOfBenefitsUpdateController")
@Tag("unit")
@Tag("billing")
class ScheduleOfBenefitsUpdateControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private FeeScheduleImportService mockImportService;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldExecuteAndReturnSuccess_whenPrivilegeGranted() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        // No "change" or "feeScheduleChanges" attributes so the action falls
        // into the no-op branch — privilege gate is what we're pinning here.
        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull());
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.billing");
    }

    @Test
    void shouldNotInvokeImportService_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(false);

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verify(mockImportService, never()).applyAll(anyList());
        verify(mockImportService, never()).applySelected(anyList());
    }

    @Test
    void shouldApplySelected_whenChangesParamProvidedAndForceUpdateFalse() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        FeeScheduleApplyResult result = mock(FeeScheduleApplyResult.class);
        when(result.viewMaps()).thenReturn(List.of());
        when(result.validationErrors()).thenReturn(List.of());
        when(mockImportService.applySelected(anyList())).thenReturn(result);

        // forceUpdate is false (no attribute, no "true" param) and "change"
        // values are provided → apply-selected branch fires.
        mockRequest.setParameter("change", "A007|10.00|20260428|99999999|Minor assessment");

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(mockImportService).applySelected(anyList());
        verify(mockImportService, never()).applyAll(anyList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-valid-change", "Ａ007A|10.00|20260428|99999999|FAKE fee",
            "A007A||20260428|99999999|FAKE fee"})
    void shouldRejectMalformedSelectedChange_withoutApplyingSelectedRows(String invalidChange) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("change",
                "A007|10.00|20260428|99999999|Minor assessment",
                invalidChange);

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("changes")).isEqualTo(List.of());
        assertThat(mockRequest.getAttribute("validationErrors"))
                .isEqualTo(List.of("Invalid selected fee schedule change at row 2"));
        verify(mockImportService, never()).applySelected(anyList());
        verify(mockImportService, never()).applyAll(anyList());
    }

    @Test
    void shouldReturn405WithAllowHeader_whenGet() throws Exception {
        // RFC 7231 §6.5.5 — applying a fee-schedule change is a state mutation
        // and therefore POST-only. GET must surface 405 with an Allow header
        // so a future regression that silently re-allows GET shows up here.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockImportService, never()).applyAll(anyList());
        verify(mockImportService, never()).applySelected(anyList());
    }

    @Test
    void shouldExposeTheTerminationDate_whenAnAppliedChangeEndsACode() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockImportService.applySelected(anyList())).thenReturn(new FeeScheduleApplyResult(
                List.of(new FeeScheduleAppliedChange("A765A", new BigDecimal("16.55"), "2026-04-01")), List.of()));
        mockRequest.setParameter("change", "A765A|16.55|20250601|20260400|Desc");

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> changes = (List<Map<String, Object>>) mockRequest.getAttribute("changes");
        assertThat(changes).singleElement()
                .satisfies(change -> assertThat(change).containsEntry("terminationDate", "2026-04-01"));
    }

    @Test
    void shouldLeaveTheTerminationDateEmpty_whenAnAppliedChangeIsOpenEnded() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockImportService.applySelected(anyList())).thenReturn(new FeeScheduleApplyResult(
                List.of(new FeeScheduleAppliedChange("A001A", new BigDecimal("33.70"))), List.of()));
        mockRequest.setParameter("change", "A001A|33.70|20260428|99999999|Minor assessment");

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> changes = (List<Map<String, Object>>) mockRequest.getAttribute("changes");
        assertThat(changes).singleElement().satisfies(change -> {
            assertThat(change).containsEntry("value", "33.70");
            assertThat(change).containsEntry("terminationDate", null);
        });
        assertThat(mockRequest.getAttribute("invalidChanges")).isNull();
    }

    @Test
    void shouldResolveSelectedDate_fromTheServiceClockWhenBlank() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockImportService.importDate()).thenReturn(LocalDate.of(2026, 4, 1));
        when(mockImportService.applySelected(anyList())).thenReturn(new FeeScheduleApplyResult(List.of(), List.of()));
        mockRequest.setParameter("change", "A765A|16.55||20260400|Desc");
        var action = new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        verify(mockImportService).applySelected(List.of(
                new FeeScheduleSelectedChange("A765A", new BigDecimal("16.55"), "20260401", "20260400", "Desc")));

        // The same blank start would now fall after the supplied termination.
        when(mockImportService.importDate()).thenReturn(LocalDate.of(2026, 4, 2));
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("invalidChanges")).isEqualTo(List.of(Map.of("code", "A765A", "position", "1")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "A765A|16.55|20250601|20261301|Desc",
            "A765A|16.55|20250601|2026-04-01|Desc",
            "A765A|16.55|20250601||Desc",
            "A765A|16.55|2025060x|99999999|Desc"})
    void shouldRefuseTheApplyVisibly_whenASelectedDateIsNotAnOhipDate(String posted) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("change", "A001A|33.70|20260428|99999999|Minor assessment", posted);

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("changes")).isEqualTo(List.of());
        assertThat(mockRequest.getAttribute("validationErrors"))
                .isEqualTo(List.of("Invalid selected fee schedule change at row 2"));
        // Named by its fee code, which the result page can show; the position among the ticked
        // boxes would name nothing the user can find there.
        assertThat(mockRequest.getAttribute("invalidChanges"))
                .isEqualTo(List.of(Map.of("code", "A765A", "position", "2")));
        verify(mockImportService, never()).applySelected(anyList());
        verify(mockImportService, never()).applyAll(anyList());
    }

    @Test
    void shouldReturn405_whenHead() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("HEAD");
        mockRequest.setParameter("change", "A765A|16.55|20250601|20260400|Desc");

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockImportService, never()).applyAll(anyList());
        verify(mockImportService, never()).applySelected(anyList());
    }

    @Test
    void shouldNameARefusedChangeByPositionAsText_whenItCarriesNoFeeCode() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), isNull()))
                .thenReturn(true);
        // 1187 ticked boxes; the last two are unreadable and carry no usable fee code (markup in
        // the code position is never shown).
        String[] posted = new String[1187];
        java.util.Arrays.fill(posted, "A765A|16.55|20250601|20260400|Desc");
        posted[1185] = "not-a-valid-change";
        posted[1186] = "<b>x</b>|16.55|20250601|2026-04-01|Desc";
        mockRequest.setParameter("change", posted);

        ScheduleOfBenefitsUpdateController action =
                new ScheduleOfBenefitsUpdateController(mockSecurityInfoManager, mockImportService);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        // Text, not an Integer: fmt:param would format 1186 as "1,186" in English.
        assertThat(mockRequest.getAttribute("invalidChanges")).isEqualTo(List.of(
                Map.of("code", "", "position", "1186"),
                Map.of("code", "", "position", "1187")));
        verify(mockImportService, never()).applySelected(anyList());
    }
}
