/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EventListener;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.http.HttpServlet;
import org.apache.catalina.Context;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.ErrorPage;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.springframework.web.context.support.GenericWebApplicationContext;

/**
 * A Tomcat with the page servlet and the controllers of a test, for what only a container can show: how it
 * decodes an address, the filters before the servlet, real forwards and includes, sessions, a connection that
 * breaks off. Use {@link PageServletFixture} for everything else, and
 * {@link io.github.carlos_emr.carlos.test.web.JspRenderServer} for the pages themselves.
 *
 * @since 2026-12-29
 */
public final class PageTomcat implements AutoCloseable {

    private static final Duration LIMIT = Duration.ofSeconds(20);

    private Tomcat tomcat;
    private HttpClient client;

    private PageTomcat(Tomcat tomcat) {
        this.tomcat = tomcat;
        this.client = HttpClient.newBuilder().connectTimeout(LIMIT).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /** @param directory an empty directory for the server; the test deletes it */
    public static Builder in(Path directory) throws IOException {
        return in(directory, PageServletFixture.CONTEXT_PATH);
    }

    /** @param contextPath where the application stands; empty for the root of the server */
    public static Builder in(Path directory, String contextPath) throws IOException {
        return new Builder(directory, contextPath);
    }

    /**
     * A request that is sent as it stands here.
     *
     * @param address the raw address with the context path, for example {@code /carlos/tickler/%61ddTickler}
     */
    public HttpRequest.Builder request(String address) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port() + address)).timeout(LIMIT);
    }

    /** Sends a request and reads the whole answer. */
    public HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /** Asks for an address with GET. */
    public HttpResponse<String> get(String address) throws IOException, InterruptedException {
        return send(request(address));
    }

    /** Sends an empty POST. */
    public HttpResponse<String> post(String address) throws IOException, InterruptedException {
        return send(request(address).POST(HttpRequest.BodyPublishers.noBody()));
    }

    /** Sends a request as it stands and returns the answer byte for byte, which no HTTP client shows. */
    public String sendRaw(String request) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port())) {
            socket.setSoTimeout((int) LIMIT.toMillis());
            socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public int port() {
        return tomcat.getConnector().getLocalPort();
    }

    @Override
    public void close() throws LifecycleException {
        Throwable failure = null;
        try {
            if (client != null) {
                try {
                    client.close();
                } catch (RuntimeException | Error error) {
                    failure = error;
                }
            }
            if (tomcat != null) {
                try {
                    tomcat.stop();
                } catch (LifecycleException | RuntimeException | Error error) {
                    if (failure == null) {
                        failure = error;
                    } else {
                        failure.addSuppressed(error);
                    }
                } finally {
                    try {
                        tomcat.destroy();
                    } catch (LifecycleException | RuntimeException | Error error) {
                        if (failure == null) {
                            failure = error;
                        } else {
                            failure.addSuppressed(error);
                        }
                    }
                }
            }
        } finally {
            client = null;
            tomcat = null;
        }
        if (failure instanceof LifecycleException lifecycle) {
            throw lifecycle;
        }
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    /** What the server consists of. */
    public static final class Builder {

        private final Path files;
        private final Tomcat tomcat = new Tomcat();
        private final Context application;
        private final Map<Class<?>, Supplier<?>> controllers = new LinkedHashMap<>();

        private Builder(Path directory, String contextPath) throws IOException {
            files = Files.createDirectories(directory.resolve("webapp"));
            tomcat.setBaseDir(Files.createDirectories(directory.resolve("tomcat")).toString());
            tomcat.setPort(0);
            tomcat.getConnector().setProperty("address", "127.0.0.1");
            tomcat.getHost().setAutoDeploy(false);
            application = tomcat.addContext(contextPath, files.toString());
            application.setParentClassLoader(PageTomcat.class.getClassLoader());
            application.setSuspendWrappedResponseAfterForward(false); // As in both context files we ship.
            servlet(PageDispatcherServlet.NAME, new PageDispatcherServlet(), "/");
        }

        /** Controllers that need nothing from the application. */
        public Builder controllers(Class<?>... types) {
            for (Class<?> type : types) {
                controllers.put(type, null);
            }
            return this;
        }

        /** A controller that the test builds, once for every request. */
        public <T> Builder controller(Class<T> type, Supplier<? extends T> controller) {
            controllers.put(type, controller);
            return this;
        }

        /** Another servlet, for example one that stands for a page. */
        public Builder servlet(String name, HttpServlet servlet, String address) {
            Tomcat.addServlet(application, name, servlet);
            application.addServletMappingDecoded(address, name);
            return this;
        }

        /** A servlet that takes files, with the {@code multipart-config} that all of ours have in web.xml. */
        public Builder uploadServlet(String name, HttpServlet servlet, String address) {
            Tomcat.addServlet(application, name, servlet)
                    .setMultipartConfigElement(new MultipartConfigElement(null, 52_428_800, 52_428_800, 1_048_576));
            application.addServletMappingDecoded(address, name);
            return this;
        }

        /**
         * A filter before the servlets. Filters run in the order in which they are added.
         *
         * @param types when it runs; requests only if none is given
         */
        public Builder filter(Filter filter, String address, DispatcherType... types) {
            String name = filter.getClass().getName();
            FilterDef definition = new FilterDef();
            definition.setFilterName(name);
            definition.setFilter(filter);
            application.addFilterDef(definition);
            FilterMap map = new FilterMap();
            map.setFilterName(name);
            map.addURLPatternDecoded(address);
            for (DispatcherType type : types) {
                map.setDispatcher(type.name());
            }
            application.addFilterMap(map);
            return this;
        }

        /** A listener of the application or its sessions; the class needs a public constructor. */
        public Builder listener(Class<? extends EventListener> type) {
            application.addApplicationListener(type.getName());
            return this;
        }

        /** The page that the container shows for every status from 400 on, as in {@code web.xml}. */
        public Builder errorPage(String location) {
            ErrorPage page = new ErrorPage();
            page.setLocation(location);
            application.addErrorPage(page);
            return this;
        }

        /** Tomcat's own setting, which ends the answer with the first forward. Neither of our context files has it. */
        public Builder endingTheAnswerAfterAForward() {
            application.setSuspendWrappedResponseAfterForward(true);
            return this;
        }

        /** A file of the application, for example {@code style.css}. */
        public Builder file(String name, String content) throws IOException {
            Path file = files.resolve(name);
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
            return this;
        }

        public PageTomcat start() throws LifecycleException {
            Map<Class<?>, Supplier<?>> ownedControllers = new LinkedHashMap<>(controllers);
            application.addServletContainerInitializer((_, servletContext) -> servletContext.addListener(
                    new ServletContextListener() {
                        private GenericWebApplicationContext pages;

                        @Override
                        public void contextInitialized(ServletContextEvent event) {
                            pages = PageServletFixture.createContext(event.getServletContext(), null, ownedControllers);
                            PageServletFixture.install(event.getServletContext(), pages);
                        }

                        @Override
                        public void contextDestroyed(ServletContextEvent event) {
                            try {
                                if (pages != null) {
                                    pages.close();
                                }
                            } finally {
                                pages = null;
                                ownedControllers.clear();
                                PageServletFixture.uninstall(event.getServletContext());
                            }
                        }
                    }), null);
            tomcat.start();
            return new PageTomcat(tomcat);
        }
    }
}
