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
package io.github.carlos_emr.carlos.admin;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins that every {@code popupPage(...)} link on the Administration page opens under the
 * application context path (issue #7141). The "Payments Received" link once passed a bare
 * {@code /billing/CA/ON/BillingONPayment}, which is a 404 whenever CARLOS is deployed under
 * a context path such as {@code /carlos}.
 *
 * <p>JSP comments are removed before scanning so retired, commented-out links do not count.
 *
 * @since 2026-12-10
 */
@DisplayName("Administration Popup Link Context Path Tests")
@Tag("unit")
@Tag("fast")
@Tag("admin")
class AdministrationPopupLinkContextPathUnitTest {

    private static final Path ADMIN_JSP = Path.of("src/main/webapp/WEB-INF/jsp/admin/admin.jsp");
    private static final String CONTEXT_PREFIX = "${pageContext.request.contextPath}";
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern POPUP_CALL =
            Pattern.compile("popupPage\\(\\s*\\d+\\s*,\\s*\\d+\\s*,\\s*[\"']([^\"']*)");

    @Test
    @DisplayName("should prefix every popup url with the context path")
    void shouldPrefixEveryPopupUrl_withTheContextPath() throws IOException {
        String jsp = JSP_COMMENT.matcher(Files.readString(ADMIN_JSP, StandardCharsets.UTF_8)).replaceAll("");
        Matcher call = POPUP_CALL.matcher(jsp);
        List<String> bare = new ArrayList<>();
        while (call.find()) {
            if (!call.group(1).startsWith(CONTEXT_PREFIX)
                    && !call.group(1).startsWith("${carlos:forJavaScriptAttribute(pageContext.request.contextPath)}")) {
                bare.add(call.group(1));
            }
        }
        assertThat(bare).isEmpty();
    }
}
