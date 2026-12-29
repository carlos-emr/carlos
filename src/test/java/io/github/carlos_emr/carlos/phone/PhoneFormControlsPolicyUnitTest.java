/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
            "<%=UserPreferenceFieldComposer.getTextData(prefs, \"pref.\" + UserProperty.FAX)%>";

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
    void shouldKeepTheSharedEntryRules_onTheCorrectionPage() throws IOException {
        String page = Files.readString(WEB.resolve(JSP + "common/phoneFormError.jsp"));
        assertThat(page).contains(INCLUDE, "data-carlos-phone=", "xml_p_fax", "appointmentCardFax.value", "'fax'", "'phone'");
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
        assertThat(Files.readString(WEB.resolve("js/demographic/field-length-limits.js")))
                .contains("phone: 40,", "phone2: 40,");
    }

    @Test
    void shouldLeaveSeparatelyStoredPatientAndContactExtensionsIndependent() throws IOException {
        for (String page : List.of("add-form-personal.jsp", "edit-form-personal.jsp", "addEditContact.jsp")) {
            assertThat(Files.readString(WEB.resolve(JSP + "demographic/" + page)))
                    .contains("data-carlos-phone=\"ext\"").doesNotContain("data-carlos-phone-joined-base");
        }
    }

    @Test
    void shouldDefineNoPhoneFormatterOrValidator_onAnyPage() throws IOException {
        Pattern retired = Pattern.compile("\\b(?:formatPhoneNum|isFaxNumberCorrect|rePhone)\\b"
                + "|###-###-####|" + Pattern.quote("^\\d{3}-\\d{3}-\\d{4}$"));
        List<Path> violations = new ArrayList<>();
        try (var files = Files.walk(WEB)) {
            // Page fragments and scripts may have framework-specific file extensions.
            for (Path page : files.filter(Files::isRegularFile).sorted().toList()) {
                String source = Files.readString(page, StandardCharsets.ISO_8859_1);
                if (retired.matcher(source).find()) violations.add(WEB.relativize(page));
            }
        }
        Path providers = Path.of("src/main/java/io/github/carlos_emr/carlos/providers/pageUtil");
        for (String name : List.of("ProEditPhoneNumController.java", "ProEditFaxNumController.java")) {
            String controller = Files.readString(providers.resolve(name));
            if (controller.contains("Pattern.compile(") || controller.contains(".matches(")) violations.add(Path.of(name));
        }
        assertThat(violations).as("Page and provider-specific phone validation").isEmpty();
    }

    @Test
    void shouldMatchThePostMigrationCapacity_ofClinicalRecordBoxes() throws IOException {
        var forms = Map.of(
                "formbchppg1.jsp", List.of("pg1_phone", "pg1_emergContactPhone", "pg1_mdPhone"),
                "formMentalHealthForm1.jsp", List.of("telephoneNumber", "faxNumber"),
                "formDischargeSummary.jsp", List.of("phoneNumber1", "phoneNumber2", "phoneNumber3", "phoneNumber4"),
                "formbcinr.jsp", List.of("c_phone1", "c_phone2", "c_phone3"));
        for (var form : forms.entrySet()) {
            String page = Files.readString(WEB.resolve(JSP + "form/" + form.getKey()));
            for (String name : form.getValue()) {
                Matcher control = CONTROL.matcher(page);
                assertThat(control.results().map(match -> match.group())
                        .filter(tag -> name.equals(attribute(tag, "name"))).toList())
                        .as("%s#%s", form.getKey(), name).singleElement().satisfies(tag ->
                                assertThat(attribute(tag, "maxlength")).isEqualTo(switch (form.getKey()) {
                                    case "formMentalHealthForm1.jsp" -> "20";
                                    case "formDischargeSummary.jsp" -> "30";
                                    case "formbcinr.jsp" -> "c_phone3".equals(name) ? "20" : "40";
                                    default -> "40";
                                }));
            }
        }
    }

    @Test
    void shouldAllowClearingRxOverrides_whileProfessionalWorkPhoneRemainsRequired() throws IOException {
        for (String page : List.of("providerPhone.jsp", "providerFax.jsp")) {
            String source = Files.readString(WEB.resolve(JSP + "provider/" + page));
            Matcher input = inputTags(source);
            assertThat(input.results().map(match -> match.group())
                    .filter(tag -> "faxNumber".equals(attribute(tag, "name"))).toList()).as(page)
                    .singleElement().satisfies(tag ->
                            assertThat(tag).doesNotMatch("(?is).*\\s(?:disabled|readonly|required)\\b.*"));
        }
        String professional = Files.readString(WEB.resolve("js/demographic/professional-contact-editor.js"));
        assertThat(professional).contains("fieldname == 'pcontact.workPhone' && fieldvalue.length == 0");
    }

    @Test
    void shouldDefineNoFaxValidator_inSendTimePagesOrManager() throws IOException {
        String consultation = Files.readString(WEB.resolve(JSP + "encounter/oscarConsultationRequest/ConsultationFormRequest.jsp"));
        assertThat(consultation).doesNotContain("checkPhone(").contains("requestScope.phoneFaxError", "requestScope.errorMessage");
        String resend = Files.readString(WEB.resolve("js/manageFaxes.js"));
        assertThat(resend).contains("carlosPhoneInput.read(answer, 'fax')").doesNotContain("answer.trim().replace", "{7,15}");
        String cover = Files.readString(WEB.resolve(JSP + "fax/CoverPage.jsp"));
        assertThat(cover).doesNotContain("minlength:", ".val().length > 6");
        assertThat(cover).contains("carlos:forHtmlAttribute(recipient.formFragment)");
        assertThat(Files.readString(Path.of("src/main/java/io/github/carlos_emr/carlos/managers/FaxManagerImpl.java")))
                .doesNotContain("validateFaxNumber(");
    }

    private Matcher inputTags(String jsp) {
        // Remove nested server tags before scanning the HTML. UserPreferenceFieldComposer
        // writes a field's name and value as a pair, so the expression is its binding in source.
        String markup = jsp.replace(PREFERENCE_FAX, "name=\"pref.fax\"")
                .replaceAll("(?s)<%.*?%>", "")
                .replaceAll("(?s)<(?:carlos:encode|fmt:message)\\b[^>]*?/>", "");
        return CONTROL.matcher(markup);
    }

    private void verifyControl(String jsp, String name, String kind, String control) {
        Matcher matcher = inputTags(jsp);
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
