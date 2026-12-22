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
package io.github.carlos_emr.carlos.report.ClinicalReports;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.catalina.startup.Tomcat;
import org.apache.jasper.servlet.JasperInitializer;
import org.apache.jasper.servlet.JspServlet;
import org.apache.tomcat.util.scan.StandardJarScanner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Embedded Tomcat + Jasper integration test for {@code ClinicalExport.jsp} proving that concurrent
 * tabs in one session redeem only their own token-scoped clinical report cohort and never fall back
 * to login-wide {@code clinicalReportCSV} session state.
 *
 * @since 2026-12-06
 */
@DisplayName("ClinicalExport.jsp token-scoped cohort isolation")
@Tag("integration")
@Tag("report")
@Tag("security")
class ClinicalExportJspIntegrationTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("should isolate two cohorts in one session and refuse missing or unknown tokens")
    void shouldIsolateCohortsAndRefuseInvalidTokens_whenExportingClinicalReports() throws Exception {
        var previous = SpringUtils.getBeanFactory();
        var beans = new DefaultListableBeanFactory();
        var privileges = mock(SecObjPrivilegeDao.class);
        var grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey("doctor", "_report"));
        grant.setPrivilege("r");
        grant.setPriority(1);
        when(privileges.findByObjectNames(any())).thenReturn(List.of(grant));
        beans.registerSingleton("secObjPrivilegeDao", privileges);
        // The security tag reads the login's current roles from SecurityInfoManager on every
        // request rather than trusting the session's userrole attribute.
        var security = mock(SecurityInfoManager.class);
        var doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        when(security.getRoles(any())).thenReturn(List.of(doctor));
        beans.registerSingleton("securityInfoManager", security);
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", beans);

        var tomcat = new Tomcat();
        try {
            Path web = Files.createDirectory(directory.resolve("web"));
            copy(Path.of("src/main/webapp/WEB-INF/jsp/report/ClinicalExport.jsp"),
                    web.resolve("WEB-INF/jsp/report/ClinicalExport.jsp"));
            copy(Path.of("src/main/webapp/WEB-INF/security.tld"),
                    web.resolve("WEB-INF/security.tld"));

            tomcat.setBaseDir(directory.resolve("tomcat").toString());
            tomcat.setPort(0);
            tomcat.getConnector().setProperty("address", "127.0.0.1");
            var context = tomcat.addContext("", web.toString());
            context.setParentClassLoader(getClass().getClassLoader());
            var scanner = new StandardJarScanner();
            scanner.setScanClassPath(false);
            context.setJarScanner(scanner);
            context.addServletContainerInitializer(new JasperInitializer(), null);
            Tomcat.addServlet(context, "jsp", new JspServlet());
            context.addServletMappingDecoded("*.jsp", "jsp");

            Tomcat.addServlet(context, "seed", new HttpServlet() {
                @Override
                protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws java.io.IOException {
                    var session = req.getSession(true);
                    session.setAttribute("userrole", "doctor");
                    session.setAttribute("user", "999998");
                    LoggedInInfo login = mock(LoggedInInfo.class);
                    when(login.getLoggedInProviderNo()).thenReturn("999998");
                    LoggedInInfo.setLoggedInInfoIntoSession(session, login);
                    // Even if legacy attribute is present, ClinicalExport.jsp must ignore it.
                    session.setAttribute("clinicalReportCSV", "LEGACY_STALE_COHORT\n");
                    String cohort = req.getParameter("cohort");
                    String token = ScopedExportDrafts.putClinicalCsv(session, "999998",
                            "Name,Note\n\"Synthetic " + cohort + "\",\"\t=1+1\"\n").orElseThrow();
                    resp.setContentType("text/plain; charset=UTF-8");
                    resp.getWriter().write(token);
                }
            });
            context.addServletMappingDecoded("/seed", "seed");

            Tomcat.addServlet(context, "export", new HttpServlet() {
                @Override
                protected void doGet(HttpServletRequest req, HttpServletResponse resp)
                        throws java.io.IOException, jakarta.servlet.ServletException {
                    req.getRequestDispatcher("/WEB-INF/jsp/report/ClinicalExport.jsp").forward(req, resp);
                }
            });
            context.addServletMappingDecoded("/export", "export");
            tomcat.start();

            URI base = URI.create("http://127.0.0.1:" + tomcat.getConnector().getLocalPort());
            try (HttpClient client = HttpClient.newBuilder()
                    .cookieHandler(new CookieManager())
                    .connectTimeout(Duration.ofSeconds(10))
                    .build()) {
                String tokenA = client.send(HttpRequest.newBuilder(base.resolve("/seed?cohort=Alpha")).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).body();
                String tokenB = client.send(HttpRequest.newBuilder(base.resolve("/seed?cohort=Beta")).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).body();

                var csvA = client.send(HttpRequest.newBuilder(base.resolve("/export?getCSV=1&exportToken=" + tokenA)).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                assertThat(csvA.statusCode()).isEqualTo(200);
                assertThat(csvA.body()).contains("Synthetic Alpha").doesNotContain("Synthetic Beta").doesNotContain("LEGACY_STALE_COHORT");
                assertThat(csvA.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
                assertThat(csvA.headers().firstValue("Cache-Control")).hasValue("no-store");

                var xlsxB = client.send(HttpRequest.newBuilder(base.resolve("/export?getXLS=1&exportToken=" + tokenB)).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                assertThat(xlsxB.statusCode()).isEqualTo(200);
                assertThat(xlsxB.body()).startsWith((byte) 0x50, (byte) 0x4B, (byte) 0x03, (byte) 0x04);
                assertThat(xlsxB.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
                StringBuilder xlsxXml = new StringBuilder();
                try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(xlsxB.body()))) {
                    java.util.zip.ZipEntry entry;
                    while ((entry = zip.getNextEntry()) != null) {
                        if (entry.getName().endsWith(".xml")) {
                            xlsxXml.append(new String(zip.readAllBytes(), StandardCharsets.UTF_8));
                        }
                    }
                }
                assertThat(xlsxXml.toString())
                        .contains("Synthetic Beta")
                        .doesNotContain("Synthetic Alpha")
                        .doesNotContain("LEGACY_STALE_COHORT");

                var missingToken = client.send(HttpRequest.newBuilder(base.resolve("/export?getCSV=1")).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                assertThat(missingToken.statusCode()).isEqualTo(400);
                assertThat(missingToken.headers().firstValue("Content-Disposition")).isEmpty();

                var expiredToken = client.send(HttpRequest.newBuilder(base.resolve("/export?getCSV=1&exportToken=" + "0".repeat(64))).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                assertThat(expiredToken.statusCode()).isEqualTo(410);
                assertThat(expiredToken.headers().firstValue("Content-Disposition")).isEmpty();
            }
        } finally {
            try {
                tomcat.stop();
                tomcat.destroy();
            } finally {
                ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", previous);
            }
        }
    }

    private static void copy(Path source, Path destination) throws Exception {
        Files.createDirectories(destination.getParent());
        Files.copy(source, destination);
    }
}
