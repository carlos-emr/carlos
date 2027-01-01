/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.eform.web.EFormLibraryViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The eForm image list and the picture box of the eForm Generator write names that came with an imported
 * eForm package. They have to stay text.
 */
@DisplayName("eForm image names")
@Tag("integration")
@Tag("eform")
class EFormImageListJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/eform/efmimagemanager.jsp";
    private static final String GENERATOR = "/WEB-INF/jsp/eform/eformGenerator.jsp";
    private static final String ADDRESS = "/carlos/eform/displayImage?imagefile=";

    @TempDir
    static Path directory;
    private static Path images;
    private static JspRenderServer server;
    private static String previousImages;
    private static EFormLibraryViewModelAssembler assembler;

    @BeforeAll
    static void startServer() throws Exception {
        images = Files.createDirectory(directory.resolve("images"));
        previousImages = CarlosProperties.getInstance().getProperty("EFORM_IMAGES_DIR");
        CarlosProperties.getInstance().setProperty("EFORM_IMAGES_DIR", images.toString());
        assembler = new EFormLibraryViewModelAssembler(mock(SecurityInfoManager.class), mock(SecRoleDao.class));
        server = JspRenderServer.builder(directory).jsp(PAGE).jsp(GENERATOR).grantRole("admin", "x").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (previousImages == null) {
            CarlosProperties.getInstance().remove("EFORM_IMAGES_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("EFORM_IMAGES_DIR", previousImages);
        }
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "FAKE<svg onload=window.x=1>.png",
            "FAKE\"><img src=x onerror=window.x=1>.png",
            "FAKE'); window.x=1; ('.png",
            "FAKE &lt;b&gt; & 100% + #1 ?a=b.png"})
    void shouldKeepEveryImageNameAsText_forStoredNames(String name) throws Exception {
        Element row = onlyRow(name);

        assertThat(row.select("svg, img, script")).isEmpty();
        assertThat(row.child(0).attr("title")).isEqualTo(name);
        Element link = row.selectFirst("a.viewImage");
        assertThat(link.text()).isEqualTo(name);
        assertThat(link.attr("data-on-click")).isEqualTo("eform.showImage");
        String href = link.attr("href");
        assertThat(href).startsWith(ADDRESS);
        String value = href.substring(ADDRESS.length());
        assertThat(value).matches("[A-Za-z0-9%._~*!-]+");
        assertThat(URLDecoder.decode(value, StandardCharsets.UTF_8)).isEqualTo(name);
        assertThat(row.selectFirst("button").attr("data-filename")).isEqualTo(name);
    }

    @Test
    void shouldOpenTheImage_forOrdinaryName() throws Exception {
        Element row = onlyRow("FAKE_logo-2.png");

        assertThat(row.selectFirst("a.viewImage").attr("href"))
                .isEqualTo(ADDRESS + "FAKE_logo-2.png");
        assertThat(row.selectFirst("button").attr("data-on-click")).isEqualTo("eform.deleteImage");
        assertThat(row.selectFirst("button").attr("data-filename")).isEqualTo("FAKE_logo-2.png");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "FAKE<svg onload=window.x=1>.png",
            "FAKE\"><img src=x onerror=window.x=1>.png",
            "FAKE &lt;b&gt; & 100% + #1 ?a=b.png",
            "FAKE_logo-2.png"})
    void shouldOfferEveryImageNameAsText_forGeneratorPictureBox(String name) throws Exception {
        Document page = render(GENERATOR, name);

        assertThat(page.select("svg, [onerror]")).isEmpty();
        assertThat(page.select("#imageName option")).hasSize(2);
        Element option = page.select("#imageName option").last();
        assertThat(option.children()).isEmpty();
        assertThat(option.attr("value")).isEqualTo(name);
        assertThat(option.text()).isEqualTo(name);
    }

    @Test
    void shouldNameBothSignatureRules_forAScreenReader() throws Exception {
        List<String> names = FieldNames.of(render(GENERATOR, "FAKE_logo-2.png"), "input[type=radio][name=D]");

        assertThat(names).hasSize(2);
        assertThat(names.getFirst()).startsWith("MRP Signature by Delegation ");
        assertThat(names.getLast()).isEqualTo("Strict User Signatures Only signed in users can stamp");
    }

    private static Element onlyRow(String name) throws Exception {
        Document page = render(PAGE, name);
        assertThat(page.select("#tblImage tbody tr")).hasSize(1);
        return page.selectFirst("#tblImage tbody tr");
    }

    /** Opens a page while the clinic has exactly one image. */
    private static Document render(String page, String imageName) throws Exception {
        Path image = Files.createFile(images.resolve(imageName));
        try {
            return server.render(page, request -> {
                request.getSession().setAttribute("userrole", "admin");
                request.getSession().setAttribute("user", "999998");
                if (PAGE.equals(page)) {
                    request.setAttribute("page", assembler.assembleImageManager(request));
                } else {
                    request.setAttribute("page", assembler.assembleGenerator(request));
                }
            }).assertOk().document();
        } finally {
            Files.delete(image);
        }
    }
}
