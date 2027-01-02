/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.WebXml;
import org.apache.tomcat.util.descriptor.web.WebXmlParser;

/**
 * The servlet mappings of the shipped {@code web.xml} in a real Tomcat, to ask which servlet answers an address:
 * {@code pages} for the pages, {@code default} for the files, or a servlet of its own. Every servlet is replaced
 * by one that answers with its name, so nothing of the application is started and no filter runs.
 *
 * @since 2026-12-29
 */
public final class ShippedServlets implements AutoCloseable {

    /** The servlet that serves files. */
    public static final String FILES = "default";

    /** The servlet that draws JSPs. */
    public static final String JSPS = "jsp";

    private static final Path WEB_XML = Path.of("src/main/webapp/WEB-INF/web.xml");
    private static final Duration LIMIT = Duration.ofSeconds(20);

    private final Tomcat tomcat;
    private final HttpClient client;

    private ShippedServlets(Tomcat tomcat) {
        this.tomcat = tomcat;
        this.client = HttpClient.newBuilder().connectTimeout(LIMIT).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /** @param directory an empty directory for the server; the test deletes it */
    public static ShippedServlets start(Path directory) throws IOException, LifecycleException {
        Map<String, String> mappings = mappings();
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(directory.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);
        Context application = tomcat.addContext(PageServletFixture.CONTEXT_PATH,
                Files.createDirectories(directory.resolve("webapp")).toString());
        for (String name : Set.copyOf(mappings.values())) {
            Tomcat.addServlet(application, name, new NameServlet(name));
        }
        mappings.forEach(application::addServletMappingDecoded);
        tomcat.start();
        return new ShippedServlets(tomcat);
    }

    /**
     * The name of the servlet that answers a GET, or the status where Tomcat refuses the address itself, for
     * example {@code 404} below {@code /WEB-INF/}.
     *
     * @param address the raw address below the context path, for example {@code /form/createpdf?formId=1}
     */
    public String answering(String address) throws IOException, InterruptedException {
        URI uri = URI.create("http://127.0.0.1:" + tomcat.getConnector().getLocalPort() + PageServletFixture.CONTEXT_PATH
                + address);
        HttpResponse<String> answer = client.send(HttpRequest.newBuilder(uri).timeout(LIMIT).build(),
                HttpResponse.BodyHandlers.ofString());
        return answer.statusCode() == HttpServletResponse.SC_OK ? answer.body() : String.valueOf(answer.statusCode());
    }

    @Override
    public void close() throws LifecycleException {
        client.close();
        tomcat.stop();
        tomcat.destroy();
    }

    /**
     * The address patterns that the shipped {@code web.xml} gives to a servlet.
     *
     * @param servlet for example {@link #FILES}
     */
    public static Set<String> patterns(String servlet) throws IOException {
        return mappings().entrySet().stream().filter(mapping -> mapping.getValue().equals(servlet))
                .map(Map.Entry::getKey).collect(Collectors.toUnmodifiableSet());
    }

    /** Address pattern to servlet name. */
    private static Map<String, String> mappings() throws IOException {
        WebXml webXml = new WebXml();
        if (!new WebXmlParser(false, false, true).parseWebXml(WEB_XML.toUri().toURL(), webXml, false)) {
            throw new IOException(WEB_XML + " cannot be read");
        }
        return webXml.getServletMappings();
    }

    private static final class NameServlet extends HttpServlet {

        private final String name;

        NameServlet(String name) {
            this.name = name;
        }

        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/plain");
            response.getWriter().write(name);
        }
    }
}
