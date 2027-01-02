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
import java.util.Set;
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
    /** Stored by older versions; no page shows or writes them. */
    private static final Set<String> KEYS_WITHOUT_A_PAGE = Set.of("APPT_CARD_PHONE", "APPT_CARD_FAX", "pref.fax");

    @Test
    void shouldMarkEveryFormControl_boundToAContactField() throws IOException {
        for (PhoneField field : PhoneFields.contact()) {
            if (field.key() != null && KEYS_WITHOUT_A_PAGE.contains(field.key())) {
                assertThat(field.formControls()).as(field.key()).isEmpty();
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
        assertThat(Files.readString(WEB.resolve(JSP + "eform/efmformadd_data.jsp")))
                .contains("EFormRenderedPageAssembler", ".buildNewFormHtml(request)");
        assertThat(Files.readString(WEB.resolve(JSP + "eform/efmshowform_data.jsp")))
                .contains("EFormRenderedPageAssembler", ".buildStoredFormHtml(request)");
        String eformAssembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/eform/web/EFormRenderedPageAssembler.java"));
        assertThat(eformAssembler)
                .contains("attachSharedAssets(thisEForm, contextPath, false);")
                .contains("attachSharedAssets(eForm, contextPath, true);")
                .contains("eForm.addHeadJavascript(contextPath + \"/share/javascript/carlosPhoneInput.js\");");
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
        Path preferences = Path.of("src/main/java/io/github/carlos_emr/carlos/provider/service/ProviderPhoneProperties.java");
        String source = Files.readString(preferences);
        if (source.contains("Pattern.compile(") || source.contains(".matches(")) violations.add(preferences);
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
        String preferences = Files.readString(WEB.resolve(JSP + "provider/providerpreference.jsp"));
        for (String name : List.of("rxPhone", "faxnumber")) {
            Matcher input = inputTags(preferences);
            assertThat(input.results().map(match -> match.group())
                    .filter(tag -> name.equals(attribute(tag, "name"))).toList()).as(name)
                    .singleElement().satisfies(tag ->
                            assertThat(tag).doesNotMatch("(?is).*\\s(?:disabled|readonly|required)\\b.*"));
        }
        String professional = Files.readString(WEB.resolve("js/demographic/professional-contact-editor.js"));
        assertThat(professional).contains("['lastName', 'firstName', 'workPhone'].map(");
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
        // Remove nested server tags before scanning the HTML.
        String markup = jsp.replaceAll("(?s)<%.*?%>", "")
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
