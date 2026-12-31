/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdGatewayTransactionLogDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * The filters of the ONE Access gateway log page. A filter the page cannot read must never be
 * left out of the search: the list would then hold the calls of all patients while the box still
 * shows the one that was asked for.
 */
@Tag("unit")
@Tag("oneid")
@DisplayName("ONE Access gateway log: filters")
class OneIdAdminGatewayLogUnitTest {

    private static final String INVALID = "oneid.admin.gatewayLog.filterInvalid";
    private static final String FROM_AFTER_TO = "oneid.admin.gatewayLog.filterFromAfterTo";

    private final OneIdProfileRuntimeLoader runtimeLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdGatewayTransactionLogDao dao = mock(OneIdGatewayTransactionLogDao.class);
    private final List<OneIdGatewayTransactionLog> found = List.of(new OneIdGatewayTransactionLog());

    @BeforeEach
    void setUp() {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn("fake-deployment");
        when(runtimeLoader.getTrustRoots()).thenReturn(roots);
        when(dao.findFiltered(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(found);
        when(dao.countFiltered(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(1L);
    }

    @ParameterizedTest(name = "{0}={1} is not searched")
    @CsvSource({
            "demographicNo, 5123456789", "demographicNo, 2147483648", "demographicNo, 3.0", "demographicNo, 1x",
            "demographicNo, 0", "demographicNo, -3",
            "fromDate, 24/12/2026", "toDate, 2026-02-30", "toDate, 2026-1-5",
            // A day outside what the DATETIME columns hold.
            "fromDate, +999999999-12-31", "toDate, 9999-12-31", "fromDate, 0001-01-01"})
    @DisplayName("should name the filter it cannot read and list nothing")
    void shouldListNothing_whenAFilterCannotBeRead(String filter, String typed) throws Exception {
        try (OneIdActionScenario page = open(Map.of(filter, typed, "serviceCode", "DHIR"))) {
            assertThat(page.request.getAttribute("oneIdGatewayFilterErrors")).isEqualTo(Map.of(filter, INVALID));
            assertThat(page.request.getAttribute("oneIdGatewayRows")).isEqualTo(List.of());
            assertThat(page.request.getAttribute("oneIdGatewayTotal")).isEqualTo(0L);
            assertThat(page.request.getAttribute("oneIdGatewayPage")).isEqualTo(1);
            assertThat(page.request.getAttribute("oneIdGatewayTotalPages")).isEqualTo(1);
            // The page then shows what was typed, not a date range nobody asked for.
            assertThat(page.request.getAttribute("oneIdFromDate")).isNull();
            assertThat(page.request.getAttribute("oneIdToDate")).isNull();
            verifyNoInteractions(dao);
        }
    }

    @Test
    @DisplayName("should list nothing when the first day is after the last, and name every filter that is wrong")
    void shouldListNothing_whenTheFirstDayIsAfterTheLast() throws Exception {
        try (OneIdActionScenario page = open(Map.of(
                "fromDate", "2026-12-05", "toDate", "2026-12-01", "demographicNo", "x"))) {
            assertThat(page.request.getAttribute("oneIdGatewayFilterErrors"))
                    .isEqualTo(Map.of("fromDate", FROM_AFTER_TO, "demographicNo", INVALID));
            verifyNoInteractions(dao);
        }
    }

    @Test
    @DisplayName("should search all time for one patient when the number can be read")
    void shouldSearchForThePatient_whenTheNumberCanBeRead() throws Exception {
        try (OneIdActionScenario page = open(Map.of("demographicNo", " 2147483647 "))) {
            assertThat(page.request.getAttribute("oneIdGatewayFilterErrors")).isEqualTo(Map.of());
            assertThat(page.request.getAttribute("oneIdGatewayRows")).isSameAs(found);
            verify(dao).findFiltered(any(), isNull(), eq(Integer.MAX_VALUE), isNull(), isNull(), isNull(), isNull(),
                    isNull(), eq(0), eq(50));
        }
    }

    @Test
    @DisplayName("should search from the start of the first day to the end of the last, which may be one day")
    void shouldSearchWholeDays_whenTheDatesCanBeRead() throws Exception {
        try (OneIdActionScenario page = open(Map.of("fromDate", "2026-12-05", "toDate", "2026-12-05"))) {
            assertThat(page.request.getAttribute("oneIdGatewayFilterErrors")).isEqualTo(Map.of());
            assertThat(page.request.getAttribute("oneIdFromDate")).isEqualTo("2026-12-05");
            assertThat(page.request.getAttribute("oneIdToDate")).isEqualTo("2026-12-05");
            verify(dao).findFiltered(any(), isNull(), isNull(), isNull(), isNull(), isNull(),
                    eq(Instant.parse("2026-12-05T00:00:00Z")), eq(Instant.parse("2026-12-05T23:59:59.999999999Z")),
                    eq(0), eq(50));
        }
    }

    @ParameterizedTest(name = "{0}, region {1}, right granted: {2} -> {3}")
    @CsvSource({"POST,ON,true,405", "GET,ON,false,403", "GET,BC,true,404"})
    @DisplayName("should list nothing for a form, without the right, or outside Ontario")
    void shouldListNothing_whenItMayNot(String method, String region, boolean granted, int status) throws Exception {
        try (OneIdActionScenario page = new OneIdActionScenario(method)) {
            page.region = region;
            if (granted) {
                page.grantOnly("_admin.oneid.audit", "r");
            } else {
                page.grantEverythingBut("_admin.oneid.audit", "r");
            }

            send(page);

            assertThat(page.response.getStatus()).isEqualTo(status);
            verifyNoInteractions(dao);
        }
    }

    @Test
    @DisplayName("should pass the filters for the service, the outcome and the reference on to the search")
    void shouldPassTheFiltersOn_toTheSearch() throws Exception {
        try (OneIdActionScenario page = open(Map.of("serviceCode", "DHIR", "outcomeCategory", "SUCCESS", "ref", "GW-123",
                "fromDate", "2026-12-01", "toDate", "2026-12-05"))) {
            assertThat(page.response.getHeader("Cache-Control")).contains("no-store");
            assertThat(page.request.getAttribute("oneIdGatewayTotal")).isEqualTo(1L);
            verify(dao).findFiltered(any(), isNull(), isNull(), eq("DHIR"), eq("SUCCESS"), eq("GW-123"), any(), any(),
                    eq(0), eq(50));
        }
    }

    @Test
    @DisplayName("should keep to a range of days and to page 10,000 when only the service is filtered")
    void shouldKeepToARange_whenOnlyTheServiceIsFiltered() throws Exception {
        try (OneIdActionScenario page = open(Map.of("serviceCode", "DHIR", "page", "99999999"))) {
            assertThat(page.request.getAttribute("oneIdGatewayPage")).isEqualTo(10_000);
            assertThat((String) page.request.getAttribute("oneIdFromDate")).isNotBlank();
            assertThat((String) page.request.getAttribute("oneIdToDate")).isNotBlank();
            verify(dao).findFiltered(any(), isNull(), isNull(), eq("DHIR"), isNull(), isNull(), any(Instant.class),
                    any(Instant.class), eq((10_000 - 1) * 50), eq(50));
        }
    }

    private OneIdActionScenario open(Map<String, String> filters) throws Exception {
        OneIdActionScenario page = new OneIdActionScenario("GET");
        try {
            page.grantOnly("_admin.oneid.audit", "r");
            page.request.setParameters(filters);
            assertThat(send(page)).isEqualTo("/WEB-INF/jsp/admin/oneid/gatewayLog.jsp");
            return page;
        } catch (Exception | AssertionError failure) {
            // The static mock left open would fail every later test of the thread.
            page.close();
            throw failure;
        }
    }

    private String send(OneIdActionScenario page) throws Exception {
        return page.send(OneIdAdminLogController.class, () -> new OneIdAdminLogController(providerOf(runtimeLoader),
                providerOf(null), providerOf(dao), providerOf(null), providerOf(null), providerOf(null), providerOf(null)),
                "/admin/oneId/gatewayLog");
    }
}
