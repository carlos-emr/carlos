/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keeps every page's {@code <base href>}, and every URL a page builds, free of the request's
 * scheme, host and port.
 *
 * <p>Tomcat's idea of the origin is whatever the reverse proxy forwarded, not what the browser
 * used. Behind a NAT port-forward (an external {@code :8497} mapped to the packaged nginx on
 * {@code :443}) nginx forwards {@code X-Forwarded-Port: 443}, so a base assembled from
 * {@code getScheme()}, {@code getServerName()} and {@code getServerPort()} names
 * {@code https://host:443/carlos/} while the page is on {@code https://host:8497}. Both
 * {@code ResponseDefaultsFilter} and the packaged nginx enforce {@code base-uri 'self'}, so the
 * browser drops that base and every relative link resolves against the page's own directory:
 * Customize Measurements' "View Mapping" became
 * {@code /carlos/encounter/oscarMeasurements/encounter/oscarMeasurements/ViewViewMeasurementMap}
 * (404, 2026.08.0-beta10). Without a CSP the same base would instead send links and form posts to
 * the wrong origin. A context-path base is same-origin by construction and resolves identically
 * wherever the old one worked. Earlier per-area fixes: #2922, #5681, #5786.
 *
 * @since 2026-12-07
 */
@DisplayName("JSP base href policy")
@Tag("unit")
class JspBaseHrefPolicyUnitTest {
    private static final Path PROJECT_ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path WEBAPP = PROJECT_ROOT.resolve("src/main/webapp");

    private static final Pattern PAGE_FILE = Pattern.compile(".*\\.(?:jspf?|tagf?|html?)$");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--[\\s\\S]*?--%>");
    private static final Pattern BASE_TAG_START = Pattern.compile("(?i)<base(?=[\\s/>])");
    private static final Pattern HREF_ATTRIBUTE = Pattern.compile("(?i)\\shref\\s*=");
    /** Anything that names an origin: the request's own scheme/host/port, or a literal one. */
    private static final Pattern ORIGIN_SOURCE = Pattern.compile(
            "getScheme\\s*\\(|getServerName\\s*\\(|getServerPort\\s*\\(|getRequestURL\\s*\\("
                    + "|getHeader\\s*\\(|request\\s*\\.\\s*(?:scheme|serverName|serverPort|requestURL)\\b"
                    + "|://");
    private static final Pattern CONTEXT_PATH = Pattern.compile("getContextPath\\s*\\(\\s*\\)|request\\s*\\.\\s*contextPath\\b");
    /** Request accessors that only ever yield the server-side view of the origin. */
    private static final Pattern REQUEST_ORIGIN_CALL = Pattern.compile(
            "getScheme\\s*\\(|getServerName\\s*\\(|getServerPort\\s*\\("
                    + "|pageContext\\s*\\.\\s*request\\s*\\.\\s*(?:scheme|serverName|serverPort)\\b");

    @Test
    void shouldBuildEveryBaseHref_fromTheContextPathAlone() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path page : pageFiles()) {
            String source = withoutJspComments(Files.readString(page));
            for (String tag : baseTags(source)) {
                String problem = baseTagProblem(tag);
                if (problem != null) {
                    violations.add(location(page, source, tag) + " " + problem + ": " + tag);
                }
            }
        }
        assertThat(violations)
                .as("every <base href> must be the context path, never an origin built from the request "
                        + "(use <%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute("
                        + "request.getContextPath() + \"/\") %>)")
                .isEmpty();
    }

    @Test
    void shouldNotReadTheRequestOrigin_inAnyPage() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path page : pageFiles()) {
            String source = withoutJspComments(Files.readString(page));
            Matcher call = REQUEST_ORIGIN_CALL.matcher(source);
            while (call.find()) {
                violations.add(PROJECT_ROOT.relativize(page) + ":" + lineOf(source, call.start()) + " " + call.group());
            }
        }
        assertThat(violations)
                .as("pages must build URLs from request.getContextPath(); the server's scheme/host/port are "
                        + "not the browser's origin behind a proxy or port-forward")
                .isEmpty();
    }

    @Test
    void shouldFlagHostDerivedBases_forEveryFormerVariant() {
        String origin = "request.getScheme() + \"://\" + request.getServerName() + \":\" + request.getServerPort()"
                + " + request.getContextPath() + \"/\"";
        String source = String.join("\n",
                "<base href=\"<%= " + origin + " %>\">",
                "<base href=\"<carlos:encode value='<%= " + origin + " %>' context=\"htmlAttribute\"/>\">",
                "<base href=\"<%= SafeEncode.forHtmlAttribute(" + origin + ") %>\">",
                "<base href=\"<carlos:encode value='${pageContext.request.scheme}' context='htmlAttribute'/>://"
                        + "<carlos:encode value='${pageContext.request.serverName}' context='htmlAttribute'/>:"
                        + "<carlos:encode value='${pageContext.request.serverPort}' context='htmlAttribute'/>"
                        + "<carlos:encode value='${pageContext.request.contextPath}' context='htmlAttribute'/>/\">",
                "<base href=\"https://example.org/carlos/\">",
                "<base href=\"images/\">");

        List<String> tags = baseTags(source);

        assertThat(tags).hasSize(6);
        assertThat(tags).allSatisfy(tag -> assertThat(baseTagProblem(tag)).as(tag).isNotNull());
    }

    @Test
    void shouldAcceptContextRelativeBases_forEveryCurrentForm() {
        String source = String.join("\n",
                "<base href=\"<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + \"/\") %>\">",
                "<base href=\"<carlos:encode value='<%= request.getContextPath() + \"/\" %>' context=\"htmlAttribute\"/>\">",
                "<base href=\"<%= SafeEncode.forHtmlAttribute(request.getContextPath() + \"/\") %>\">",
                "<base href=\"<carlos:encode value='${pageContext.request.contextPath}' context='htmlAttribute'/>/\">",
                "<base href=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)}/\">",
                "<base target=\"_self\">",
                "// a bare relative path resolved against this page's <base>, which is the context root",
                "<basefont size=\"3\">");

        List<String> tags = baseTags(source);

        assertThat(tags).hasSize(7);
        assertThat(tags).allSatisfy(tag -> assertThat(baseTagProblem(tag)).as(tag).isNull());
    }

    /**
     * Why a base tag is refused, or {@code null} when it is the context path alone. A tag without
     * {@code href} (or prose that merely says "&lt;base&gt;") does not change URL resolution.
     */
    static String baseTagProblem(String tag) {
        if (!HREF_ATTRIBUTE.matcher(tag).find()) {
            return null;
        }
        if (ORIGIN_SOURCE.matcher(tag).find()) {
            return "names an origin";
        }
        if (!CONTEXT_PATH.matcher(tag).find()) {
            return "is not built from the context path";
        }
        return null;
    }

    /**
     * Every {@code <base ...>} tag in a page, whole. JSP expressions and nested custom actions
     * inside the attribute contain {@code >} themselves, so the end of the tag is found by nesting
     * depth rather than by the first {@code >}.
     */
    static List<String> baseTags(String source) {
        List<String> tags = new ArrayList<>();
        Matcher start = BASE_TAG_START.matcher(source);
        while (start.find()) {
            int depth = 0;
            for (int i = start.start() + 1; i < source.length(); i++) {
                if (source.startsWith("<%", i)) {
                    int end = source.indexOf("%>", i + 2);
                    if (end < 0) {
                        break;
                    }
                    i = end + 1;
                } else if (source.charAt(i) == '<') {
                    depth++;
                } else if (source.charAt(i) == '>' && depth-- == 0) {
                    tags.add(source.substring(start.start(), i + 1));
                    break;
                }
            }
        }
        return tags;
    }

    /** Blanks JSP comments but keeps their newlines, so reported line numbers stay true. */
    private static String withoutJspComments(String source) {
        Matcher comment = JSP_COMMENT.matcher(source);
        StringBuilder out = new StringBuilder();
        while (comment.find()) {
            comment.appendReplacement(out, Matcher.quoteReplacement(comment.group().replaceAll("[^\\n]", "")));
        }
        comment.appendTail(out);
        return out.toString();
    }

    private static String location(Path page, String source, String tag) {
        return PROJECT_ROOT.relativize(page) + ":" + lineOf(source, source.indexOf(tag));
    }

    private static int lineOf(String source, int offset) {
        return (int) source.substring(0, offset).chars().filter(c -> c == '\n').count() + 1;
    }

    private static List<Path> pageFiles() throws IOException {
        try (Stream<Path> paths = Files.walk(WEBAPP)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> PAGE_FILE.matcher(path.getFileName().toString()).matches())
                    .sorted()
                    .toList();
        }
    }
}
