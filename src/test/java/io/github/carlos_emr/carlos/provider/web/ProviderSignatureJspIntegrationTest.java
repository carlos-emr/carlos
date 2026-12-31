/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSignatureStampService;
import io.github.carlos_emr.carlos.provider.service.ProviderTextSignatureService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The pages on which a provider types the text signature and reads what was stored. */
@Tag("integration")
@Tag("provider")
class ProviderSignatureJspIntegrationTest {

    private static final String SELF = "999998";
    private static final String FORM = "form[action=/carlos/EnterSignature]";
    private static final ResourceBundle TEXTS = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

    private static final ProviderExtDao signatures = mock(ProviderExtDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private ProviderExt stored;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/provider/editSignature.jsp", "/WEB-INF/jsp/provider/providerSignature.jsp")
                .controller(ProviderSignatureController.class, () -> new ProviderSignatureController(
                        new ProviderTextSignatureService(signatures),
                        new ProviderSignatureStampService(mock(UserPropertyDAO.class))))
                .grantRole("doctor", "x", rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void startWithAStoredSignature() {
        stored = new ProviderExt();
        stored.setProviderNo(SELF);
        stored.setSignature("FAKE stored signature");
        when(signatures.find(SELF)).thenReturn(stored);
        clearInvocations(signatures);
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        });
    }

    private static JspRenderServer.RenderedPage save(String signature) throws Exception {
        return send(server.open("/EnterSignature").parameter("signature", signature).post());
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE \"Dr\" <b>&", ""})
    void shouldOfferTheStoredSignature_forAChange(String signature) throws Exception {
        stored.setSignature(signature);

        Document page = send(server.open("/provider/ViewEditSignature")).assertOk().document();

        assertThat(page.expectFirst(FORM + " input[name=signature]").val()).isEqualTo(signature);
        assertThat(page.expectFirst("label[for=signature]").text()).isEqualTo(TEXTS.getString("provider.editSignature.msgEdit").strip());
        assertThat(page.expectFirst(FORM + " input[type=submit]").val()).isEqualTo(TEXTS.getString("provider.editSignature.btnUpdate"));
        assertThat(page.select("[role=alert]")).isEmpty();
    }

    @Test
    void shouldShowAnEmptyForm_withoutASignature() throws Exception {
        stored.setSignature(null);

        Document page = send(server.open("/provider/ViewEditSignature")).assertOk().document();

        assertThat(page.expectFirst(FORM + " input[name=signature]").val()).isEmpty();
        assertThat(page.expectFirst("label[for=signature]").text()).isEqualTo(TEXTS.getString("provider.editSignature.msgNew").strip());
        assertThat(page.expectFirst(FORM + " input[type=submit]").val()).isEqualTo(TEXTS.getString("provider.editSignature.btnSubmit"));
    }

    @Test
    void shouldKeepTheTypedSignatureOnTheForm_whenItIsTooLong() throws Exception {
        String typed = "FAKE " + "s".repeat(251);

        JspRenderServer.RenderedPage page = save(typed);

        assertThat(page.status()).isEqualTo(400);
        Document form = page.document();
        assertThat(form.select("[role=alert]").text()).isEqualTo(TEXTS.getString("provider.editSignature.msgTooLong"));
        assertThat(form.expectFirst(FORM + " input[name=signature]").val()).isEqualTo(typed);
        assertThat(form.expectFirst(FORM + " input[type=submit]").val()).isEqualTo(TEXTS.getString("provider.editSignature.btnUpdate"));
        assertThat(stored.getSignature()).isEqualTo("FAKE stored signature");
        verify(signatures, never()).merge(any());
    }

    @Test
    void shouldStoreAndShowTheWholeSignature_whenItFits() throws Exception {
        String typed = "FAKE " + "\uD83D\uDE00".repeat(250);

        Document page = save(typed).assertOk().document();

        assertThat(stored.getSignature()).isEqualTo(typed);
        verify(signatures).merge(stored);
        assertThat(page.expectFirst("td.MainTableRightColumn u").text()).isEqualTo(typed);
        assertThat(page.expectFirst("td.MainTableRightColumn a").attr("href")).isEqualTo("/carlos/provider/ViewEditSignature");
    }

    @Test
    void shouldShowTheSignatureAsText_whateverItHolds() throws Exception {
        Document page = save("FAKE <script>alert(1)</script>").assertOk().document();

        assertThat(page.expectFirst("td.MainTableRightColumn u").text()).isEqualTo("FAKE <script>alert(1)</script>");
        assertThat(page.select("td.MainTableRightColumn script")).isEmpty();
    }
}
