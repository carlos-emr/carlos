/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.MalformedRequestParameters;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.Serial;
import java.util.AbstractMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.stereotype.Component;

/**
 * Asks {@link NativeFormRouter} before any original form page or writer runs, so an installed form replaces all of its
 * old entries at once and none of them needs to know the engine. It stands behind the login filter and in front of the
 * page servlet. A view is redirected to {@code form/native}, which checks the access itself.
 *
 * <p>A form window that was open when the package was installed still posts to its old writer. That request is refused
 * with an explanation, because the old writer and the engine must never both write the records of one form. For the same
 * reason a form keeps its addresses while its package has a fault: they explain the fault instead of opening the old page.
 */
@Component("nativeFormAddresses")
public class NativeFormAddressFilter extends HttpFilter {
    @Serial
    private static final long serialVersionUID = 1L;

    private final transient NativeFormRouter router;
    private final transient FormAudit audit;

    public NativeFormAddressFilter(NativeFormRouter router, FormAudit audit) {
        this.router = router;
        this.audit = audit;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: the target is the context path plus the fixed route /form/native with URI-encoded parameters. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "the target is the context path plus the fixed route /form/native with URI-encoded parameters")
    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
        Optional<NativeFormRouter.Claim> claim;
        try {
            claim = router.claim(ContainerRequestPath.of(request), new Parameters(request));
        } catch (InvalidParameterException malformed) {
            MalformedRequestParameters.refuse(malformed, request, response);
            return;
        } catch (RequestRefused refusal) {
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (user != null) audit.write(user, FormAudit.Event.REFUSED, FormAddress.NONE, "invalid");
            FormExplanation.of(FormExplanation.Reason.INVALID, PageTexts.locale(user, request), null, null, null, 0).show(request, response);
            return;
        }
        if (claim.isEmpty()) {
            chain.doFilter(request, response);
        } else if (reads(request)) {
            response.setHeader("Cache-Control", "no-store");
            response.sendRedirect(ContainerRequestPath.localPath(request, claim.get().url()));
        } else {
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (user != null) audit.write(user, FormAudit.Event.REFUSED, claim.get().formId(), null, null, 0, claim.get().plan() == null ? "unavailable" : "outdated");
            Locale locale = PageTexts.locale(user, request);
            FormExplanation page = claim.get().plan() == null ? FormExplanation.notSaved(locale, claim.get().problem())
                    : FormExplanation.outdated(locale, FormPageAssembler.title(claim.get().plan(), locale.getLanguage()), claim.get().url());
            page.show(request, response);
        }
    }

    private static boolean reads(HttpServletRequest request) {
        return "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
    }

    /**
     * Reads a parameter only when somebody asks for it. The body of an upload or of another page's request must not be
     * parsed here just to find out that the address is not a form.
     */
    private static final class Parameters extends AbstractMap<String, String[]> {
        private final HttpServletRequest request;

        private Parameters(HttpServletRequest request) {
            this.request = request;
        }

        @Override
        public String[] get(Object name) {
            return name instanceof String text ? request.getParameterValues(text) : null;
        }

        @Override
        public boolean containsKey(Object name) {
            return get(name) != null;
        }

        @Override
        public Set<Map.Entry<String, String[]>> entrySet() {
            return request.getParameterMap().entrySet();
        }
    }
}
