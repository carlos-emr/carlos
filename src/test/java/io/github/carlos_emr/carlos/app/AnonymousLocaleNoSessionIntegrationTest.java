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
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.carlos.login.gate.ViewPublicPage2Action;
import io.github.carlos_emr.carlos.status.action.SessionHeartbeat2Action;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.jasper.servlet.JasperInitializer;
import org.apache.struts2.dispatcher.filter.StrutsExecuteFilter;
import org.apache.struts2.dispatcher.filter.StrutsPrepareFilter;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.apache.tomcat.util.scan.StandardJarScanner;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Embedded Tomcat 11 + real Struts 7 integration test verifying that anonymous
 * {@code ?request_locale=en} requests to {@code /status/SessionHeartbeat}, {@code /logoutPage},
 * and {@code /loginfailed} create zero HTTP sessions and emit no {@code Set-Cookie} header
 * (issues #6587 / #6854).
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@DisplayName("Anonymous Struts locale requests create no HTTP session on real Tomcat 11")
class AnonymousLocaleNoSessionIntegrationTest {

    private static Path baseDir;
    private static Tomcat tomcat;
    private static int port;
    private static final AtomicInteger sessionsCreated = new AtomicInteger();

    /**
     * Servlet session listener that increments the test-wide counter whenever Tomcat creates an
     * {@link jakarta.servlet.http.HttpSession}.
     */
    public static final class SessionCounterListener implements HttpSessionListener {
        /**
         * Records each newly created container session.
         *
         * @param se HttpSessionEvent the session creation event fired by Tomcat
         */
        @Override
        public void sessionCreated(HttpSessionEvent se) {
            sessionsCreated.incrementAndGet();
        }
    }

    @BeforeAll
    static void startTomcat() throws Exception {
        baseDir = Files.createTempDirectory("carlos-anon-locale");
        Path docBase = Files.createDirectories(baseDir.resolve("webapp"));
        Path jspDir = Files.createDirectories(docBase.resolve("WEB-INF/jsp/login"));
        Files.writeString(jspDir.resolve("logout.jsp"),
                "<%@ page session=\"false\" %><html><body>logout-ok</body></html>",
                StandardCharsets.UTF_8);
        Files.writeString(jspDir.resolve("loginfailed.jsp"),
                "<%@ page session=\"false\" %><html><body>loginfailed-ok</body></html>",
                StandardCharsets.UTF_8);

        Path strutsConfig = baseDir.resolve("struts-anon-locale-test.xml");
        Files.writeString(strutsConfig, """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE struts PUBLIC "-//Apache Software Foundation//DTD Struts Configuration 6.5//EN" "https://struts.apache.org/dtds/struts-6.5.dtd">
                <struts>
                    <constant name="struts.action.extension" value=""/>
                    <constant name="struts.enable.SlashesInActionNames" value="true"/>
                    <constant name="struts.mapper.alwaysSelectFullNamespace" value="false"/>
                    <constant name="struts.devMode" value="false"/>
                    <package name="anon-locale-test" namespace="/" extends="struts-default" strict-method-invocation="true">
                        <interceptors>
                            <interceptor name="carlosI18n" class="%s"/>
                            <interceptor-stack name="anonLocaleStack">
                                <interceptor-ref name="servletConfig"/>
                                <interceptor-ref name="carlosI18n"/>
                                <interceptor-ref name="params"/>
                            </interceptor-stack>
                        </interceptors>
                        <default-interceptor-ref name="anonLocaleStack"/>
                        <action name="status/SessionHeartbeat" class="%s"/>
                        <action name="logoutPage" class="%s">
                            <result name="success">/WEB-INF/jsp/login/logout.jsp</result>
                        </action>
                        <action name="loginfailed" class="%s">
                            <result name="success">/WEB-INF/jsp/login/loginfailed.jsp</result>
                        </action>
                    </package>
                </struts>
                """.formatted(
                CarlosI18nInterceptor.class.getName(),
                SessionHeartbeat2Action.class.getName(),
                ViewPublicPage2Action.class.getName(),
                ViewPublicPage2Action.class.getName()), StandardCharsets.UTF_8);

        Path classesDir = Files.createDirectories(docBase.resolve("WEB-INF/classes"));
        Files.copy(strutsConfig, classesDir.resolve("struts-anon-locale-test.xml"));

        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);

        Context context = tomcat.addContext("/carlos", docBase.toString());
        context.setParentClassLoader(AnonymousLocaleNoSessionIntegrationTest.class.getClassLoader());
        Tomcat.initWebappDefaults(context);
        StandardJarScanner scanner = new StandardJarScanner();
        scanner.setScanClassPath(false);
        context.setJarScanner(scanner);
        context.addServletContainerInitializer(new JasperInitializer(), null);
        context.addApplicationListener(SessionCounterListener.class.getName());

        FilterDef prepare = new FilterDef();
        prepare.setFilterName("struts2-prepare");
        prepare.setFilter(new StrutsPrepareFilter());
        prepare.addInitParameter("config", "struts-default.xml,struts-anon-locale-test.xml");
        context.addFilterDef(prepare);
        FilterMap prepareMap = new FilterMap();
        prepareMap.setFilterName("struts2-prepare");
        prepareMap.addURLPatternDecoded("/*");
        context.addFilterMap(prepareMap);

        FilterDef execute = new FilterDef();
        execute.setFilterName("struts2-execute");
        execute.setFilter(new StrutsExecuteFilter());
        context.addFilterDef(execute);
        FilterMap executeMap = new FilterMap();
        executeMap.setFilterName("struts2-execute");
        executeMap.addURLPatternDecoded("/*");
        context.addFilterMap(executeMap);

        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
    }

    @AfterAll
    static void stopTomcat() throws Exception {
        if (tomcat != null) {
            try {
                tomcat.stop();
            } finally {
                tomcat.destroy();
            }
        }
    }

    @BeforeEach
    void resetCounter() {
        sessionsCreated.set(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/carlos/status/SessionHeartbeat?request_locale=en",
            "/carlos/status/SessionHeartbeat?request_locale=fr",
            "/carlos/logoutPage?request_locale=en",
            "/carlos/loginfailed?request_locale=en"
    })
    @DisplayName("should answer pre-auth route with ?request_locale= without creating a session or Set-Cookie")
    void shouldNotCreateSession_forAnonymousLocaleRequest(String path) throws Exception {
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                            .timeout(Duration.ofSeconds(20))
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().allValues("Set-Cookie"))
                    .as("no session cookie may be issued on %s", path)
                    .isEmpty();
            assertThat(sessionsCreated.get())
                    .as("no HttpSession may be created on %s", path)
                    .isZero();
            if (path.contains("SessionHeartbeat")) {
                assertThat(response.body()).isEqualTo("{\"valid\":false}");
            }
        }
    }
}
