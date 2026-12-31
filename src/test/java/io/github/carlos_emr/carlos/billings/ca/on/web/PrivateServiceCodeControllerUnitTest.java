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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnEditPrivateCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister.PrivateCodeResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The administration of the private service codes: every operation has an address of its own. */
@DisplayName("PrivateServiceCodeController")
@Tag("unit")
@Tag("billing")
class PrivateServiceCodeControllerUnitTest {

    private static final String PAGE = "/billing/CA/ON/ViewBillingONEditPrivateCode";
    private static final String OPERATION = "/billing/CA/ON/BillingONPrivateCode";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingOnEditPrivateCodeViewModelAssembler editor = mock(BillingOnEditPrivateCodeViewModelAssembler.class);
    private final ServiceCodePersister serviceCodes = mock(ServiceCodePersister.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, PrivateServiceCodeController.class,
            () -> new PrivateServiceCodeController(editor, serviceCodes));

    private final BillingOnEditPrivateCodeViewModel page =
            new BillingOnEditPrivateCodeViewModel("info", "FAKE message", null, false, Map.of(), List.of());
    private final PrivateCodeResult result = new PrivateCodeResult("info", "FAKE result", "X1");

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(true);
        when(editor.afterChange(result)).thenReturn(page);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldAskForASearch_whenThePageIsOpened() throws Exception {
        when(editor.beforeSearch()).thenReturn(page);

        assertShown(pages.signedIn("GET", PAGE));
    }

    @Test
    void shouldShowTheCode_whichWasSearched() throws Exception {
        when(editor.search("X1")).thenReturn(page);

        assertShown(form("Search"));
    }

    @Test
    void shouldChangeTheCode_withTheValuesOfTheForm() throws Exception {
        when(serviceCodes.savePrivateCode(sentValues())).thenReturn(result);

        assertShown(form("Save"));
    }

    @Test
    void shouldAddTheCode_withTheValuesOfTheForm() throws Exception {
        when(serviceCodes.addPrivateCode(sentValues())).thenReturn(result);

        assertShown(form("Add"));
    }

    @Test
    void shouldDeleteTheCode_whichIsInTheBox() throws Exception {
        when(serviceCodes.deletePrivateCode("X1")).thenReturn(result);

        assertShown(form("Delete"));
    }

    static Stream<RuntimeException> concurrentChanges() {
        return Stream.of(new OptimisticLockException("FAKE"), new PessimisticLockException("FAKE"),
                new LockTimeoutException("FAKE"), new OptimisticLockingFailureException("FAKE"));
    }

    @ParameterizedTest
    @MethodSource("concurrentChanges")
    void shouldAnswer409_whenAnotherUserChangesTheCodesAtTheSameMoment(RuntimeException conflict) throws Exception {
        when(serviceCodes.savePrivateCode(any())).thenThrow(conflict);

        MockHttpServletResponse response = pages.send(form("Save"));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).isEqualTo("Please search the service code first.");
    }

    @Test
    void shouldAnswer500_whenTheCodeCannotBeStored() throws Exception {
        when(serviceCodes.savePrivateCode(any())).thenThrow(new IllegalStateException("FAKE storage failure"));

        assertThat(pages.send(form("Save")).getStatus()).isEqualTo(500);
    }

    @ParameterizedTest
    @CsvSource({"submit,Save", "submit,Delete", "action,add_X1"})
    void shouldAnswer400_whenThePageIsAskedForAnOperation(String parameter, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", PAGE);
        request.setParameter(parameter, value);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(editor, serviceCodes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Search", "Save", "Add", "Delete"})
    void shouldAnswer405_forGet(String operation) throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn("GET", OPERATION + operation));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Search", "Save", "Add", "Delete"})
    void shouldAnswer403_withoutTheRight(String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(false);

        MockHttpServletRequest request = operation.isEmpty() ? pages.signedIn("GET", PAGE) : form(operation);

        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(editor, serviceCodes);
    }

    private MockHttpServletRequest form(String operation) {
        MockHttpServletRequest request = pages.signedIn("POST", OPERATION + operation);
        request.setParameters(Map.of("searchedCode", "X1", "service_code", "X1", "description", "FAKE note",
                "value", "10.00", "gstCheck", "on", "gstFlag", "1", "billingservice_date", "2026-01-15"));
        return request;
    }

    private static PrivateServiceCodeForm sentValues() {
        return new PrivateServiceCodeForm("X1", "X1", "FAKE note", "10.00", "2026-01-15", "1");
    }

    private void assertShown(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/billingONEditPrivateCode.jsp");
        assertThat(request.getAttribute("privateCodeModel")).isSameAs(page);
    }
}
