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
import io.github.carlos_emr.carlos.integration.IntegrationPages;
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


/**
 * Who may read the audit of eReferral and SMART applications, and what the page is given.
 *
 * @since 2026-12-25
 */
@DisplayName("eReferral audit log page")
@Tag("unit")
@Tag("ereferral")
@Tag("security")
class EReferralAuditLogUnitTest {

    private static final String ADDRESS = "/admin/ereferral/viewAuditLog";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SmartAuditLogDao dao = mock(SmartAuditLogDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final LoggedInInfo administrator = new LoggedInInfo();
    private final IntegrationPages pages = IntegrationPages.of(EReferralAuditLogController.class, security, dao, providers)
            .as(administrator);
    private MockedStatic<LogAction> log;

    @BeforeEach
    void signIn() {
        when(security.hasPrivilege(administrator, "_admin.ereferral", "r", null)).thenReturn(true);
        Provider provider = new Provider("999998", "FAKE-Admin", "provider", "", "", "Ada");
        administrator.setLoggedInProvider(provider);
        when(providers.getProviders(any())).thenReturn(List.of(provider));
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

        pages.get(ADDRESS);

        assertThat(pages.page()).isEqualTo("integration/ereferral/auditLog");
    }

    @Test
    void shouldRefuse_withoutEitherRight() throws Exception {
        when(security.hasPrivilege(administrator, "_admin.ereferral", "r", null)).thenReturn(false);

        pages.get(ADDRESS);

        assertThat(pages.refusal()).startsWith("missing required sec object (_admin.ereferral");
        verifyNoInteractions(dao);
    }

    @Test
    void shouldNotExist_outsideOntario() throws Exception {
        assertThat(pages.in("BC").get(ADDRESS).getStatus()).isEqualTo(404);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldAnswerGetOnly_forTheList() throws Exception {
        assertThat(pages.post(ADDRESS).getStatus()).isEqualTo(405);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldListTheEntriesOfThePatient_withUserAndClinicTime() throws Exception {
        SmartAuditLog known = row(12, "999998", 7);
        known.setClientId("FAKE-client");
        known.setErrorCategory("ACCESS_DENIED");
        when(dao.findNewestFirst(eq(7), isNull(), anyInt())).thenReturn(List.of(known, row(11, "FAKE-gone", 7), row(10, null, 7)));

        pages.get(ADDRESS, "demographicNo", " 7 ");

        assertThat(pages.attribute("auditEntries")).asInstanceOf(list(EReferralAuditEntryDto.class)).containsExactly(
                new EReferralAuditEntryDto("2026-12-24 07:05:09", "FAKE-Admin, Ada (999998)", 7, "FAKE-client",
                        "FHIR_READ:Patient", "DENIED", "ACCESS_DENIED", "corr"),
                new EReferralAuditEntryDto("2026-12-24 07:05:09", "FAKE-gone", 7, null,
                        "FHIR_READ:Patient", "DENIED", null, "corr"),
                new EReferralAuditEntryDto("2026-12-24 07:05:09", null, 7, null,
                        "FHIR_READ:Patient", "DENIED", null, "corr"));
        assertThat(pages.attribute("auditNextAfter")).isNull();
        assertThat(pages.response().getHeader("Cache-Control")).isEqualTo("no-store");
        log.verify(() -> LogAction.addLog(administrator, LogConst.READ, "ereferral", "auditLog", "7", null));
    }

    @Test
    void shouldLeadToTheNextPage_whenThereIsMore() throws Exception {
        when(dao.findNewestFirst(isNull(), eq(200L), anyInt())).thenAnswer(call -> LongStream.range(0, call.getArgument(2, Integer.class))
                .mapToObj(place -> row(199 - place, "999998", 7)).toList());

        pages.get(ADDRESS, "after", "200");

        assertThat(pages.attribute("auditEntries")).asInstanceOf(list(EReferralAuditEntryDto.class)).hasSize(50);
        assertThat(pages.attribute("auditNextAfter")).as("the last row on this page").isEqualTo(150L);
        assertThat(pages.attribute("auditContinued")).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE-DOE", "0", "-7", "7 8", "99999999999", "2147483648"})
    void shouldAskForANumber_insteadOfListingEverybody(String entered) throws Exception {
        pages.get(ADDRESS, "demographicNo", entered);

        assertThat(pages.page()).isEqualTo("integration/ereferral/auditLog");
        assertThat(pages.attribute("auditFilterInvalid")).isEqualTo(true);
        assertThat(pages.attribute("auditDemographicNo")).isEqualTo(entered);
        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"first", "0", "-3"})
    void shouldRefuseThePage_whenItsPlaceIsNoNumber(String place) throws Exception {
        assertThat(pages.get(ADDRESS, "after", place).getStatus()).isEqualTo(400);
        verifyNoInteractions(dao);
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
