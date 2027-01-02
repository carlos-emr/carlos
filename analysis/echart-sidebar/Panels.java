// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.carlos_emr.carlos.encounter.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.*;
import jakarta.servlet.ServletException;
import java.io.*;
import java.util.*;
import org.apache.struts2.ActionContext;

/**
 * Runs the experimental Issues pair within one initial display request. Each panel
 * enters its own EctDisplayAction including the patient and module gates.
 *
 * @since 2027-01-02
 */
public final class Panels {
    private static final ThreadLocal<Map<String,String>> names = new ThreadLocal<>();
    private static final ObjectMapper json = new ObjectMapper();

    /**
     * Reads a provider's display name, reusing an identical lookup only during
     * the current optimized Preventions action. Other calls go directly to the DAO.
     *
     * @param id provider number, passed through unchanged even when null
     * @return the original reader's display name or empty string for a missing provider
     */
    public static String providerName(String id) {
        var rows = names.get();
        if (rows == null || id == null) return ProviderData.readProviderName(id);
        return rows.computeIfAbsent(id, ProviderData::readProviderName);
    }

    static String single(EctDisplayAction action) throws IOException, ServletException {
        String mode = action.request.getHeader("X-Mode");
        if (action instanceof EctDisplayPrevention2Action && ("local".equals(mode) || "group".equals(mode))) {
            names.set(new HashMap<>());
        }
        try {
            return action.original();
        } finally {
            names.remove();
        }
    }

    // Owned by this invocation only. Never share filtered data, roles or decisions across panels.
    private final Map<Integer,List<CaseManagementIssue>> issues = new HashMap<>();

    static List<CaseManagementIssue> load(HttpServletRequest request, CaseManagementManager manager, int id) {
        if (request instanceof Part part) {
            return new ArrayList<>(part.owner.issues.computeIfAbsent(id, key -> manager.getIssues(key)));
        }
        return manager.getIssues(id);
    }

    private class Part extends HttpServletRequestWrapper {
        final Panels owner = Panels.this;
        final Map<String,String[]> params;
        final boolean second;

        Part(HttpServletRequest request, boolean second) {
            super(request);
            this.second = second;
            params = new LinkedHashMap<>(request.getParameterMap());
            if (second) {
                params.put("cmd", new String[]{"resolvedIssues"});
                params.put("hC", new String[]{request.getHeader("X-Pair")});
                params.put("reloadURL", new String[]{getRequestURI() + "?hC=" + getParameter("hC")});
            }
        }
        /** {@inheritDoc} */
        @Override
        public String getRequestURI() {
            return second ? getContextPath() + "/encounter/displayResolvedIssues" : super.getRequestURI();
        }
        /** {@inheritDoc} */
        @Override
        public Map<String,String[]> getParameterMap() { return params; }
        /** {@inheritDoc} */
        @Override
        public String getParameter(String name) { return params.containsKey(name) ? params.get(name)[0] : null; }
        /** {@inheritDoc} */
        @Override
        public String[] getParameterValues(String name) { return params.get(name); }
    }

    private static class Body extends HttpServletResponseWrapper {
        final StringWriter html = new StringWriter();
        int status = 200;
        Body(HttpServletResponse response) { super(response); }
        /** {@inheritDoc} */
        @Override
        public PrintWriter getWriter() { return new PrintWriter(html); }
        /** {@inheritDoc} */
        @Override
        public void sendRedirect(String location) { status = 403; }
        /** {@inheritDoc} */
        @Override
        public void sendError(int code, String message) { status = code; }
        /** {@inheritDoc} */
        @Override
        public void sendError(int code) { status = code; }
        /** {@inheritDoc} */
        @Override
        public void setStatus(int code) { status = code; }
    }

    record Result(int status, String responseText) {}

    private Result render(HttpServletRequest req, HttpServletResponse res, boolean second) {
        for (String key : List.of("cmd", "navbarName", "DAO", "EctSessionBean", "isJsonRequest")) {
            req.removeAttribute(key);
        }
        try {
            EctDisplayAction panel;
            if (second) {
                var resolved = new EctDisplayResolvedIssues2Action();
                resolved.setCaseManagementManager(SpringUtils.getBean(CaseManagementManager.class));
                panel = resolved;
            } else {
                var unresolved = new EctDisplayIssues2Action();
                unresolved.setCaseManagementManager(SpringUtils.getBean(CaseManagementManager.class));
                panel = unresolved;
            }
            ActionContext.getContext().getContainer().inject(panel);
            panel.request = new Part(req, second);
            panel.request.setAttribute("cmd", panel.getCmd());
            var body = new Body(res);
            panel.response = body;
            String result = single(panel);
            if (result != null && !EctDisplayAction.NONE.equals(result)) return new Result(500, "");
            return new Result(body.status, body.status == 200 ? body.html.toString() : "");
        } catch (SecurityException denied) {
            return new Result(403, "");
        } catch (Exception failure) {
            return new Result(500, "");
        }
    }

    static String dispatch(EctDisplayAction action) throws IOException, ServletException {
        var req = action.request;
        var res = action.response;
        String color = req.getHeader("X-Pair");
        if (!(action instanceof EctDisplayIssues2Action) || !"group".equals(req.getHeader("X-Mode"))
                || !EctDisplayAction.validHeadingColour(color)
                || !"unresolvedIssues".equals(req.getParameter("cmd")) || req.getParameter("json") != null) {
            return single(action);
        }
        var pair = new Panels();
        var parts = List.of(pair.render(req, res, false), pair.render(req, res, true));
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(json.writeValueAsString(parts));
        return EctDisplayAction.NONE;
    }
}
