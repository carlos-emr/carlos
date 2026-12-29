/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;

/**
 * What Struts does with a request to one route: runs the action and forwards to the page that the
 * shipped Struts configuration names for its result. An exception of the action reaches the caller:
 * it is not mapped to an error page here.
 */
public final class StrutsRouteServlet extends HttpServlet {
    private final transient Supplier<ActionSupport> action;
    private final transient Map<String, String> results;

    /**
     * @param strutsFile the module file, for example {@code struts-admin.xml}
     * @param route the action name in that file
     * @param action creates the action; the request is already bound to {@code ServletActionContext}
     */
    public StrutsRouteServlet(String strutsFile, String route, Supplier<ActionSupport> action) throws IOException {
        this.action = action;
        this.results = results(strutsFile, route);
    }

    /** The result pages of a route in the shipped Struts configuration. */
    public static Map<String, String> results(String strutsFile, String route) throws IOException {
        String struts = Files.readString(Path.of("src/main/webapp/WEB-INF/classes", strutsFile));
        String element = struts.substring(struts.indexOf("<action name=\"" + route + "\""));
        Matcher result = Pattern.compile("<result name=\"(\\w+)\">([^<]+)</result>")
                .matcher(element.substring(0, element.indexOf("</action>")));
        Map<String, String> pages = new LinkedHashMap<>();
        while (result.find()) {
            pages.put(result.group(1), result.group(2));
        }
        return pages;
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        try {
            String result = action.get().execute();
            if (!ActionSupport.NONE.equals(result)) {
                request.getRequestDispatcher(results.get(result)).forward(request, response);
            }
        } catch (ServletException | IOException | RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new ServletException(failure);
        } finally {
            ActionContext.clear();
        }
    }
}
