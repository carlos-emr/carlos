/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Who may read the audit of eReferral and SMART applications, and what the page is given.
 *
 * @since 2026-12-25
 */
@DisplayName("eReferral audit log page")
@Tag("unit")
@Tag("ereferral")
@Tag("security")
class ViewEReferralAuditLogControllerUnitTest {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SmartAuditLogDao dao = mock(SmartAuditLogDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final LoggedInInfo administrator = new LoggedInInfo();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/admin/ereferral/viewAuditLog");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private MockedStatic<LogAction> log;

    @BeforeEach
    void signIn() {
        when(security.hasPrivilege(administrator, "_admin.ereferral", "r", null)).thenReturn(true);
        Provider provider = new Provider("999998", "FAKE-Admin", "provider", "", "", "Ada");
        administrator.setLoggedInProvider(provider);
        when(providers.getProviders(any())).thenReturn(List.of(provider));
        request.getSession(true).setAttribute(administrator.LOGGED_IN_INFO_KEY, administrator);
        log = mockStatic(LogAction.class);
    }

    @AfterEach
    void clear() {
        log.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.ereferral", "_admin.smart"})
    void shouldOpen_withEitherRight(String right) throws Exception {
        when(security.hasPrivilege(administrator, "_admin.ereferral", "r", null)).thenReturn(false);
        when(security.hasPrivilege(administrator, right, "r", null)).thenReturn(true);

        assertThat(action("ON").execute(request, response, new ViewEReferralAuditLogForm())).isEqualTo("success");
    }

    @Test
    void shouldRefuse_withoutEitherRight() {
        when(security.hasPrivilege(administrator, "_admin.ereferral", "r", null)).thenReturn(false);

        assertThatThrownBy(() -> action("ON").execute(request, response, new ViewEReferralAuditLogForm())).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.ereferral)");
        verifyNoInteractions(dao);
    }

    @Test
    void shouldNotExist_outsideOntario() throws Exception {
        assertThat(action("BC").execute(request, response, new ViewEReferralAuditLogForm())).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldAnswerGetOnly_forTheList() throws Exception {
        request.setMethod("POST");
        assertThat(action("ON").execute(request, response, new ViewEReferralAuditLogForm())).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldListTheEntriesOfThePatient_withUserAndClinicTime() throws Exception {
        SmartAuditLog known = row(12, "999998", 7);
        known.setClientId("FAKE-client");
        known.setErrorCategory("ACCESS_DENIED");
        when(dao.findNewestFirst(eq(7), isNull(), anyInt())).thenReturn(List.of(known, row(11, "FAKE-gone", 7), row(10, null, 7)));
        ViewEReferralAuditLogController action = action("ON");
        ViewEReferralAuditLogForm form = new ViewEReferralAuditLogForm();
        form.setDemographicNo(" 7 ");

        assertThat(action.execute(request, response, form)).isEqualTo("success");

        assertThat(request.getAttribute("auditEntries")).asInstanceOf(list(EReferralAuditEntryDto.class)).containsExactly(
                new EReferralAuditEntryDto("2026-12-24 07:05:09", "FAKE-Admin, Ada (999998)", 7, "FAKE-client",
                        "FHIR_READ:Patient", "DENIED", "ACCESS_DENIED", "corr"),
                new EReferralAuditEntryDto("2026-12-24 07:05:09", "FAKE-gone", 7, null,
                        "FHIR_READ:Patient", "DENIED", null, "corr"),
                new EReferralAuditEntryDto("2026-12-24 07:05:09", null, 7, null,
                        "FHIR_READ:Patient", "DENIED", null, "corr"));
        assertThat(request.getAttribute("auditNextAfter")).isNull();
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        log.verify(() -> LogAction.addLog(administrator, LogConst.READ, "ereferral", "auditLog", "7", null));
    }

    @Test
    void shouldLeadToTheNextPage_whenThereIsMore() throws Exception {
        when(dao.findNewestFirst(isNull(), eq(200L), anyInt())).thenAnswer(call -> LongStream.range(0, call.getArgument(2, Integer.class))
                .mapToObj(place -> row(199 - place, "999998", 7)).toList());
        ViewEReferralAuditLogController action = action("ON");
        ViewEReferralAuditLogForm form = new ViewEReferralAuditLogForm();
        form.setAfter("200");

        assertThat(action.execute(request, response, form)).isEqualTo("success");

        assertThat(request.getAttribute("auditEntries")).asInstanceOf(list(EReferralAuditEntryDto.class)).hasSize(50);
        assertThat(request.getAttribute("auditNextAfter")).as("the last row on this page").isEqualTo(150L);
        assertThat(request.getAttribute("auditContinued")).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE-DOE", "0", "-7", "7 8", "99999999999", "2147483648"})
    void shouldAskForANumber_insteadOfListingEverybody(String entered) throws Exception {
        ViewEReferralAuditLogController action = action("ON");
        ViewEReferralAuditLogForm form = new ViewEReferralAuditLogForm();
        form.setDemographicNo(entered);

        assertThat(action.execute(request, response, form)).isEqualTo("success");

        assertThat(request.getAttribute("auditFilterInvalid")).isEqualTo(true);
        assertThat(request.getAttribute("auditDemographicNo")).isEqualTo(entered);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseThePage_whenItsPlaceIsNoNumber() throws Exception {
        ViewEReferralAuditLogController action = action("ON");
        ViewEReferralAuditLogForm form = new ViewEReferralAuditLogForm();
        form.setAfter("first");

        assertThat(action.execute(request, response, form)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
    }

    private ViewEReferralAuditLogController action(String region) {
        return new ViewEReferralAuditLogController(security, new SmartFeatureAvailability(() -> region), providerOf(dao), providers);
    }

    private static SmartAuditLog row(long id, String providerNo, Integer demographicNo) {
        SmartAuditLog row = new SmartAuditLog();
        row.setId(id);
        row.setCreatedAt(LocalDateTime.of(2026, 12, 24, 7, 5, 9).atZone(ZoneId.systemDefault()).toInstant());
        row.setProviderNo(providerNo);
        row.setDemographicNo(demographicNo);
        row.setOperation("FHIR_READ:Patient");
        row.setOutcome("DENIED");
        row.setCorrelationId("corr");
        return row;
    }
}
