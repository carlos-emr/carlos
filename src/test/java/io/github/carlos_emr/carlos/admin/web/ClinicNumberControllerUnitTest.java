/*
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
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.ClinicNumberService;
import io.github.carlos_emr.carlos.admin.service.ClinicNumberService.ClinicNumber;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Administration &gt; Manage Clinic NBR Codes. The page lists and removes the codes by the number of their row, never
 * by their value (#4809): the value of one code can be the row number of another.
 *
 * @since 2026-10-17
 */
@Tag("unit")
@Tag("admin")
@DisplayName("RMA codes of the clinic (#4809)")
class ClinicNumberControllerUnitTest extends CarlosUnitTestBase {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ClinicNbrDao codes = mock(ClinicNbrDao.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        servlet = PageServletFixture.with(rights, ClinicNumberController.class,
                () -> new ClinicNumberController(new ClinicNumberService(codes)));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    /** @param fields names and values in turn */
    private MockHttpServletResponse post(String address, String... fields) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("POST", address);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return servlet.send(request);
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        return MAPPER.readTree(response.getContentAsString());
    }

    @Test
    void shouldListTheCodesInUse_forAReader() throws Exception {
        grant("_admin", "r");
        ClinicNbr code = new ClinicNbr("1001", "FAKE North <Clinic>");
        code.setId(7);
        when(codes.findAll()).thenReturn(new ArrayList<>(List.of(code)));
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/ViewClinicNbrManage");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/clinicNbrManage.jsp");

        assertThat(request.getAttribute("clinicNumbers")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .containsExactly(new ClinicNumber(7, "1001", "FAKE North <Clinic>"));
        assertThat(request.getAttribute("serverStartTime")).isInstanceOf(String.class);
        assertThat(request.getAttribute("pageLang")).isEqualTo("en");
    }

    @Test
    void shouldAnswerTheNumberOfTheNewRow_whenACodeIsAdded() throws Exception {
        grant("_admin", "w");
        // The value (4) is the number of another row; the new row is 5.
        when(codes.addEntry("4", "FAKE-NBR new")).thenReturn(5);

        JsonNode answer = json(post("/admin/clinicNbrManageAdd", "nbr", "4", "nbrDesc", "FAKE-NBR new"));

        assertThat(answer).isEqualTo(MAPPER.readTree("""
                {"method": "add", "nbr": "4", "nbrDesc": "FAKE-NBR new", "id": 5, "success": true, "error": ""}"""));
    }

    @Test
    void shouldAnswerNoNumber_whenTheCodeCouldNotBeAdded() throws Exception {
        grant("_admin", "w");

        JsonNode answer = json(post("/admin/clinicNbrManageAdd", "nbr", "4", "nbrDesc", "FAKE-NBR new"));

        assertThat(answer).isEqualTo(MAPPER.readTree("""
                {"method": "add", "nbr": "4", "nbrDesc": "FAKE-NBR new", "success": false,
                 "error": "Add Failure: Could not add entry to database."}"""));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldStoreNothing_forACodeWithoutAValue(String value) throws Exception {
        grant("_admin", "w");

        JsonNode answer = json(value == null ? post("/admin/clinicNbrManageAdd")
                : post("/admin/clinicNbrManageAdd", "nbr", value));

        assertThat(answer.path("success").asBoolean()).isFalse();
        assertThat(answer.path("error").asText()).isEqualTo("Add Failure: Cannot add NBR with empty value.");
        verifyNoInteractions(codes);
    }

    @Test
    void shouldRemoveTheRow_byItsNumber() throws Exception {
        grant("_admin", "w");
        when(codes.removeEntry(5)).thenReturn(5);

        JsonNode answer = json(post("/admin/clinicNbrManageRemove", "nbr", "5"));

        assertThat(answer).isEqualTo(MAPPER.readTree("""
                {"method": "remove", "nbr": 5, "success": true, "error": ""}"""));
        verify(codes).removeEntry(5);
    }

    @Test
    void shouldReportTheFailure_whenThereIsNoSuchRow() throws Exception {
        grant("_admin", "w");

        JsonNode answer = json(post("/admin/clinicNbrManageRemove", "nbr", "5"));

        assertThat(answer.path("success").asBoolean()).isFalse();
        assertThat(answer.path("error").asText()).isEqualTo("Remove Failure: Could not remove entry from database.");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"x", "1.5"})
    void shouldAnswer400_forARowNumberThatIsNoNumber(String number) throws Exception {
        grant("_admin", "w");

        MockHttpServletResponse response = number == null ? post("/admin/clinicNbrManageRemove")
                : post("/admin/clinicNbrManageRemove", "nbr", number);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(codes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/clinicNbrManageAdd", "/admin/clinicNbrManageRemove"})
    void shouldChangeNothing_withoutTheRightToAdministerTheClinic(String address) throws Exception {
        grant("_admin", "r");
        grant("_admin.userAdmin", "w");

        MockHttpServletResponse response = post(address, "nbr", "4");

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(codes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/clinicNbrManageAdd", "/admin/clinicNbrManageRemove"})
    void shouldChangeNothing_forAGet(String address) throws Exception {
        grant("_admin", "w");
        MockHttpServletRequest request = servlet.signedIn("GET", address);
        request.setParameter("nbr", "4");

        assertThat(servlet.send(request).getStatus()).isEqualTo(405);
        verifyNoInteractions(codes);
    }

    @Test
    void shouldGiveACodeAddedOnThePage_theRowNumberAsItsValue() throws Exception {
        String script = Files.readString(Path.of("src/main/webapp/js/clinic-nbr-manage.js"));

        assertThat(script).contains("const optionId = String(payload.id);")
                .contains("option.value = optionId;")
                .contains("els.select.value = optionId;")
                .doesNotContain("option.value = String(payload.nbr)").doesNotContain("val(xml.nbr)");
    }
}
