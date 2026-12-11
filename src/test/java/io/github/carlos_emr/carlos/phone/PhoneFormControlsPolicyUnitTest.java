/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PhoneFormControlsPolicyUnitTest {
    private static final Path WEB = Path.of("src/main/webapp");
    private static final String JSP = "WEB-INF/jsp/";
    private static final String INCLUDE = "file=\"/WEB-INF/jspf/carlos-phone-input.jspf\"";
    private static final Pattern CONTROL = Pattern.compile("(?is)<input\\b[^>]*>");
    private static final String PREFERENCE_FAX =
            "<%=UserPreference2Action.getTextData(prefs, \"pref.\" + UserProperty.FAX)%>";

    @Test
    void shouldMarkEveryFormControl_boundToAContactField() throws IOException {
        for (PhoneField field : PhoneFields.contact()) {
            if ("APPT_CARD_PHONE".equals(field.key()) || "APPT_CARD_FAX".equals(field.key())) {
                assertThat(field.formControls()).as("historical fallback key").isEmpty();
                continue;
            }
            assertThat(field.formControls()).as("%s.%s", field.table(), field.label()).isNotEmpty();
            String kind = switch (field.kind()) {
                case PHONE -> "phone";
                case FAX -> "fax";
                case PATIENT_PHONE -> "patient";
                case EXTENSION -> "ext";
            };
            if (field.store() == PhoneField.Store.DELIMITED_LIST) {
                kind += "-list";
            }
            for (String control : field.formControls()) {
                String[] parts = control.split("#");
                String page = Files.readString(WEB.resolve(parts[0]));
                verifyControl(page, parts[1], kind, control);
                if (parts[0].endsWith("-form-personal.jsp")) {
                    String parent = parts[0].replace("-form-personal.jsp", ".jsp");
                    String shell = Files.readString(WEB.resolve(parent));
                    assertThat(shell).contains(Path.of(parts[0]).getFileName().toString(), INCLUDE);
                } else {
                    assertThat(page).as(control).contains(INCLUDE);
                }
            }
        }
    }

    @Test
    void shouldCoverTransientFaxControls_inTheirRenderingPages() throws IOException {
        String consultation = JSP + "encounter/oscarConsultationRequest/ConsultationFormRequest.jsp";
        String cover = JSP + "fax/CoverPage.jsp";
        for (String binding : List.of(consultation + "#copytoSpecialistFax", cover + "#recipientFaxNumber",
                cover + "#additionalRecipient_fax")) {
            String[] parts = binding.split("#");
            String page = Files.readString(WEB.resolve(parts[0]));
            verifyControl(page, parts[1], "fax", binding);
            assertThat(page).contains(INCLUDE);
        }
        String toolbar = Files.readString(WEB.resolve(JSP + "eform/eformFloatingToolbar/eform_floating_toolbar.jspf"));
        verifyControl(toolbar, "remoteFaxNumber", "fax", "eForm toolbar");
        assertThat(toolbar).contains("carlos-phone-messages.jspf");
        for (String renderer : List.of("efmformadd_data.jsp", "efmshowform_data.jsp")) {
            String page = Files.readString(WEB.resolve(JSP + "eform/" + renderer));
            assertThat(page).contains("addHeadJavascript(request.getContextPath()+\"/share/javascript/carlosPhoneInput.js\")");
        }
        assertThat(Files.readString(WEB.resolve(JSP + "administration/index.jsp"))).contains(INCLUDE);
        assertThat(Files.readString(WEB.resolve("WEB-INF/jspf/demographic-field-length-limits.jspf")))
                .contains("phone: 40,", "phone2: 40,");
    }

    @Test
    void shouldLeaveSeparatelyStoredPatientAndContactExtensionsIndependent() throws IOException {
        for (String page : List.of("add-form-personal.jsp", "edit-form-personal.jsp", "addEditContact.jsp")) {
            assertThat(Files.readString(WEB.resolve(JSP + "demographic/" + page)))
                    .contains("data-carlos-phone=\"ext\"").doesNotContain("data-carlos-phone-joined-base");
        }
    }

    private void verifyControl(String jsp, String name, String kind, String control) {
        // Remove nested server tags before scanning the HTML. The UserPreferences action
        // writes its name and value as a pair, so the expression is its binding in source.
        String markup = jsp.replace(PREFERENCE_FAX, "name=\"pref.fax\"")
                .replaceAll("(?s)<%.*?%>", "")
                .replaceAll("(?s)<(?:carlos:encode|fmt:message)\\b[^>]*?/>", "");
        Matcher matcher = CONTROL.matcher(markup);
        int found = 0;
        while (matcher.find()) {
            String tag = matcher.group();
            if (!name.equals(attribute(tag, "name")) && !name.equals(attribute(tag, "id"))) continue;
            if ("hidden".equals(attribute(tag, "type"))) continue;
            found++;
            if (tag.matches("(?is).*\\sreadonly\\b.*")) continue;
            assertThat(attribute(tag, "data-carlos-phone")).as(control).isEqualTo(kind);
            assertThat(attribute(tag, "type")).as(control).isIn("", "text", "tel");
            assertThat(tag).as(control).doesNotMatch("(?is).*\\spattern\\s*=.*");
            String limit = attribute(tag, "maxlength");
            if (!limit.isEmpty()) {
                assertThat(Integer.parseInt(limit)).as(control).isGreaterThanOrEqualTo(kind.equals("ext") ? 10 : 40);
            }
        }
        assertThat(found).as(control).isPositive();
    }

    private String attribute(String tag, String attribute) {
        Matcher match = Pattern.compile("(?is)\\s" + attribute + "\\s*=\\s*([\"'])(.*?)\\1").matcher(tag);
        return match.find() ? match.group(2) : "";
    }
}
