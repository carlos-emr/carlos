/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService;
import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService.Position;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("admin")
@DisplayName("Page Update Patient Provider")
class UpdateDemographicProviderJspIntegrationTest {

    private static final DemographicProviderReassignmentService REASSIGNMENTS =
            mock(DemographicProviderReassignmentService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        ProviderManager2 providers = mock(ProviderManager2.class);
        when(providers.getProviders(any(), eq(true)))
                .thenReturn(List.of(provider("101", "FAKE-Adams"), provider("102", "FAKE-<b>Baker")));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/updatedemographicprovider.jsp")
                .controller(UpdateDemographicProviderController.class,
                        () -> new UpdateDemographicProviderController(REASSIGNMENTS, providers))
                .bean(SecurityInfoManager.class, rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Provider provider(String number, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setLastName(lastName);
        provider.setFirstName("Provider");
        return provider;
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().document();
    }

    @ParameterizedTest
    @CsvSource({"ADDMRP, MRP, Most Responsible Provider (MRP)", "ADDAPPT1, NURSE, Nurse", "ADDAPPT2, MIDWIFE, Midwife",
            "ADDAPPT, RESIDENT, Resident"})
    void shouldReassignForThePositionOfTheForm_whenItsButtonIsPressed(String name, Position position, String title)
            throws Exception {
        Element form = open("/admin/UpdateDemographicProvider").expectFirst("form[name=" + name + "]");
        assertThat(form.expectFirst("b").text()).isEqualTo(title);
        assertThat(form.select("[name=oldcust] option").eachAttr("value")).containsExactly("", "101", "102");
        assertThat(form.select("[name=newcust] option").eachText())
                .containsExactly("Provider", "FAKE-Adams, Provider", "FAKE-<b>Baker, Provider");
        assertThat(form.select("[name=last_name_from] option")).hasSize(26);
        select(form, "oldcust", "101");
        select(form, "newcust", "102");
        select(form, "last_name_from", "B");
        select(form, "last_name_to", "Y");

        JspRenderServer.RenderedPage answer = server.press(form.expectFirst("[type=submit]"))
                .render(setup -> PageServletFixture.signIn(setup.getSession()));

        assertThat(answer.status()).isEqualTo(302);
        verify(REASSIGNMENTS).reassign(any(), eq(position), eq("101"), eq("102"), eq("B"), eq("Y"));
    }

    private static void select(Element form, String field, String value) {
        form.select("[name=" + field + "] option").removeAttr("selected");
        form.expectFirst("[name=" + field + "] option[value=" + value + "]").attr("selected", "");
    }

    @Test
    void shouldSayHowManyRecordsChanged_afterTheChange() throws Exception {
        assertThat(open("/admin/UpdateDemographicProvider?changed=0").body().text())
                .contains("0 record(s) have been updated.");
        assertThat(open("/admin/UpdateDemographicProvider").body().text()).doesNotContain("have been updated");
    }
}
