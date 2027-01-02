/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService;
import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService.Position;
import io.github.carlos_emr.carlos.admin.web.UpdateDemographicProviderViewModel.ProviderOption;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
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

@DisplayName("Update Patient Provider")
@Tag("unit")
@Tag("fast")
@Tag("admin")
class UpdateDemographicProviderControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/WEB-INF/jsp/admin/updatedemographicprovider.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DemographicProviderReassignmentService reassignments = mock(DemographicProviderReassignmentService.class);
    private final ProviderManager2 providers = mock(ProviderManager2.class);
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        grant("r", true);
        grant("w", true);
        servlet = PageServletFixture.with(rights, UpdateDemographicProviderController.class,
                () -> new UpdateDemographicProviderController(reassignments, providers));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void grant(String level, boolean granted) {
        when(rights.hasPrivilege(any(), eq("_admin.misc"), eq(level), isNull())).thenReturn(granted);
    }

    private static String address(Position position) {
        return "/admin/UpdateDemographicProvider" + position.name().charAt(0)
                + position.name().substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    private MockHttpServletRequest reassignment(String method, Position position) {
        MockHttpServletRequest request = servlet.signedIn(method, address(position));
        request.setParameter("oldcust", "1001");
        request.setParameter("newcust", "1002");
        request.setParameter("last_name_from", "A");
        request.setParameter("last_name_to", "Z");
        return request;
    }

    @Test
    void shouldOfferTheActiveProviders_forAUserWhoMayOnlyRead() throws Exception {
        grant("w", false);
        Provider activeProvider = new Provider();
        activeProvider.setProviderNo("101");
        activeProvider.setLastName("FAKE-Adams");
        activeProvider.setFirstName("Provider");
        when(providers.getProviders(any(), eq(true))).thenReturn(List.of(activeProvider));
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/UpdateDemographicProvider");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        UpdateDemographicProviderViewModel page = (UpdateDemographicProviderViewModel) request.getAttribute("page");
        assertThat(page.providers()).containsExactly(new ProviderOption("101", "FAKE-Adams, Provider"));
        assertThat(page.changed()).isNull();
        verifyNoInteractions(reassignments);
    }

    @ParameterizedTest
    @EnumSource(Position.class)
    void shouldReassignThePatients_atTheAddressOfThePosition(Position position) throws Exception {
        when(reassignments.reassign(any(), eq(position), eq("1001"), eq("1002"), eq("A"), eq("Z"))).thenReturn(3);

        MockHttpServletResponse response = servlet.send(reassignment("POST", position));

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/admin/UpdateDemographicProvider?changed=3");
        verify(reassignments).reassign(any(), eq(position), eq("1001"), eq("1002"), eq("A"), eq("Z"));
    }

    @Test
    void shouldSayHowManyRecordsChanged_afterTheChange() throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", "/admin/UpdateDemographicProvider");
        request.setParameter("changed", "3");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        UpdateDemographicProviderViewModel page = (UpdateDemographicProviderViewModel) request.getAttribute("page");
        assertThat(page.changed()).isEqualTo(3);
    }

    @Test
    void shouldAnswerBadRequest_whenTheServiceRefusesTheValues() throws Exception {
        when(reassignments.reassign(any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("FAKE invalid range"));

        assertThat(servlet.send(reassignment("POST", Position.MRP)).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @EnumSource(Position.class)
    void shouldChangeNothing_withoutTheRightToWrite(Position position) throws Exception {
        grant("w", false);

        assertThat(servlet.send(reassignment("POST", position)).getStatus()).isEqualTo(403);

        verifyNoInteractions(reassignments);
    }

    @ParameterizedTest
    @EnumSource(Position.class)
    void shouldChangeNothing_forAnyMethodButPost(Position position) throws Exception {
        for (String method : List.of("GET", "HEAD", "PUT", "DELETE")) {
            MockHttpServletResponse response = servlet.send(reassignment(method, position));

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).as(method).isEqualTo("POST");
        }
        verifyNoInteractions(reassignments);
    }

    @ParameterizedTest
    @CsvSource({"GET, 400", "HEAD, 400", "POST, 405"})
    void shouldChangeNothing_atTheAddressOfThePage(String method, int status) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, "/admin/UpdateDemographicProvider");
        request.setParameter("update", "UpdateMrp");
        request.setParameter("oldcust5", "1001");
        request.setParameter("newcust5", "1002");

        assertThat(servlet.send(request).getStatus()).isEqualTo(status);

        verifyNoInteractions(reassignments);
    }

    @Test
    void shouldRefuseThePage_withoutTheRightToRead() throws Exception {
        grant("r", false);

        assertThat(servlet.send(servlet.signedIn("GET", "/admin/UpdateDemographicProvider")).getStatus()).isEqualTo(403);
    }
}
