/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 *
 * Cases come from StrutsGlobalConfigUnitTest.java.
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;

import jakarta.servlet.SessionTrackingMode;
import jakarta.servlet.http.HttpServlet;

import org.apache.catalina.Context;
import org.apache.catalina.mapper.MappingData;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.buf.MessageBytes;
import org.apache.tomcat.util.descriptor.web.WebXml;
import org.apache.tomcat.util.descriptor.web.WebXmlParser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Asks Tomcat which servlet of the shipped {@code web.xml} answers an address.
 *
 * <p>The page servlet stands at {@code /}, so it answers everything that no other servlet claims. Two
 * mistakes would otherwise go unnoticed: a pattern that takes an address away from a page, and a file of the
 * application that nobody serves, or that everybody can read.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("security")
@DisplayName("Servlets of web.xml")
class WebXmlServletMappingUnitTest {

    private static final Path WEBAPP = Path.of("src/main/webapp");
    private static final Path FILES_NOT_SERVED = Path.of("src/test/resources/mvc/files-not-served.txt");

    @TempDir
    private static Path directory;
    private static final WebXml descriptor = new WebXml();
    private static Tomcat tomcat;

    @BeforeAll
    static void startTomcat() throws Exception {
        assertThat(new WebXmlParser(true, false, true)
                .parseWebXml(WEBAPP.resolve("WEB-INF/web.xml").toUri().toURL(), descriptor, false)).isTrue();
        tomcat = new Tomcat();
        tomcat.setBaseDir(directory.toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        Context application = tomcat.addContext("/carlos", directory.toString());
        Map<String, String> mappings = descriptor.getServletMappings();
        mappings.values().stream().distinct()
                .forEach(name -> Tomcat.addServlet(application, name, new HttpServlet() { }));
        mappings.forEach(application::addServletMappingDecoded);
        tomcat.start();
    }

    @AfterAll
    static void stopTomcat() throws Exception {
        tomcat.stop();
        tomcat.destroy();
    }

    /** @return the name of the servlet that Tomcat chooses for the decoded address */
    private static String servlet(String address) {
        MessageBytes host = MessageBytes.newInstance();
        host.setString("localhost");
        host.toChars();
        MessageBytes uri = MessageBytes.newInstance();
        uri.setChars(("/carlos" + address).toCharArray(), 0, "/carlos".length() + address.length());
        MappingData found = new MappingData();
        try {
            tomcat.getService().getMapper().map(host, uri, null, found);
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return found.wrapper == null ? "none" : found.wrapper.getName();
    }

    @Test
    @DisplayName("should keep the session in a cookie only, never in an address")
    void shouldUseCookieOnlySessionTracking_inDeploymentDescriptor() {
        assertThat(descriptor.getSessionConfig().getSessionTrackingModes()).containsExactly(SessionTrackingMode.COOKIE);
    }

    @Test
    @DisplayName("should give every address of a page to the page servlet")
    void shouldReachPageServlet_forEveryPageAddress() {
        assertThat(PageRoutes.all()).hasSizeGreaterThan(1_000).allSatisfy(route ->
                assertThat(servlet(route.address())).as(route.address()).isEqualTo("pages"));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            /js/newCaseManagementView.js,                  default
            /login,                                        pages
            /tickler/unknown,                              pages
            /form/a/b,                                     pages
            /administration/,                              pages
            /loginResourceAdmin,                           pages
            /admin/loginResource,                          pages
            /loginResource/clinicLogo.png,                 pages
            /loginResource/clinicLogo.webp,                pages
            /loginResource/supportLogo,                    pages
            /billing/CA/ON/ES.xsl,                         default
            /billing/CA/ON/OU.xsl,                         default
            /billing/CA/ON/unlisted.xsl,                   pages
            /billing/CA/ON/billingLreport,                 pages
            /billing/CA/ON/BillingDocumentErrorReportUpload, pages
            /billing/CA/ON/InrUpdateINRbilling,            pages
            /billing/CA/ON/inr/DbUpdateINRbilling,         pages
            /eform/efmformrtl_templates.jsp,               pages
            /library/eforms/signatureControl.jsp,          pages
            /tickler/ticklerAdd.jsp,                       jsp
            /WEB-INF/jsp/tickler/ticklerAdd.jsp,           jsp
            /form/createpdf,                               pages
            /form/createcustomedpdf,                       pages
            /carlosrx/createcustomedpdf,                   pages
            /eform/createpdf,                              pages
            /imageRenderingServlet,                        pages
            /contentRenderingServlet/prescription_qr_code_5.png, pages
            /servlet/BackupDownload,                       pages
            /servlet/unknown,                              pages
            /ws/rs/consults,                               jaxrServer
            /ws/unknown,                                   pages
            /csrfguard,                                    CsrfServlet
            """)
    @DisplayName("should keep the other servlets where they are")
    void shouldChooseServlet_byAddress(String address, String expected) {
        assertThat(servlet(address)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/WEB-INF/web.xml", "/WEB-INF/classes/carlos.properties", "/META-INF/context.xml"})
    @DisplayName("should not map protected files to the servlet for public files")
    void shouldLeaveProtectedFiles_toThePageServlet(String address) {
        assertThat(servlet(address)).isEqualTo("pages");
    }

    /**
     * The listed files are not public. A new file ends up here if its type is not in web.xml: add the type
     * there if a page needs the file, or its name to the list if nobody should read it over the network.
     */
    @Test
    @DisplayName("should serve every file of the application except the listed ones")
    void shouldServeFiles_exceptListedOnes() throws IOException {
        TreeSet<String> notServed = new TreeSet<>();
        TreeSet<String> pages = new TreeSet<>();
        try (Stream<Path> files = Files.walk(WEBAPP)) {
            files.filter(Files::isRegularFile).map(file -> "/" + WEBAPP.relativize(file).toString().replace('\\', '/'))
                    .filter(address -> !address.startsWith("/WEB-INF/") && !address.startsWith("/META-INF/"))
                    .forEach(address -> {
                        String servlet = servlet(address);
                        if (servlet.equals("pages")) {
                            notServed.add(address);
                        } else if (!servlet.equals("default")) {
                            pages.add(address + " " + servlet);
                        }
                    });
        }

        List<String> listed = Files.readAllLines(FILES_NOT_SERVED).stream()
                .filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
        assertThat(notServed).containsExactlyElementsOf(listed);
        assertThat(WEBAPP.resolve("js/newCaseManagementView.js")).isRegularFile();
        assertThat(WEBAPP.resolve("js/newCaseManagementView.js.jsp")).doesNotExist();
        assertThat(WEBAPP.resolve("js/checkPassword.js.jsp")).doesNotExist();
        assertThat(pages).as("new pages belong below WEB-INF/jsp").containsExactly("/taglibs.jsp jsp");
    }
}
