/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.signature.action;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.library.eforms.SignatureControlController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@DisplayName("Signatures on eForms: the script and the pad that it opens")
class SignaturePagesJspIntegrationTest {

    private static final String SWITCH = "eform_signature_enabled";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static CsrfGuardFixture csrf;

    private String switchBefore;

    @BeforeAll
    static void startServer() throws Exception {
        csrf = CsrfGuardFixture.loadShippedConfiguration();
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/signature_pad/tabletSignature.jsp", "/WEB-INF/jsp/library/eforms/signatureControl.jsp")
                .controller(TabletSignatureController.class, () -> new TabletSignatureController(rights))
                .controller(SignatureControlController.class, SignatureControlController::new)
                .bean(SecurityInfoManager.class, rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (csrf != null) {
            csrf.close();
        }
    }

    @BeforeEach
    void rememberTheSwitch() {
        switchBefore = CarlosProperties.getInstance().getProperty(SWITCH);
    }

    @AfterEach
    void restoreTheSwitch() {
        if (switchBefore == null) {
            CarlosProperties.getInstance().remove(SWITCH);
        } else {
            CarlosProperties.getInstance().setProperty(SWITCH, switchBefore);
        }
    }

    @Test
    void shouldSendTheDrawing_withTheCaptureOfThePad() throws Exception {
        JspRenderServer.RenderedPage pad = server.open("/signature_pad/tabletSignature?inWindow=true&saveToDB=true&demographicNo=42")
                .render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk();

        Document page = pad.document();
        assertThat(page.expectFirst("#signatureForm").attr("action")).isEqualTo("/carlos/signature_pad/SaveSignatureUpload");
        assertThat(page.expectFirst("[name=ModuleType]").val()).isEqualTo("E_FORM");
        assertThat(page.expectFirst("[name=demographicNo]").val()).isEqualTo("42");
        assertThat(page.expectFirst("[name=saveToDB]").val()).isEqualTo("true");
        String capture = page.expectFirst("[name=signatureRequestId]").val();
        assertThat(capture).isNotBlank();
        // The number is random, and the encoder writes some last letters as an escape.
        String inScript = SafeEncode.forJavaScriptBlock(capture);
        assertThat(pad.body()).contains("var requestIdKey = \"" + inScript + "\"", "&signatureRequestId=" + inScript + "\"");
    }

    @Test
    void shouldSpeakTheLanguageOfTheUser_inTheScript() throws Exception {
        CarlosProperties.getInstance().setProperty(SWITCH, "true");

        assertThat(script("fr")).contains("La signature enregistr", "La nouvelle signature n");
        assertThat(script("en")).contains("The saved signature cannot be shown here.");
    }

    @Test
    void shouldSendAnEmptyScript_whereEFormsAreNotSigned() throws Exception {
        CarlosProperties.getInstance().setProperty(SWITCH, "false");

        assertThat(script("en")).isBlank();
    }

    /**
     * The address with {@code .jsp} belongs to the page servlet through {@code web.xml}, which this server does not read.
     * The texts stand in the script with their blanks encoded.
     */
    private static String script(String language) throws Exception {
        return server.open("/library/eforms/signatureControl").header("Accept-Language", language)
                .render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().body().replace("\\x20", " ");
    }
}
