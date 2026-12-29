/**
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
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.util.Set;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import net.bull.javamelody.MonitoringFilter;
import org.apache.logging.log4j.Logger;

/**
 * Hardened JavaMelody {@link MonitoringFilter} for CARLOS EMR.
 *
 * <p>JavaMelody's default {@link MonitoringFilter#createRequestWrapper} does two things. It first
 * wraps the request with {@code JspWrapper}, which only decorates
 * {@code getRequestDispatcher()} so that the {@code forward()} and {@code include()} calls Struts
 * uses to render JSPs are timed in the JSP counter. It then wraps the result in
 * {@code PayloadNameRequestWrapper}, which inspects {@code application/soap+xml}, {@code text/xml}
 * (with {@code SOAPAction}), and {@code text/x-gwt-rpc} POST bodies by calling
 * {@code bufferedInputStream.mark(Integer.MAX_VALUE)} and parsing the stream to derive a counter
 * display name. Because monitoring runs ahead of application authentication, that second step
 * permits pre-authentication heap buffering and XML/GWT stream parsing on any URI (issues #6588 /
 * #6854).</p>
 *
 * <p>This subclass keeps the first step and drops the second, so JSP render timings are still
 * recorded for ordinary page requests while JavaMelody never reads, marks, or buffers an HTTP
 * request body. Static asset requests (CSS, JS, images, fonts, source maps) are passed straight
 * through without JavaMelody overhead while keeping {@code web.xml}'s {@code url-exclude-pattern}
 * unchanged for ONE ID and FHIR telemetry redaction. HTTP counter, SQL, response, and
 * {@code /monitoring} loopback-only IP restriction behaviour are unchanged.</p>
 *
 * <p>{@code JspWrapper.createHttpRequestWrapper} is package-private in JavaMelody 2.9.0, so it is
 * resolved reflectively once at class load. It has no body access: it overrides only
 * {@code getRequestDispatcher(String)} and {@code startAsync()}. If a future JavaMelody release
 * removes or changes it, the filter fails safe by passing the original request through (JSP
 * timings are lost, request bodies are still never read) and logs one warning at start-up.</p>
 *
 * <p>A session that ends while JavaMelody uses it does not fail the request ({@link MonitoringRequest}).</p>
 *
 * @since 2026-12-06
 */
public class CarlosMonitoringFilter extends MonitoringFilter {

    private static final Logger logger = MiscUtils.getLogger();

    private static final Set<String> STATIC_ASSET_EXTENSIONS = Set.of(
            "css", "js", "png", "gif", "jpg", "jpeg", "svg", "ico",
            "woff", "woff2", "ttf", "eot", "map");

    /** JavaMelody's JSP-timing request decorator, or {@code null} when it cannot be resolved. */
    private static final Method JSP_TIMING_WRAPPER =
            resolveJspTimingWrapper(loadJavaMelodyJspWrapper(MonitoringFilter.class.getClassLoader()));

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest httpRequest)) {
            super.doFilter(request, response, chain);
            return;
        }
        String path = ContainerRequestPath.of(httpRequest);
        if (isStaticAssetRequest(httpRequest.getRequestURI()) || isMonitoringBypassPath(path)) {
            chain.doFilter(request, response);
            return;
        }
        if ("/monitoring".equals(path)
                && isLoopback(httpRequest.getRemoteAddr())
                && hasClientForwardingHeader(httpRequest)) {
            ((HttpServletResponse) response).sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        MonitoringRequest forMonitoring = new MonitoringRequest(httpRequest);
        // An excluded address is handed on without createRequestWrapper(), so unwrap it here as well.
        super.doFilter(forMonitoring, response,
                (req, res) -> chain.doFilter(req == forMonitoring ? httpRequest : req, res));
    }

    /**
     * The request as JavaMelody sees it. JavaMelody reads the session before the page runs and notes the
     * user's address and browser in it afterwards. A sign-in or a sign-out in another window can end the
     * session just then, and the library lets the {@link IllegalStateException} out, which failed the page
     * (#6897). Its two calls now find nothing in, and leave nothing in, a session that has ended.
     *
     * <p>Never handed to the application, which must still notice that its session is gone.</p>
     */
    private static final class MonitoringRequest extends HttpServletRequestWrapper {

        private MonitoringRequest(HttpServletRequest request) {
            super(request);
        }

        private HttpServletRequest original() {
            return (HttpServletRequest) getRequest();
        }

        @Override
        public HttpSession getSession() {
            return getSession(true);
        }

        @Override
        public HttpSession getSession(boolean create) {
            HttpSession session = super.getSession(create);
            return session == null ? null : (HttpSession) Proxy.newProxyInstance(
                    MonitoringRequest.class.getClassLoader(), new Class<?>[] {HttpSession.class},
                    (proxy, method, arguments) -> callUnlessEnded(session, method, arguments));
        }

        private static Object callUnlessEnded(HttpSession session, Method method, Object[] arguments)
                throws Throwable {
            try {
                return method.invoke(session, arguments);
            } catch (InvocationTargetException e) {
                boolean attributeCall = "getAttribute".equals(method.getName())
                        || "setAttribute".equals(method.getName());
                if (attributeCall && e.getCause() instanceof IllegalStateException) {
                    return null;
                }
                throw e.getCause();
            }
        }
    }

    static boolean isMonitoringBypassPath(String path) {
        return path.startsWith("/oneId/")
                || "/fhir/r4".equals(path)
                || path.startsWith("/fhir/r4/")
                || path.startsWith("/oauth2/")
                || path.startsWith("/mobile/v1/")
                || "/.well-known/oauth-authorization-server".equals(path);
    }

    private static boolean hasClientForwardingHeader(HttpServletRequest request) {
        return isNonBlank(request.getHeader("X-Forwarded-For"))
                || isNonBlank(request.getHeader("X-Real-IP"))
                || isNonBlank(request.getHeader("Forwarded"));
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean isLoopback(String ip) {
        if (ip == null) {
            return false;
        }
        try {
            return InetAddress.ofLiteral(ip).isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static final int MAX_STATIC_EXTENSION_LENGTH = 5;

    static boolean isStaticAssetRequest(String requestUri) {
        if (requestUri == null || requestUri.isEmpty()) {
            return false;
        }
        int lastSlash = requestUri.lastIndexOf('/');
        int end = requestUri.indexOf(';', lastSlash + 1);
        if (end < 0) {
            end = requestUri.length();
        }
        int lastDot = requestUri.lastIndexOf('.', end - 1);
        int extStart = lastDot + 1;
        int extLen = end - extStart;
        if (lastDot <= lastSlash || extLen <= 0 || extLen > MAX_STATIC_EXTENSION_LENGTH) {
            return false;
        }
        char[] extChars = new char[extLen];
        for (int i = 0; i < extLen; i++) {
            char c = requestUri.charAt(extStart + i);
            extChars[i] = (c >= 'A' && c <= 'Z') ? (char) (c + ('a' - 'A')) : c;
        }
        return STATIC_ASSET_EXTENSIONS.contains(new String(extChars));
    }

    /**
     * Installs JavaMelody's JSP-timing decorator on the request, without JavaMelody's
     * {@code PayloadNameRequestWrapper}, so no pre-authentication request body is ever read,
     * marked or buffered by monitoring.
     *
     * @param request  HttpServletRequest the incoming servlet request
     * @param response HttpServletResponse the outgoing servlet response
     * @return HttpServletRequest the request decorated only for JSP forward/include timing, or the
     *         original request when JSP timing is disabled, hidden or unavailable
     */
    @Override
    protected HttpServletRequest createRequestWrapper(HttpServletRequest request, HttpServletResponse response) {
        // The application gets the container's own request and session, not the tolerant ones.
        HttpServletRequest original = request instanceof MonitoringRequest monitored ? monitored.original() : request;
        return applyJspTimingWrapper(JSP_TIMING_WRAPPER, original, response);
    }

    /**
     * Applies a resolved JSP-timing factory, falling back to the original request when there is
     * none or it fails. Timing is diagnostics only and must never fail a clinical request.
     *
     * @param factory  Method the factory from {@link #resolveJspTimingWrapper}, or {@code null}
     * @param request  HttpServletRequest the incoming servlet request
     * @param response HttpServletResponse the outgoing servlet response
     * @return HttpServletRequest the decorated request, or {@code request} itself
     */
    static HttpServletRequest applyJspTimingWrapper(Method factory, HttpServletRequest request,
                                                    HttpServletResponse response) {
        if (factory == null) {
            return request;
        }
        try {
            Object wrapped = factory.invoke(null, request, response);
            return wrapped instanceof HttpServletRequest httpRequest ? httpRequest : request;
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException e) {
            logger.debug("JavaMelody JSP timing wrapper failed; passing the request through", e);
            return request;
        }
    }

    /**
     * Loads JavaMelody's package-private JSP-timing decorator class ({@code JspWrapper} in 2.9.0).
     * The class name is a fixed literal: nothing from a request ever selects what is loaded.
     *
     * @param loader ClassLoader the loader that holds JavaMelody
     * @return Class the {@code JspWrapper} class, or {@code null} when the loader cannot see it
     */
    static Class<?> loadJavaMelodyJspWrapper(ClassLoader loader) {
        try {
            return Class.forName("net.bull.javamelody.JspWrapper", false, loader);
        } catch (ClassNotFoundException | LinkageError e) {
            logger.warn("JavaMelody JspWrapper class is unavailable; JSP timings are disabled: {}", e.toString());
            return null;
        }
    }

    /**
     * Resolves {@code createHttpRequestWrapper(HttpServletRequest, HttpServletResponse)} on the
     * given class, checking that it is still a static factory returning a request.
     *
     * @param jspWrapper Class the class declaring the factory, or {@code null} when it was not found
     * @return Method the accessible factory, or {@code null} when the class lacks a usable one
     */
    static Method resolveJspTimingWrapper(Class<?> jspWrapper) {
        if (jspWrapper == null) {
            return null;
        }
        try {
            Method factory = jspWrapper.getDeclaredMethod("createHttpRequestWrapper",
                    HttpServletRequest.class, HttpServletResponse.class);
            if (!Modifier.isStatic(factory.getModifiers())
                    || !HttpServletRequest.class.isAssignableFrom(factory.getReturnType())) {
                logger.warn("JavaMelody JspWrapper factory has an unexpected shape; JSP timings are disabled");
                return null;
            }
            factory.setAccessible(true);
            return factory;
        } catch (ReflectiveOperationException | RuntimeException e) {
            logger.warn("JavaMelody JspWrapper factory is unavailable; JSP timings are disabled: {}", e.toString());
            return null;
        }
    }
}
