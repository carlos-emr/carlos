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
package io.github.carlos_emr.carlos.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins how the password pages' scripts write bundle messages.
 *
 * <p>The password, PIN and security record scripts show bundle messages in {@code alert()} and
 * {@code confirm()} boxes. A translation may contain a quote: French reads "Code d'accès est trop
 * court" and "Nom d'utilisateur", and written raw into a single-quoted JavaScript string that
 * apostrophe ended the string, so the whole script failed to parse in French and every check it
 * makes (the forced reset page's live checklist included) was silently skipped, leaving only the
 * server's. Each message is captured with {@code <fmt:message var=...>}, which writes nothing, and
 * encoded where the script uses it.</p>
 *
 * @since 2026-12-09
 */
@DisplayName("Password page script messages")
@Tag("unit")
class PasswordScriptMessageEncodingUnitTest {
    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path JSP_ROOT = resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp"));
    private static final Path WEBAPP_ROOT = resolveProjectPath(Path.of("src/main/webapp"));

    /** Pages whose inline scripts show bundle messages in dialogs. */
    private static final List<String> PAGES_WITH_DIALOG_SCRIPTS = List.of(
            "login/forcepasswordreset.jsp");

    @Test
    @DisplayName("should encode password, PIN and security record alert messages for their JavaScript strings")
    void shouldEncodeAlertMessages_inPasswordScripts() throws Exception {
        // Inline scripts only: an external script's src may itself hold a JSP expression or a
        // <fmt:message> (the calendar's language file), which is part of a URL, not script text.
        Pattern scriptBlock = Pattern.compile("(?is)<script\\b(?![^>]*\\bsrc\\s*=)[^>]*>(.*?)</script>");
        Pattern capturedMessage = Pattern.compile("<fmt:message\\s+key=\"[^\"]+\"\\s+var=\"[^\"]+\"\\s*/>");
        Map<String, String> scripts = new LinkedHashMap<>();
        for (String jsp : PAGES_WITH_DIALOG_SCRIPTS) {
            StringBuilder inline = new StringBuilder();
            Matcher block = scriptBlock.matcher(readJsp(jsp));
            while (block.find()) {
                inline.append(block.group(1));
            }
            // A capture writes nothing, so one inside a script is not message text (Edit Security
            // Record captures its MFA reset failure there and encodes it on the next line).
            scripts.put(jsp, capturedMessage.matcher(inline).replaceAll(""));
        }
        // checkPassword.js.jsp is served as JavaScript: all of it is script except the captures.
        scripts.put("js/checkPassword.js.jsp",
                capturedMessage.matcher(readWebAsset("js/checkPassword.js.jsp")).replaceAll(""));

        assertThat(scripts).allSatisfy((name, script) -> assertThat(script)
                .as(name)
                .doesNotContain("<fmt:message")
                .contains("alert('${carlos:forJavaScript("));

        // mcedt/mailbox/changepass.jsp moved its script to js/mcedt/changepass.js and passes
        // localized messages via HTML-attribute-encoded data-* attributes.
        String changepass = readJsp("mcedt/mailbox/changepass.jsp");
        assertThat(scriptBlock.matcher(changepass).find()).isFalse();
        assertThat(changepass)
                .contains("src=\"/js/mcedt/changepass.js\"")
                .contains("data-password-required=\"${carlos:forHtmlAttribute(")
                .contains("data-password-mismatch=\"${carlos:forHtmlAttribute(");

        // provider/providerchangepassword.jsp moved its script to js/provider/providerChangePassword.js
        // and passes localized messages and policy settings via carlos:forJsonAttribute(page.settings).
        String providerChangePass = readJsp("provider/providerchangepassword.jsp");
        assertThat(scriptBlock.matcher(providerChangePass).find()).isFalse();
        assertThat(providerChangePass)
                .contains("src=\"/js/provider/providerChangePassword.js\"")
                .contains("data-settings=\"${carlos:forJsonAttribute(page.settings)}\"");

        String securityAdd = readJsp("admin/securityaddarecord.jsp");
        assertThat(scriptBlock.matcher(securityAdd).find()).isFalse();
        assertThat(securityAdd)
                .contains("src=\"/js/admin/securityAddRecord.js\"")
                .contains("data-settings=\"${carlos:forJsonAttribute(page.settings)}\"");

        String securityUpdate = readJsp("admin/securityupdatesecurity.jsp");
        assertThat(scriptBlock.matcher(securityUpdate).find()).isFalse();
        assertThat(securityUpdate)
                .contains("src=\"/js/admin/securityUpdateSecurity.js\"")
                .contains("data-settings=\"${carlos:forJsonAttribute(page.settings)}\"");
    }

    private static String readJsp(String relativePath) throws Exception {
        return Files.readString(JSP_ROOT.resolve(relativePath));
    }

    /** Reads a JSP served directly from the webapp root (outside {@code WEB-INF/jsp}). */
    private static String readWebAsset(String relativePath) throws Exception {
        return Files.readString(WEBAPP_ROOT.resolve(relativePath));
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int checkedParents = 0; current != null && checkedParents < 6; checkedParents++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isRegularFile(candidate) || Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath + " from "
                + System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")));
    }
}
