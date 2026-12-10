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
 * <p>The base must be exactly the context root, and a page that sets one may not address anything
 * with {@code ../}: under {@code /carlos/} that climbs out of the application. Such a link only
 * worked where the browser refused the base, so making the base valid would break it there.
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
    /**
     * The context root, the only base a page may set, in each spelling the pages use: the context path with its
     * final {@code /}, encoded for the attribute. A bare context path ({@code /carlos}) would resolve
     * {@code encounter/...} to {@code /encounter/...}, and a longer path would put every link under it. A space in
     * a spelling marks the only places whitespace may appear (between code tokens and attributes). Anywhere else,
     * inside a string literal or in the attribute's own text, whitespace would become part of the URL.
     */
    private static final List<String> CONTEXT_ROOT_SPELLINGS = List.of(
            "<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute( request.getContextPath() + \"/\" ) %>",
            "<%= SafeEncode.forHtmlAttribute( request.getContextPath() + \"/\" ) %>",
            "<carlos:encode value='<%= request.getContextPath() + \"/\" %>' context=\"htmlAttribute\" />",
            "<carlos:encode value='${pageContext.request.contextPath}' context='htmlAttribute' />/",
            "${carlos:forHtmlAttribute( pageContext.request.contextPath )}/");
    private static final List<Pattern> CONTEXT_ROOT_HREFS = CONTEXT_ROOT_SPELLINGS.stream()
            .map(JspBaseHrefPolicyUnitTest::spellingPattern)
            .toList();
    private static final Pattern HREF_VALUE_START = Pattern.compile("(?i)\\shref\\s*=\\s*([\"'])");
    /**
     * Request accessors that only ever yield the server-side view of the origin, which behind a proxy or
     * port-forward is not the browser's.
     */
    private static final Pattern REQUEST_ORIGIN_CALL = Pattern.compile(
            "getScheme\\s*\\(|getServerName\\s*\\(|getServerPort\\s*\\(|getRequestURL\\s*\\("
                    + "|request\\s*\\.\\s*(?:scheme|serverName|serverPort|requestURL)\\b");
    /** A URL climbing a directory ({@code '../x'}, {@code src="../x"}, {@code url(../x)}). */
    private static final Pattern PARENT_RELATIVE_URL = Pattern.compile("[\"'(=]\\s*\\.\\./");
    /** Server-side includes resolve against the JSP file, never against the page's base. */
    private static final Pattern SERVER_SIDE_INCLUDE = Pattern.compile(
            "<%@[\\s\\S]*?%>|<jsp:include\\b[^>]*>|<jsp:directive\\.include\\b[^>]*>");
    private static final Pattern HTML_COMMENT = Pattern.compile("<!--[\\s\\S]*?-->");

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

    /**
     * Under a context-root base, {@code ../x} resolves above the application ({@code /x}). It only ever worked where
     * the browser refused the base, as it did behind a port-forward, so fixing the base would break it there too.
     */
    @Test
    void shouldNotClimbAboveTheContextRoot_inPagesWithABase() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path page : pageFiles()) {
            String source = withoutJspComments(Files.readString(page));
            if (baseTags(source).stream().noneMatch(tag -> HREF_ATTRIBUTE.matcher(tag).find())) {
                continue;
            }
            String clientSide = blank(blank(source, SERVER_SIDE_INCLUDE), HTML_COMMENT);
            Matcher url = PARENT_RELATIVE_URL.matcher(clientSide);
            while (url.find()) {
                violations.add(PROJECT_ROOT.relativize(page) + ":" + lineOf(clientSide, url.start()));
            }
        }
        assertThat(violations)
                .as("a page whose <base href> is the context root must address other pages from that root "
                        + "(form/x, rx/x) or from the context path, never with ../")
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
                "<base href=\"images/\">",
                // The context path without its final "/": encounter/x would resolve to /encounter/x.
                "<base href=\"<%= SafeEncode.forHtmlAttribute(request.getContextPath()) %>\">",
                // A directory below the context root: every relative link would land under rx/.
                "<base href=\"<%= SafeEncode.forHtmlAttribute(request.getContextPath() + \"/rx/\") %>\">",
                // The context root, but printed without an attribute encoder.
                "<base href=\"${pageContext.request.contextPath}/\">",
                // Whitespace inside the string literal: /carlos /, so links resolve under /carlos%20/.
                "<base href=\"<%= SafeEncode.forHtmlAttribute(request.getContextPath() + \" /\") %>\">",
                // Whitespace in the attribute's own text between the context path and its final /.
                "<base href=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)} /\">");

        List<String> tags = baseTags(source);

        assertThat(tags).hasSize(11);
        assertThat(tags).allSatisfy(tag -> assertThat(baseTagProblem(tag)).as(tag).isNotNull());
    }

    @Test
    void shouldFindParentRelativeUrls_onlyWhereTheBrowserResolvesThem() {
        String clientSide = blank(blank(String.join("\n",
                "<%@ include file=\"../includes/header.jspf\" %>",
                "<jsp:include page=\"../includes/footer.jsp\"/>",
                "<!-- <img src=\"../images/old.png\"> -->",
                "<a href=\"#\" onclick=\"popupPage(230,860,'../setProviderStaleDate');\">",
                "<img src=\"../images/expander.png\">"), SERVER_SIDE_INCLUDE), HTML_COMMENT);

        Matcher url = PARENT_RELATIVE_URL.matcher(clientSide);
        List<Integer> lines = new ArrayList<>();
        while (url.find()) {
            lines.add(lineOf(clientSide, url.start()));
        }

        assertThat(lines).containsExactly(4, 5);
    }

    @Test
    void shouldAcceptContextRelativeBases_forEveryCurrentForm() {
        String source = String.join("\n",
                "<base href=\"<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + \"/\") %>\">",
                "<base href=\"<carlos:encode value='<%= request.getContextPath() + \"/\" %>' context=\"htmlAttribute\"/>\">",
                "<base href=\"<%= SafeEncode.forHtmlAttribute(request.getContextPath() + \"/\") %>\">",
                "<base href=\"<carlos:encode value='${pageContext.request.contextPath}' context='htmlAttribute'/>/\">",
                "<base href=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)}/\">",
                // Whitespace only between code tokens, or around the whole value (which browsers trim).
                "<base href=\"<carlos:encode value='<%=request.getContextPath()+\"/\"%>' context=\"htmlAttribute\"/>\">",
                "<base href=\" <%= SafeEncode.forHtmlAttribute( request.getContextPath()  +  \"/\" ) %> \">",
                "<base target=\"_self\">",
                "// a bare relative path resolved against this page's <base>, which is the context root",
                "<basefont size=\"3\">");

        List<String> tags = baseTags(source);

        assertThat(tags).hasSize(9);
        assertThat(tags).allSatisfy(tag -> assertThat(baseTagProblem(tag)).as(tag).isNull());
    }

    /**
     * Why a base tag is refused, or {@code null} when its href is the context root. A tag without
     * {@code href} (or prose that merely says "&lt;base&gt;") does not change URL resolution.
     */
    static String baseTagProblem(String tag) {
        if (!HREF_ATTRIBUTE.matcher(tag).find()) {
            return null;
        }
        if (ORIGIN_SOURCE.matcher(tag).find()) {
            return "names an origin";
        }
        String href = hrefValue(tag);
        // Browsers trim the attribute's leading and trailing whitespace from a URL, so only the inside counts.
        if (href == null || CONTEXT_ROOT_HREFS.stream().noneMatch(spelling -> spelling.matcher(href.strip()).matches())) {
            return "is not the encoded context root (" + String.join(" | ", CONTEXT_ROOT_SPELLINGS) + ")";
        }
        return null;
    }

    /** A spelling as a pattern: each space may be any run of whitespace, or none; everything else is literal. */
    private static Pattern spellingPattern(String spelling) {
        StringBuilder regex = new StringBuilder();
        for (String token : spelling.split(" ", -1)) {
            if (!regex.isEmpty()) {
                regex.append("\\s*");
            }
            regex.append(Pattern.quote(token));
        }
        return Pattern.compile(regex.toString());
    }

    /**
     * The value of a base tag's {@code href}, or {@code null} when it cannot be read. The value may itself hold JSP
     * expressions, EL and a nested {@code <carlos:encode .../>} whose own attributes are quoted, so the closing quote
     * is the first one outside all of them.
     */
    static String hrefValue(String tag) {
        Matcher start = HREF_VALUE_START.matcher(tag);
        if (!start.find()) {
            return null;
        }
        char quote = start.group(1).charAt(0);
        int depth = 0;
        for (int i = start.end(); i < tag.length(); i++) {
            if (tag.startsWith("<%", i)) {
                int end = tag.indexOf("%>", i + 2);
                if (end < 0) {
                    return null;
                }
                i = end + 1;
            } else if (tag.startsWith("${", i)) {
                int end = tag.indexOf('}', i);
                if (end < 0) {
                    return null;
                }
                i = end;
            } else if (tag.charAt(i) == '<') {
                depth++;
            } else if (tag.charAt(i) == '>' && depth > 0) {
                depth--;
            } else if (tag.charAt(i) == quote && depth == 0) {
                return tag.substring(start.end(), i);
            }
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
        return blank(source, JSP_COMMENT);
    }

    /** Blanks every match of {@code pattern} but keeps its newlines, so reported line numbers stay true. */
    private static String blank(String source, Pattern pattern) {
        Matcher match = pattern.matcher(source);
        StringBuilder out = new StringBuilder();
        while (match.find()) {
            match.appendReplacement(out, Matcher.quoteReplacement(match.group().replaceAll("[^\\n]", "")));
        }
        match.appendTail(out);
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
