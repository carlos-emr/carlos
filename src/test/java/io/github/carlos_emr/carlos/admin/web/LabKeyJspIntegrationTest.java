/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.admin.service.LabKeyPairService;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeyStatus;
import io.github.carlos_emr.carlos.admin.service.LabKeyPairService.ClientKeys;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.OscarKeyDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.PublicKeyDao;
import io.github.carlos_emr.carlos.commn.model.OscarKey;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.PublicKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The pages of the key pairs, with the form for a new one.
 *
 * @since 2026-12-31
 */
@Tag("integration")
@Tag("admin")
@DisplayName("Key pairs of the programs of the labs, in their pages")
class LabKeyJspIntegrationTest {

    private static final LabKeyPairService KEYS = mock(LabKeyPairService.class);
    private static final OscarKeyDao CARLOS_KEYS = mock(OscarKeyDao.class);
    private static final PublicKeyDao CLIENT_KEYS = mock(PublicKeyDao.class);
    private static final ProfessionalSpecialistDao SPECIALISTS = mock(ProfessionalSpecialistDao.class);

    @TempDir
    static Path directory;

    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/keygen/createKey.jsp", "/WEB-INF/jsp/admin/keygen/keyManager.jsp")
                .grantRole("admin", "x", rights)
                .controller(LabKeyController.class, () -> new LabKeyController(KEYS,
                        new KeyManagerViewModelAssembler(CARLOS_KEYS, CLIENT_KEYS, SPECIALISTS)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static JspRenderServer.RenderedPage render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "admin");
        });
    }

    private static Document answer(JspRenderServer.Request request) throws Exception {
        return render(request).assertOk().document();
    }

    /** Fills in the form of the page as it stands and presses its button. */
    private static Document create(String name, String type) throws Exception {
        JspRenderServer.RenderedPage opened = render(server.open("/admin/ViewKeygenCreateKey"));
        Document page = opened.assertOk().document();
        assertThat(page.expectFirst("#fail").attr("style")).isEqualTo("display:none;");
        assertThat(page.expectFirst("#fail").text()).isEmpty();
        page.expectFirst("#name").val(name);
        page.select("#selection option").removeAttr("selected");
        page.expectFirst("#selection option[value=" + type + "]").attr("selected", "selected");
        String session = opened.header("Set-Cookie").orElseThrow().split(";")[0];
        return answer(server.press(page.expectFirst("form [type=submit]")).header("Cookie", session));
    }

    @Test
    void shouldShowInRedWhyThereIsNoKeyFile_afterTheFormWasSent() throws Exception {
        when(KEYS.createClientKeys(any(), eq("fake-lab"), eq("GDML"))).thenReturn(new ClientKeys(ClientKeyStatus.NAME_TAKEN, null, null));

        Document answer = create("fake-lab", "GDML");

        assertThat(answer.expectFirst("#fail").attr("style")).isEqualTo("display:block;");
        assertThat(answer.expectFirst("#fail span[style='color: red;']").text())
                .isEqualTo("Failed: Key pair has already been created for the service 'fake-lab'");
        assertThat(answer.select("form [type=submit]")).hasSize(1);
        assertThat(answer.expectFirst("form [name=carlosFormSubmission]").val()).as("a token of its own").hasSize(36);
    }

    @Test
    void shouldConfirmTheKeyPairOfCarlos_withoutRed() throws Exception {
        when(KEYS.createCarlosKeys(any())).thenReturn(true);

        Document answer = create("oscar", "ALPHA");

        assertThat(answer.expectFirst("#fail").text()).isEqualTo("CARLOS key pair created successfully");
        assertThat(answer.select("#fail span")).isEmpty();
    }

    @Test
    void shouldListProgramsAndSpecialists_withoutAnyPrivateKey() throws Exception {
        OscarKey carlos = new OscarKey();
        carlos.setPublicKey("FAKEcarlos+/=");
        when(CARLOS_KEYS.find("oscar")).thenReturn(carlos);
        when(CLIENT_KEYS.findAll()).thenReturn(List.of(program("fake-lab", "CML"), program("fake-<b>", "GDML")));
        when(SPECIALISTS.findAll()).thenReturn(List.of(specialist(7, "FAKE-O'Neil", "\"Ann\" & Bo")));

        Document page = answer(server.open("/admin/ViewKeygenKeyManager"));

        assertThat(page.select("#selectKeyList option").eachAttr("value")).containsExactly("fake-lab", "fake-<b>");
        assertThat(page.select("#selectKeyList option").eachText()).containsExactly("fake-lab (CML)", "fake-<b> (GDML)");
        assertThat(page.select("#selectProfessionalSpecialistList option").eachAttr("value")).containsExactly("", "7");
        assertThat(page.select("#selectProfessionalSpecialistList option").eachText())
                .containsExactly("-- none --", "FAKE-O'Neil, \"Ann\" & Bo (7)");
        assertThat(page.body().text()).contains("FAKEcarlos+/=");
        assertThat(page.outerHtml()).doesNotContain("FAKEprivate");
    }

    @Test
    void shouldStayEmpty_beforeTheFirstKeyPair() throws Exception {
        when(CARLOS_KEYS.find("oscar")).thenReturn(null);
        when(CLIENT_KEYS.findAll()).thenReturn(List.of());
        when(SPECIALISTS.findAll()).thenReturn(List.of());

        Document page = answer(server.open("/admin/ViewKeygenKeyManager"));

        assertThat(page.select("#selectKeyList option")).isEmpty();
        assertThat(page.select("#selectProfessionalSpecialistList option").eachText()).containsExactly("-- none --");
        assertThat(page.body().text()).doesNotContain("null");
    }

    private static PublicKey program(String name, String type) {
        PublicKey key = new PublicKey();
        key.setService(name);
        key.setType(type);
        key.setBase64EncodedPrivateKey("FAKEprivate");
        return key;
    }

    private static ProfessionalSpecialist specialist(int number, String lastName, String firstName) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist(number);
        specialist.setLastName(lastName);
        specialist.setFirstName(firstName);
        return specialist;
    }
}
