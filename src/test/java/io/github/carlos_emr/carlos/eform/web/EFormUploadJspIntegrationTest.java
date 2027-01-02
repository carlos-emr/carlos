/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Renders {@code /WEB-INF/jsp/eform/partials/upload.jsp} to verify that fields are repopulated
 * and safely encoded after a refused upload, and left empty when no form object is present.
 */
@Tag("integration")
@Tag("eform")
class EFormUploadJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/eform/partials/upload.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecRoleDao roles = mock(SecRoleDao.class);
        when(roles.findAll()).thenReturn(List.of(role("doctor"), role("nurse")));
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .bean(SecRoleDao.class, roles)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static SecRole role(String name) {
        SecRole role = new SecRole();
        role.setName(name);
        return role;
    }

    @Test
    void shouldRepopulateAndEncodeFields_whenUploadIsRefused() throws Exception {
        EFormUploadForm submitted = new EFormUploadForm(
                "FAKE \"<b>name</b>\"",
                "FAKE \"subj\"",
                true,
                false,
                "doctor");

        RenderedPage rendered = server.render(PAGE, request -> {
            request.setAttribute("page",
                    new io.github.carlos_emr.carlos.eform.viewmodel.EFormUploadViewModel(List.of("doctor", "nurse")));
            request.setAttribute("uploadForm", submitted);
            request.setAttribute("actionErrors", List.of("FAKE upload refused"));
        }).assertOk();
        Document page = rendered.document();

        assertThat(page.select(".alert-danger").text()).contains("FAKE upload refused");
        assertThat(page.select("input[name=formName]").attr("value")).isEqualTo("FAKE \"<b>name</b>\"");
        assertThat(page.select("input[name=formSubject]").attr("value")).isEqualTo("FAKE \"subj\"");
        assertThat(rendered.body()).doesNotContain("<b>name</b>");
        assertThat(page.select("select[name=roleType] option[selected]").eachAttr("value")).containsExactly("doctor");
        assertThat(page.select("input[name=showLatestFormOnly]").hasAttr("checked")).isTrue();
        assertThat(page.select("input[name=patientIndependent]").hasAttr("checked")).isFalse();
    }

    @Test
    void shouldRenderEmptyFields_whenNoUploadFormIsPresent() throws Exception {
        Document page = server.render(PAGE, request -> request.setAttribute("page",
                new io.github.carlos_emr.carlos.eform.viewmodel.EFormUploadViewModel(List.of("doctor", "nurse"))))
                .assertOk().document();

        assertThat(page.select("input[name=formName]").attr("value")).isEmpty();
        assertThat(page.select("input[name=formSubject]").attr("value")).isEmpty();
        assertThat(page.select("select[name=roleType] option[selected]").eachAttr("value")).containsExactly("");
        assertThat(page.select("input[name=showLatestFormOnly]").hasAttr("checked")).isFalse();
        assertThat(page.select("input[name=patientIndependent]").hasAttr("checked")).isFalse();
    }
}
