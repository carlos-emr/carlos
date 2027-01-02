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
import io.github.carlos_emr.carlos.billings.ca.on.assembler.AddEditServiceCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister.AddEditServiceCodeResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The administration of the OHIP service codes: every operation has an address of its own. */
@DisplayName("ServiceCodeController")
@Tag("unit")
@Tag("billing")
class ServiceCodeControllerUnitTest {

    private static final String PAGE = "/billing/CA/ON/AddEditServiceCode";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AddEditServiceCodeViewModelAssembler editor = mock(AddEditServiceCodeViewModelAssembler.class);
    private final ServiceCodePersister serviceCodes = mock(ServiceCodePersister.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ServiceCodeController.class,
            () -> new ServiceCodeController(editor, serviceCodes));

    private final AddEditServiceCodeViewModel page =
            new AddEditServiceCodeViewModel("info", "FAKE message", null, new Properties(), Map.of(), List.of());
    private final AddEditServiceCodeResult result =
            new AddEditServiceCodeResult("success", "FAKE result", null, new Properties(), Map.of());

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(true);
        when(editor.afterSave(result)).thenReturn(page);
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
        when(editor.search("A001A")).thenReturn(page);

        assertShown(form("Search"));
    }

    @Test
    void shouldShowTheEntry_whichWasChosen() throws Exception {
        when(editor.chooseEntry("A001A", 17)).thenReturn(page);

        assertShown(form("Entry"));
    }

    @Test
    void shouldChangeTheChosenEntry_withTheValuesOfTheForm() throws Exception {
        when(serviceCodes.saveEntry(sentValues())).thenReturn(result);

        assertShown(form("Save"));
    }

    @Test
    void shouldAddAnEntry_withTheValuesOfTheForm() throws Exception {
        when(serviceCodes.addEntry(sentValues())).thenReturn(result);

        assertShown(form("Add"));
    }

    @ParameterizedTest
    @CsvSource({"Entry,''", "Entry,x", "Save,x", "Add,x"})
    void shouldAnswer400_whenTheEntryIsNotANumber(String operation, String entryNo) throws Exception {
        MockHttpServletRequest request = form(operation);
        request.setParameter("billingservice_no", entryNo);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(editor, serviceCodes);
    }

    @ParameterizedTest
    @CsvSource({"submitFrm,Save", "submitFrm,Search", "action,single17"})
    void shouldAnswer400_whenThePageIsAskedForAnOperation(String parameter, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", PAGE);
        request.setParameter(parameter, value);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(editor, serviceCodes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Search", "Entry", "Save", "Add"})
    void shouldAnswer405_forGet(String operation) throws Exception {
        MockHttpServletResponse response = pages.send(pages.signedIn("GET", PAGE + operation));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Search", "Entry", "Save", "Add"})
    void shouldAnswer403_withoutTheRight(String operation) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(false);

        MockHttpServletRequest request = operation.isEmpty() ? pages.signedIn("GET", PAGE) : form(operation);

        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(editor, serviceCodes);
    }

    private MockHttpServletRequest form(String operation) {
        MockHttpServletRequest request = pages.signedIn("POST", PAGE + operation);
        request.setParameters(Map.ofEntries(Map.entry("searchedCode", "A001A"), Map.entry("service_code", "A001A"),
                Map.entry("billingservice_no", "17"), Map.entry("description", "FAKE fee"), Map.entry("value", ""),
                Map.entry("percentage", "0.25"), Map.entry("billingservice_date", "2026-01-01"),
                Map.entry("termination_date", "9999-12-31"), Map.entry("sliFlag", "true"),
                Map.entry("servicecode_style", "3,color:red"), Map.entry("min", "1"), Map.entry("max", "9")));
        return request;
    }

    private static ServiceCodeForm sentValues() {
        return new ServiceCodeForm("A001A", "A001A", 17, "FAKE fee", "", "0.25", "2026-01-01", "9999-12-31", true,
                "3,color:red", "1", "9");
    }

    private void assertShown(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/addEditServiceCode.jsp");
        assertThat(request.getAttribute("addEditModel")).isSameAs(page);
    }
}
