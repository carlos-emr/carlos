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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.login.tld;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
 * Source policy for {@code <security:oscarSec>} blocks that send the user away.
 *
 * <p>Without {@code reverse} the tag runs its body when the user <em>holds</em> the right, so a
 * body that redirects to the security error page refuses exactly the people who are allowed in.
 * {@code DashboardDisplay.jsp} and {@code DrilldownDisplay.jsp} shipped that way and refused every
 * dashboard user granted {@code w} or {@code x}. A redirecting block must therefore be reversed,
 * unless it tests the patient-lock right {@code "o"}, where holding the right is the refusal.</p>
 *
 * @since 2026-12-09
 */
@Tag("unit")
@DisplayName("oscarSec redirect gate policy")
class SecurityTagRedirectGatePolicyUnitTest {

    private static final Path WEBAPP = Path.of(System.getProperty("basedir", ".")).resolve("src/main/webapp");
    private static final Pattern OPEN_TAG = Pattern.compile("<(\\w+):oscarSec\\b");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern REDIRECT = Pattern.compile("securityError|sendRedirect|c:redirect");

    @Test
    @DisplayName("should reverse every oscarSec block that redirects, except patient-lock checks")
    void shouldReverseRedirectingGates_forEveryJsp() throws IOException {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(WEBAPP)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".jsp") || p.toString().endsWith(".jspf")).toList()) {
                violations.addAll(violationsIn(WEBAPP.relativize(file).toString(),
                        Files.readString(file, StandardCharsets.UTF_8)));
            }
        }
        assertThat(violations).as("oscarSec blocks that redirect users who hold the right").isEmpty();
    }

    @Test
    @DisplayName("should flag the inverted dashboard gate shape")
    void shouldFlagInvertedGate_forDashboardShape() {
        String jsp = "<security:oscarSec roleName='${ sessionScope[userrole] }' rights=\"w\"\n"
                + "   objectName=\"_dashboardDisplay\">\n"
                + "    <c:redirect url=\"/securityError?type=_dashboardDisplay\"/>\n"
                + "</security:oscarSec>";
        assertThat(violationsIn("x.jsp", jsp)).hasSize(1);
    }

    @Test
    @DisplayName("should accept reversed gates, lock checks and gates named only in comments")
    void shouldAcceptGate_whenReversedOrLockCheck() {
        String reversed = "<security:oscarSec roleName=\"<%=r%>\" objectName=\"_report\" rights=\"r\" reverse=\"<%=true%>\">"
                + "<% response.sendRedirect(\"securityError\"); %></security:oscarSec>";
        String lock = "<security:oscarSec roleName=\"<%=r%>\" objectName='<%=\"_eChart$\"+d%>' rights=\"o\" reverse=\"<%=false%>\">"
                + "<% response.sendRedirect(\"noRights\"); %></security:oscarSec>";
        String comment = "<%-- the <security:oscarSec> gate below --%>\n" + reversed;
        assertThat(violationsIn("a.jsp", reversed)).isEmpty();
        assertThat(violationsIn("b.jsp", lock)).isEmpty();
        assertThat(violationsIn("c.jsp", comment)).isEmpty();
    }

    private static List<String> violationsIn(String name, String source) {
        // Blank comments out (keeping offsets) so prose that names the tag is not parsed as a tag.
        Matcher comments = JSP_COMMENT.matcher(source);
        StringBuilder text = new StringBuilder(source);
        while (comments.find()) {
            for (int i = comments.start(); i < comments.end(); i++) {
                if (text.charAt(i) != '\n') {
                    text.setCharAt(i, ' ');
                }
            }
        }
        String s = text.toString();
        List<String> violations = new ArrayList<>();
        Matcher open = OPEN_TAG.matcher(s);
        while (open.find()) {
            int end = endOfTag(s, open.end());
            if (end < 0) {
                continue;
            }
            String tag = s.substring(open.start(), end + 1);
            if (tag.endsWith("/>")) {
                continue;
            }
            int close = s.indexOf("</" + open.group(1) + ":oscarSec>", end);
            String body = close < 0 ? "" : s.substring(end + 1, close);
            if (REDIRECT.matcher(body).find() && !isReversed(tag) && !"o".equals(attribute(tag, "rights"))) {
                int line = (int) s.substring(0, open.start()).chars().filter(c -> c == '\n').count() + 1;
                violations.add(name + ":" + line);
            }
        }
        return violations;
    }

    /** Index of the tag's closing {@code >}, skipping any inside quoted attribute values. */
    private static int endOfTag(String s, int from) {
        char quote = 0;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static boolean isReversed(String tag) {
        String reverse = attribute(tag, "reverse");
        return reverse != null && reverse.contains("true");
    }

    private static String attribute(String tag, String name) {
        Matcher m = Pattern.compile("\\b" + name + "\\s*=\\s*([\"'])(.*?)\\1", Pattern.DOTALL).matcher(tag);
        return m.find() ? m.group(2).trim() : null;
    }
}
