/**
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the packaged WAF's per-argument exemptions for clinician free text outside the note
 * route (exclusion ids 1100-1199 in the BEFORE-CRS file).
 *
 * <p>Every route and argument below was measured on a packaged Ubuntu 26.04 install: posted
 * through the front door with six prose shapes, each was answered 403 on the same three that
 * blocked the chart note (932110 on a pasted link carrying {@code &cmd}, 932115/942350 on
 * everyday clinical wording, 931100 on a value beginning with an internal IP link). The table
 * here is the policy contract: a route or argument that leaves the exclusion file without
 * leaving this table fails the build, and vice versa.</p>
 *
 * @since 2026-09-11
 */
@Tag("unit")
@Tag("security")
class ClinicalProseWafExclusionRegressionTest {

    private static final Path EXCLUSIONS = resolveProjectPath(
            Path.of("debian", "assets", "modsecurity", "REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"));
    private static final Path AFTER_CRS_EXCLUSIONS = resolveProjectPath(
            Path.of("debian", "assets", "modsecurity", "RESPONSE-999-EXCLUSION-RULES-AFTER-CRS.conf"));
    private static final Path FORM_PROSE_EXCLUSIONS = resolveProjectPath(
            Path.of("debian", "assets", "modsecurity", "REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf"));
    /**
     * The routes that post the per-row prose fields of {@link #PER_ROW_PROSE_PATTERNS} and
     * {@link #RX_CARD_PROSE_PATTERNS}. Their names carry a row counter, so they have no route rule
     * of their own, but their bodies carry prose all the same.
     */
    private static final List<String> PER_ROW_PROSE_ROUTES = List.of(
            "encounter/Measurements", "oscarMDS/SubmitLab", "demographic/Contact",
            "waitinglist/SetupDisplayWaitingList", "documentManager/SaveAnnotatedDocument",
            "rx/writeScriptSaveAllDrugs", "carlosrx/writeScriptSaveAllDrugs",
            "form/nativeSave", "form/nativeDraft", "form/nativeReport", "form/nativeInvoke");
    /**
     * The rules that may drop CRS 921110 from the raw body: the two editor uploads, the prose routes, FHIR
     * $process-message, and the two settings forms with keys and certificates.
     */
    private static final Set<String> BODY_SMUGGLING_EXCLUSION_IDS =
            Set.of("1050", "1085", "1099", "1315", "1320", "1321");
    /**
     * The five per-row/indexed prose fields whose names carry a numeric index. They cannot be
     * literal ctl targets, so they are config-time regex exclusions in the AFTER-CRS file; each
     * pattern must stay anchored at both ends so only the exact generated shape matches.
     */
    private static final List<String> PER_ROW_PROSE_PATTERNS = List.of(
            "^comments-[0-9]+$",
            "^test_[0-9]+[.]labnotes$",
            "^contact_[0-9]+[.]note$",
            "^waitingListBean[[][0-9]+[]][.]note$",
            "^json[.]annotations(?:[.]array_[0-9]+)?[.]text$");
    /** Native forms engine JSON prose paths: case-sensitive and \z-anchored, retaining attack-xss. */
    private static final List<String> NATIVE_FORM_PROSE_PATTERNS = List.of(
            "^(?-i:json[.]set[.][A-Za-z_][A-Za-z0-9_.-]{0,190})\\z",
            "^(?-i:json[.]rows[.][A-Za-z_][A-Za-z0-9_.-]{0,190}(?:[.]array_[0-9]+)?[.]set[.][A-Za-z_][A-Za-z0-9_.-]{0,190})\\z",
            "^(?-i:json[.]input[.][A-Za-z][A-Za-z0-9_.-]{0,127})\\z");
    /** Rx Save Only: exempt exactly the four observed families; retain SQLi, protocol and XSS. */
    private static final List<String> RX_CARD_PROSE_PATTERNS = List.of(
            "^(?-i:drugName_[0-9]+)\\z", "^(?-i:instructions_[0-9]+)\\z", "^(?-i:rxComment_[0-9]+)\\z");
    private static final String[] RX_CARD_ATTACK_TAGS = {
            "attack-lfi", "attack-rfi", "attack-rce", "attack-injection-php"};
    /**
     * The fields of an eReferral message in which people write sentences, by the name the JSON body
     * processor gives them. The target is written in single quotes, because the pattern holds a "|".
     */
    private static final String FHIR_MESSAGE_PROSE_PATTERN =
            "^(?-i:json[.]entry[.]array_[0-9]+[.]resource[.](?:(?:section[.]array_[0-9]+[.])*text[.]div"
                    + "|(?:note|reasonCode|orderDetail|dosage|provision[.]action)[.]array_[0-9]+[.]text"
                    + "|(?:code|reason|statusReason|businessStatus|cancelationReason)[.]text"
                    + "|comment|description|extraDetails|patientInstruction"
                    + "|reaction[.]array_[0-9]+[.](?:description|substance[.]text"
                    + "|(?:note|manifestation)[.]array_[0-9]+[.]text)"
                    + "|evidence[.]array_[0-9]+[.]code[.]array_[0-9]+[.]text|stage[.]array_[0-9]+[.]summary[.]text"
                    + "|payload[.]array_[0-9]+[.]content(?:String|Attachment[.]title)"
                    + "|content[.]array_[0-9]+[.]attachment[.]title|supportingInfo[.]array_[0-9]+[.]display"
                    + "|extension[.]array_[0-9]+[.](?:valueMarkdown|extension[.]array_[0-9]+[.]valueString)"
                    + "|(?:(?:item|answer)[.]array_[0-9]+[.])+(?:text|valueString|valueCoding[.]display)))\\z";
    /**
     * The only non-prose exclusion the AFTER-CRS file may carry: the session cookie. The CSRF token
     * is no longer exempted here, where a configuration-time exclusion would cover any value on any
     * route; crs-overrides.conf exempts it per request, and only for a value of the token's shape.
     */
    private static final List<String> AFTER_CRS_INFRASTRUCTURE_TARGETS = List.of(
            "!REQUEST_COOKIES:/^JSESSIONID$/");

    /**
     * The six tag families that misread prose. Unlike exclusion 1010 on the note route,
     * attack-xss is NOT removed anywhere in the survey block, the per-row patterns or the
     * form list: the CRS XSS rules did not fire on any measured prose shape at paranoia
     * level 1, and legacy views still render some stored text raw, so that layer stays on.
     */
    private static final String[] CONTENT_ATTACK_TAGS = {
            "attack-sqli", "attack-rce",
            "attack-injection-php", "attack-protocol", "attack-lfi", "attack-rfi"};

    /**
     * One row per rule: id, route, method, exempted prose arguments. The route is the exact
     * address; the method is what the rule chains on. Keep this in the same order as the file
     * so a mismatch reads naturally.
     */
    static Stream<Arguments> exemptedProseRoutes() {
        return Stream.of(
                Arguments.of("1100", "/carlos/encounter/(?:RequestConsultationCreate"
                                + "|RequestConsultationCreateAndPrintPreview|RequestConsultationCreateAndFax"
                                + "|RequestConsultationUpdate|RequestConsultationUpdateAndPrintPreview"
                                + "|RequestConsultationUpdateAndFax|RequestConsultationPrintPreview)", "POST",
                        List.of("reasonForConsultation", "clinicalInformation", "concurrentProblems",
                                "currentMedications", "allergies", "appointmentNotes", "address")),
                Arguments.of("1101", "/carlos/encounter/(?:AddSpecialist|UpdateSpecialist)", "POST",
                        List.of("annotation", "address")),
                Arguments.of("1102", "/carlos/encounter/(?:AddInstitution|UpdateInstitution)", "POST", List.of("annotation")),
                Arguments.of("1103", "/carlos/encounter/(?:AddDepartment|UpdateDepartment)", "POST", List.of("annotation")),
                Arguments.of("1104", "/carlos/tickler/DbTicklerAdd", "POST", List.of("ticklerMessage")),
                Arguments.of("1105", "/carlos/tickler/EditTickler", "POST", List.of("newMessage")),
                Arguments.of("1106", "/carlos/web/dashboard/display/AssignTickler", "POST",
                        List.of("messageAppend", "comments")),
                Arguments.of("1107", "/carlos/rx/writeScript", "POST", List.of("special", "customName")),
                // One rule for each operation: none lets a name through that another operation reads.
                Arguments.of("1108", "/carlos/(?:rx/writeScriptUpdateSpecialInstruction|carlosrx/writeScriptUpdateSpecialInstruction)",
                        "POST", List.of("specialInstruction")),
                Arguments.of("1191", "/carlos/(?:rx/writeScriptNewDrug|carlosrx/writeScriptNewDrug)", "POST",
                        List.of("text")),
                Arguments.of("1192", "/carlos/(?:rx/writeScriptUpdateProperty|carlosrx/writeScriptUpdateProperty)", "POST",
                        List.of("propertyValue")),
                Arguments.of("1193", "/carlos/(?:rx/writeScriptSuggestInstructions|carlosrx/writeScriptSuggestInstructions)", "POST",
                        List.of("term")),
                Arguments.of("1194", "/carlos/(?:rx/writeScriptNewCustomDrug|carlosrx/writeScriptNewCustomDrug)", "POST",
                        List.of("name")),
                Arguments.of("1195", "/carlos/(?:rx/writeScriptChangeToCustomDrug|carlosrx/writeScriptChangeToCustomDrug)", "POST",
                        List.of("customDrugName")),
                Arguments.of("1196", "/carlos/(?:rx/writeScriptSaveCustomName|carlosrx/writeScriptSaveCustomName)", "POST",
                        List.of("customName")),
                Arguments.of("1109", "/carlos/(?:rx/writeScriptParseInstructions|carlosrx/writeScriptParseInstructions)", "POST",
                        List.of("instruction")),
                Arguments.of("1110", "/carlos/(?:rx/discontinueDrug|carlosrx/discontinueDrug)", "POST", List.of("comment", "reason", "drugSpecial")),
                Arguments.of("1111", "/carlos/(?:rx/ViewAddRxComment|carlosrx/ViewAddRxComment)", "POST", List.of("comment")),
                Arguments.of("1146", "/carlos/formBPMH", "POST",
                        List.of("form.note", "bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction")),
                Arguments.of("1147", "/carlos/(?:rx/addFavorite2|rx/addFavoriteWriteScript|carlosrx/addFavorite2|carlosrx/addFavoriteWriteScript)", "POST", List.of("favoriteName")),
                Arguments.of("1112", "/carlos/(?:rx/updateFavorite2|carlosrx/updateFavorite2)", "POST",
                        List.of("special", "customName", "favoriteName")),
                Arguments.of("1113", "/carlos/(?:rx/addAllergy|carlosrx/addAllergy)", "POST", List.of("reactionDescription")),
                Arguments.of("1114", "/carlos/(?:rx/addDrugReason|carlosrx/addDrugReason)", "POST", List.of("comments")),
                Arguments.of("1197", "/carlos/(?:rx/archiveDrugReason|carlosrx/archiveDrugReason)", "POST", List.of("archiveReason")),
                Arguments.of("1115", "/carlos/(?:rx/addPharmacy|rx/savePharmacy|carlosrx/addPharmacy|carlosrx/savePharmacy)", "POST",
                        List.of("pharmacyNotes", "pharmacyName", "pharmacyAddress")),
                Arguments.of("1116", "/carlos/encounter/MeasurementDataSave", "POST", List.of("instruction")),
                Arguments.of("1117", "/carlos/prevention/(?:AddPrevention|AddPreventionAndSubmit|DeletePrevention)", "POST",
                        List.of("comments", "reason", "reasonOtherText", "neverReason", "location2", "providerName")),
                Arguments.of("1118", "/carlos/documentManager/ManageDocument", "POST", List.of("documentDescription")),
                Arguments.of("1119", "/carlos/documentManager/ViewIncomingDocs", "POST", List.of("documentDescription")),
                Arguments.of("1120", "/carlos/(?:oscarMDS/UpdateStatus|oscarMDS/AddReportComment|oscarMDS/RunMacro|lab/CA/ALL/PrintPDF)",
                        "POST", List.of("comment")),
                Arguments.of("1145", "/carlos/oscarMDS/FileLabsOnBehalf", "POST", List.of("comment")),
                Arguments.of("1121", "/carlos/lab/CA/ALL/UnlinkDemographic", "POST", List.of("reason")),
                Arguments.of("1122", "/carlos/hospitalReportManager/Modify", "POST", List.of("comment", "description")),
                Arguments.of("1123", "/carlos/messenger/CreateMessage", "POST", List.of("message", "subject")),
                Arguments.of("1124", "/carlos/email/emailSendAction", "POST",
                        List.of("bodyEmail", "internalComment", "subjectEmail", "encryptedMessage", "emailPDFPasswordClue")),
                Arguments.of("1125", "/carlos/appointment/AddRecord", "POST", List.of("reason", "notes", "location", "resources")),
                Arguments.of("1126", "/carlos/appointment/UpdateRecord", "POST", List.of("reason", "notes", "location", "resources")),
                Arguments.of("1127", "/carlos/appointment/CutRecord", "POST", List.of("reason", "notes", "location", "resources")),
                Arguments.of("1128", "/carlos/appointment/appointmentcopyrecord", "POST", List.of("reason", "notes", "location", "resources")),
                Arguments.of("1129", "/carlos/appointment/DeleteRecord", "POST", List.of("reason", "notes", "location", "resources")),
                Arguments.of("1130", "/carlos/appointment/appointmentgrouprecords", "POST", List.of("reason", "notes", "location", "resources")),
                Arguments.of("1131", "/carlos/demographic/DemographicUpdate", "POST",
                        List.of("alert", "notes", "phoneComment", "waiting_list_note")),
                Arguments.of("1132", "/carlos/demographic/DemographicAddRecord", "POST",
                        List.of("phoneComment", "cust3", "content", "waiting_list_note")),
                Arguments.of("1133", "/carlos/demographic/AddRelation", "POST", List.of("notes")),
                Arguments.of("1134", "/carlos/billing/CA/ON/(?:BillingONSave|BillingONSaveAddAnother|BillingONSavePrint"
                        + "|BillingONSettlePrint|billingView)", "POST",
                        List.of("comment", "billto", "remitto", "payee")),
                Arguments.of("1135", "/carlos/billing/CA/ON/(?:UpdateBillingONCorrection|UpdateBillingONCorrectionCorrectAnother)",
                        "POST", List.of("comment", "billTo")),
                Arguments.of("1136", "/carlos/billing/CA/ON/ViewBillingONDisplay", "POST", List.of("comment")),
                Arguments.of("1137", "/carlos/billing/CA/BC/reprocessBill", "POST", List.of("notes", "messageNotes")),
                Arguments.of("1138", "/carlos/fax/faxAction", "POST", List.of("comments")),
                // The one GET: the chart launchers' link carries a page-generated reason (the
                // appointment reason, a fixed label, or empty) in the query string. No launcher
                // puts typed text on it: the patient page's old custom-reason function had no
                // markup left to invoke it and was removed.
                Arguments.of("1140", "/carlos/encounter/IncomingEncounter", "GET", List.of("reason")),
                // The other GET: the tickler list's DataTables search term rides the query string.
                Arguments.of("1141", "/carlos/tickler/ListTicklers", "GET", List.of("search[value]")),
                // Back to POST: the provider encounter-note template body, note prose by construction.
                Arguments.of("1142", "/carlos/admin/ProviderTemplate", "POST", List.of("value")),
                // The DHDR consent override reason (#3983).
                Arguments.of("1187", "/carlos/dhdr/consentDecision", "POST", List.of("reason")),
                // OntarioMD OLIS v4.4 consent override reason: Refuse, then Continue over FHIR and over HL7.
                Arguments.of("1188", "/carlos/olis/consentDecision", "POST", List.of("reason")),
                Arguments.of("1184", "/carlos/olis/consentContext", "POST", List.of("reason")),
                Arguments.of("1185", "/carlos/olis/query", "POST", List.of("consentReason")),
                // The message box of the eReferral page.
                Arguments.of("1186", "/carlos/ereferral/sendMessage", "POST", List.of("messageText")),
                Arguments.of("1143", "/carlos/(?:casemgmt/ViewForward|encounter/chartspace)", "GET", List.of("reason")),
                Arguments.of("1144", "/carlos/CaseManagementEntry", "GET", List.of("reason")),
                // The chart page asks for its notes with the parameters it was opened with.
                Arguments.of("1189", "/carlos/CaseManagementEntry", "POST", List.of("reason")),
                // 2026.08.0 second-pass sweep: the clinical pages, then (1169 on) the
                // preference and administration pages.
                Arguments.of("1148", "/carlos/(?:form/createcustomedpdf|carlosrx/createcustomedpdf)", "POST", List.of("rx", "rx_no_newlines", "additNotes")),
                Arguments.of("1149", "/carlos/(?:rx/WriteToEncounter|carlosrx/WriteToEncounter)", "POST", List.of("body")),
                Arguments.of("1150", "/carlos/Scratch", "POST", List.of("scratchpad")),
                Arguments.of("1151", "/carlos/documentManager/addEditDocument", "POST",
                        List.of("docDesc", "docSubClass", "source", "sourceFacility")),
                Arguments.of("1152", "/carlos/documentManager/addEditHtml", "POST",
                        List.of("docDesc", "docSubClass", "source", "sourceFacility")),
                Arguments.of("1153", "/carlos/documentManager/addLink", "POST",
                        List.of("docDesc", "docSubClass", "html")),
                Arguments.of("1154", "/carlos/demographic/DemographicSearchChoosePatient", "POST",
                        List.of("reason", "notes", "location", "resources", "ticklerMessage")),
                Arguments.of("1155", "/carlos/appointment/addappointment", "POST",
                        List.of("reason", "notes", "location", "resources")),
                Arguments.of("1156", "/carlos/appointment/appointmentrepeatbooking", "POST",
                        List.of("reason", "notes", "location", "resources")),
                Arguments.of("1157", "/carlos/appointment/appointmenteditrepeatbooking", "POST",
                        List.of("reason", "notes", "location", "resources")),
                Arguments.of("1158", "/carlos/demographic/ViewDemographicAddARecordHtm", "POST",
                        List.of("reason", "notes", "location", "resources")),
                Arguments.of("1159", "/carlos/tickler/ViewAddTickler", "POST", List.of("ticklerMessage")),
                Arguments.of("1160", "/carlos/(?:lab/CA/ALL/createLabLabel|oscarMDS/UpdateStatus|oscarMDS/AddReportComment|"
                        + "oscarMDS/RunMacro|lab/CA/ALL/PrintPDF)", "POST", List.of("label")),
                Arguments.of("1161", "/carlos/encounter/oscarConsultationRequest/(?:ConsultationFormFaxQueue|ConsultationFormFaxCancel)",
                        "POST", List.of("comments")),
                Arguments.of("1162", "/carlos/demographic/Contact", "POST", List.of("contact.note", "pcontact.note")),
                Arguments.of("1163", "/carlos/billing/CA/BC/UpdateBilling", "POST", List.of("messageNotes")),
                Arguments.of("1164", "/carlos/billing/CA/BC/formwcb", "POST",
                        List.of("w_problem", "w_diagnosis", "w_clinicinfo", "w_capreason")),
                Arguments.of("1165", "/carlos/billing/CA/BC/billingTeleplanCorrectionWCB", "POST",
                        List.of("w_problem", "w_diagnosis", "w_clinicinfo", "w_capreason")),
                Arguments.of("1166", "/carlos/billing/CA/BC/CreateBilling", "POST", List.of("notes", "messageNotes")),
                Arguments.of("1167", "/carlos/Episode", "POST", List.of("episode.description")),
                Arguments.of("1168", "/carlos/eform/addEForm", "POST", List.of("subject", "carlos-eform-prose")),
                Arguments.of("1169", "/carlos/setProviderStaleDate", "POST", List.of("labRecallMsgSubject.value")),
                Arguments.of("1170", "/carlos/EnterSignature", "POST", List.of("signature")),
                Arguments.of("1171", "/carlos/appointment/appointmentTypeAction", "POST", List.of("reason", "notes")),
                Arguments.of("1172", "/carlos/admin/BillingSettings", "POST", List.of("invoice_custom_clinic_info")),
                Arguments.of("1173", "/carlos/admin/ManageClinic", "POST", List.of("clinic.clinicAddress")),
                // The template page saves through the template endpoint, not its own route.
                Arguments.of("1174", "/carlos/DocumentDescriptionTemplate", "POST", List.of("description")),
                Arguments.of("1175", "/carlos/eform/uploadHtml", "POST", List.of("formSubject")),
                Arguments.of("1176", "/carlos/admin/AdminSaveMyGroup", "POST", List.of("mygroup_no")),
                Arguments.of("1177", "/carlos/schedule/HolidaySetting", "POST", List.of("holiday_name")),
                Arguments.of("1178", "/carlos/admin/ProviderUpdate", "POST", List.of("address")),
                Arguments.of("1179", "/carlos/schedule/TemplateCodeSetting", "POST", List.of("description")),
                Arguments.of("1180", "/carlos/schedule/EditTemplate", "POST", List.of("summary")),
                Arguments.of("1181", "/carlos/billing/CA/ON/(?:AddEditServiceCodeSearch|AddEditServiceCodeEntry"
                        + "|AddEditServiceCodeSave|AddEditServiceCodeAdd)", "POST", List.of("description")),
                // Save posts the Active and Inactive lists, each line as "text:" + the line.
                Arguments.of("1182", "/carlos/tickler/EditTicklerTextSuggest", "POST",
                        List.of("newTextSuggest", "activeText", "inactiveText")),
                // The provider template's name, on every operation that posts it (keyed like 1142).
                Arguments.of("1183", "/carlos/admin/ProviderTemplate", "POST", List.of("name")));
    }

    /** Routes whose prose rides a GET query string; everything else must chain to POST. */
    private static final List<String> GET_ROUTES = List.of(
            "/carlos/encounter/IncomingEncounter", "/carlos/tickler/ListTicklers",
            "/carlos/(?:casemgmt/ViewForward|encounter/chartspace)", "/carlos/CaseManagementEntry");

    @ParameterizedTest(name = "rule {0}: {2} {1}")
    @MethodSource("exemptedProseRoutes")
    @DisplayName("each prose route should exempt exactly its free-text arguments from the content-attack tags")
    void shouldExemptProseArguments_forRoute(String ruleId, String route, String method, List<String> arguments)
            throws IOException {
        String rule = readExclusionRule(ruleId);

        assertThat(rule)
                .as("rule %s is anchored on its own route and chained to %s", ruleId, method)
                .contains("SecRule REQUEST_URI \"@rx ^" + route + "(?:[;?]|$)\"")
                .contains("SecRule REQUEST_METHOD \"@streq " + method + "\"")
                // Per-argument only: nothing here may drop a signature request-wide.
                .doesNotContain("ctl:ruleRemoveById=")
                .doesNotContain("ctl:ruleRemoveByTag=");

        for (String argument : arguments) {
            for (String tag : CONTENT_ATTACK_TAGS) {
                assertThat(rule)
                        .as("rule %s exempts %s from %s", ruleId, argument, tag)
                        // A delimiter after the name, so "note" cannot be satisfied by "notes".
                        .containsPattern(Pattern.quote("ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:" + argument)
                                + "(?:,|\"|\\\\)");
            }
        }

        // No argument beyond the table and no tag beyond the six: every ctl target in the
        // rule must be one of the listed names, and each listed name must carry exactly the
        // content-attack set — an extra family (attack-xss, say) on a listed argument fails
        // just as a name slipped in without a row does.
        Map<String, Set<String>> tagsByArgument = new HashMap<>();
        Stream.of(rule.split("\n"))
                .map(String::trim)
                .filter(line -> line.startsWith("ctl:"))
                // A password is no prose: no rule reads it at all (CredentialFormWafExclusionRegressionTest).
                .filter(line -> !line.startsWith("ctl:ruleRemoveTargetByTag=OWASP_CRS;ARGS:emailPDFPassword\""))
                .forEach(line -> {
                    // A target is one literal argument name (the hand-written rules also carry the
                    // bracketed search[value]); the class is exact, so the match cannot backtrack.
                    Matcher pair = Pattern.compile("^ctl:ruleRemoveTargetByTag=([^;]+);ARGS:([A-Za-z0-9_.\\-\\[\\]]+)[,\"\\\\]*$").matcher(line);
                    assertThat(pair.matches()).as("rule %s: unexpected ctl line %s", ruleId, line).isTrue();
                    assertThat(arguments)
                            .as("rule %s names an argument that is not in the table: %s", ruleId, pair.group(2))
                            .contains(pair.group(2));
                    tagsByArgument.computeIfAbsent(pair.group(2), key -> new HashSet<>()).add(pair.group(1));
                });
        for (String argument : arguments) {
            assertThat(tagsByArgument.get(argument))
                    .as("rule %s removes exactly the six prose families from %s", ruleId, argument)
                    .containsExactlyInAnyOrder(CONTENT_ATTACK_TAGS);
        }
    }

    @Test
    @DisplayName("the survey block and the per-row patterns should leave the XSS family inspected")
    void shouldKeepXssInspected_forSurveyAndPerRowFields() throws IOException {
        String before = read();
        String survey = before.substring(before.indexOf("Clinician free text on the rest of the application"));
        String after = Files.readString(AFTER_CRS_EXCLUSIONS, StandardCharsets.UTF_8);
        assertThat(survey).doesNotContain("attack-xss;ARGS:");
        assertThat(after).doesNotContain("\"attack-xss\"           \"!ARGS:/");
    }

    @Test
    @DisplayName("the survey block should carry no rules beyond the table")
    void shouldMatchTable_forSurveyRuleIds() throws IOException {
        String exclusions = read();
        long rulesInFile = Stream.of(exclusions.split("\n"))
                // Route-only rules are phase 1; a rule keyed on a body argument as well (1142 and
                // 1183 on dboperation) is phase 2, like the form_class rules in the generated file.
                .filter(line -> line.matches("\\s*\"id:11\\d\\d,phase:[12],pass,nolog,chain\""))
                .count();
        long rulesInTable = exemptedProseRoutes().count();

        assertThat(rulesInFile)
                .as("every id:11xx rule in the file has a row in this test's table")
                .isEqualTo(rulesInTable);
    }

    @Test
    @DisplayName("the provider template rules should apply only to a unique operation that posts the argument")
    void shouldChainOnTemplateOperation_forProviderTemplateRules() throws IOException {
        // ProviderTemplateController stores ARGS:value on one branch, dboperation=Save (posted as " Save "
        // and trimmed). Delete is the Save form's other button and posts the same body, which it
        // ignores; the Edit form posts no body, so the body stays inspected on Edit. The name is
        // posted by Save, Edit and Delete alike. Cardinality 1 and \A...\z with horizontal
        // whitespace only, so duplicate or multiline dboperation values cannot widen either rule.
        assertOperationKeyedRule("1142", "\\A[ \\t]*(?:[Ss][Aa][Vv][Ee]|[Dd][Ee][Ll][Ee][Tt][Ee])[ \\t]*\\z");
        assertOperationKeyedRule("1183",
                "\\A[ \\t]*(?:[Ss][Aa][Vv][Ee]|[Ee][Dd][Ii][Tt]|[Dd][Ee][Ll][Ee][Tt][Ee])[ \\t]*\\z");
        // Every other survey rule stays route-and-method only: no other body-argument key.
        String exclusions = read();
        String survey = exclusions.substring(exclusions.indexOf("Clinician free text on the rest of the application"));
        assertThat(survey.split("SecRule &ARGS:dboperation", -1)).as("two operation-keyed rules in the survey block").hasSize(3);
    }

    private void assertOperationKeyedRule(String ruleId, String operationPattern) throws IOException {
        String rule = readExclusionRule(ruleId);
        assertThat(rule)
                .contains("\"id:" + ruleId + ",phase:2,pass,nolog,chain\"")
                .contains("SecRule &ARGS:dboperation \"@eq 1\" \"t:none,chain\"")
                .contains("SecRule ARGS:/\\A(?-i:dboperation)\\z/ \"@rx " + operationPattern + "\"");
        int cardinalityClause = rule.indexOf("SecRule &ARGS:dboperation");
        int operationClause = rule.indexOf("SecRule ARGS:/\\A(?-i:dboperation)\\z/");
        int firstRemoval = rule.indexOf("ctl:ruleRemoveTargetByTag");
        assertThat(cardinalityClause).as("rule %s: the cardinality check precedes the operation match", ruleId)
                .isLessThan(operationClause);
        assertThat(operationClause).as("rule %s: the operation match precedes every target removal", ruleId)
                .isLessThan(firstRemoval);
    }

    @Test
    @DisplayName("pregnancy and formExists conditional exclusions should enforce cardinality, case-sensitive selectors, and complete-value anchors")
    void shouldEnforceCardinalityAndWholeValueAnchors_forConditionalExclusions() throws IOException {
        String pregnancyRule = readExclusionRule("1098");
        assertThat(pregnancyRule)
                .contains("SecRule &ARGS:method \"@eq 1\" \"t:none,chain\"")
                .contains("SecRule ARGS:/\\A(?-i:method)\\z/ \"@rx \\A(?:create|complete)\\z\"");
        assertThat(pregnancyRule.indexOf("SecRule &ARGS:method"))
                .isLessThan(pregnancyRule.indexOf("SecRule ARGS:/\\A(?-i:method)\\z/"));

        String demographicRule = readExclusionRule("1096");
        assertThat(demographicRule)
                .contains("SecRule &ARGS:demographicNo \"@eq 1\" \"t:none,chain\"")
                .contains("SecRule ARGS:/\\A(?-i:demographicNo)\\z/ \"@streq 2147483647\"");
        assertThat(demographicRule.indexOf("SecRule &ARGS:demographicNo"))
                .isLessThan(demographicRule.indexOf("SecRule ARGS:/\\A(?-i:demographicNo)\\z/"));

        String appointmentRule = readExclusionRule("1097");
        assertThat(appointmentRule)
                .contains("SecRule &ARGS:appointmentNo \"@eq 1\" \"t:none,chain\"")
                .contains("SecRule ARGS:/\\A(?-i:appointmentNo)\\z/ \"@streq 2147483647\"");
        assertThat(appointmentRule.indexOf("SecRule &ARGS:appointmentNo"))
                .isLessThan(appointmentRule.indexOf("SecRule ARGS:/\\A(?-i:appointmentNo)\\z/"));

        String labMacroRule = readExclusionRule("1087");
        assertThat(labMacroRule)
                .contains("SecRule REQUEST_URI \"@rx ^/carlos/setProviderStaleDate(?:[;?]|$)\"")
                .contains("\"id:1087,phase:2,pass,nolog,t:none,chain\"")
                .contains("SecRule REQUEST_METHOD \"@streq POST\" \"t:none,chain\"")
                .contains("SecRule &ARGS:method \"@eq 1\" \"t:none,chain\"")
                .contains("SecRule ARGS:/\\A(?-i:method)\\z/ \"@streq saveLabMacroPrefs\"")
                .doesNotContain("attack-xss;ARGS:labMacroJSON.value");
        assertThat(labMacroRule.indexOf("SecRule &ARGS:method"))
                .isLessThan(labMacroRule.indexOf("SecRule ARGS:/\\A(?-i:method)\\z/"));
        for (String tag : CONTENT_ATTACK_TAGS) {
            assertThat(labMacroRule).contains("ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:labMacroJSON.value");
        }
    }

    @Test
    @DisplayName("addEditHtml HTML body exclusion and Scratch/measurements Phase 3 953120 exclusions should stay narrowly scoped")
    void shouldScopeExclusions_forAddEditHtmlAndPhase3Json() throws IOException {
        String htmlRule = readExclusionRule("1086");
        assertThat(htmlRule)
                .contains("SecRule REQUEST_URI \"@rx ^/carlos/documentManager/addEditHtml(?:[;?]|$)\"")
                .contains("\"id:1086,phase:1,pass,nolog,chain\"")
                .contains("SecRule REQUEST_METHOD \"@streq POST\"")
                .contains("ctl:ruleRemoveTargetByTag=attack-xss;ARGS:html")
                .doesNotContain("ctl:ruleRemoveById=", "ctl:ruleRemoveByTag=");
        for (String tag : CONTENT_ATTACK_TAGS) {
            assertThat(htmlRule).contains("ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:html");
        }

        String pdfPagesRule = readExclusionRule("1079");
        assertThat(pdfPagesRule)
                .contains("SecRule REQUEST_URI \"@rx ^/carlos/ws/(?:rs|services)/eform/(?:[0-9]+/)?pdf-pages(?:[;?]|$)\"")
                .contains("\"id:1079,phase:1,pass,nolog,chain\"")
                .contains("SecRule REQUEST_METHOD \"@rx ^(?:POST|PUT)$\"")
                .doesNotContain("ctl:ruleRemoveById=", "ctl:ruleRemoveByTag=")
                .doesNotContain("attack-rfi;ARGS:json.formHtml")
                .doesNotContain("attack-lfi;ARGS:json.pdfPages.pngs")
                .doesNotContain("attack-rfi;ARGS:json.pdfPages.pngs")
                .doesNotContain("attack-injection-php;ARGS:json.pdfPages.pngs")
                .doesNotContain("attack-protocol;ARGS:json.pdfPages.pngs");
        for (String tag : List.of("attack-sqli", "attack-xss", "attack-rce", "attack-injection-php",
                "attack-protocol", "attack-lfi")) {
            assertThat(pdfPagesRule).contains("ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:json.formHtml");
        }
        for (String tag : List.of("attack-sqli", "attack-xss", "attack-rce")) {
            assertThat(pdfPagesRule).contains("ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:json.pdfPages.pngs");
        }

        for (String[] spec : new String[][] {
                {"1077", "^/carlos/Scratch(?:[;?]|$)", "POST"},
                {"1078", "^/carlos/ws/rs/measurements/[0-9]+(?:[;?]|$)", "POST"}
        }) {
            String rule = readExclusionRule(spec[0]);
            assertThat(rule)
                    .contains("SecRule REQUEST_URI \"@rx " + spec[1] + "\"")
                    .contains("\"id:" + spec[0] + ",phase:3,pass,nolog,t:none,chain\"")
                    .contains("SecRule REQUEST_METHOD \"@streq " + spec[2] + "\" \"t:none,chain\"")
                    .contains("SecRule RESPONSE_STATUS \"@streq 200\" \"t:none,chain\"")
                    .contains("SecRule RESPONSE_HEADERS:Content-Type \"@rx ^application/json(?:[ \\t]*;|[ \\t]*$)\"")
                    .contains("ctl:ruleRemoveTargetById=953120;RESPONSE_BODY");
        }
    }

    @Test
    @DisplayName("only the query-string routes and encounter redirect hops should be exempted on GET")
    void shouldChainToPost_forEveryRouteButTheQueryStringOnes() throws IOException {
        String exclusions = read();
        int getRules = 0;
        for (String block : exclusions.split("\n\n")) {
            if (block.contains("id:11") && block.contains("\"@streq GET\"")) {
                getRules++;
                assertThat(GET_ROUTES)
                        .as("a GET-chained survey rule names one of the query-string routes: %s", block)
                        .anySatisfy(route -> assertThat(block).contains(route));
            }
        }
        assertThat(getRules).as("exactly the query-string survey rules are chained to GET").isEqualTo(GET_ROUTES.size());
    }

    @Test
    @DisplayName("rule 1099 should drop 921110 from the raw body on POST to exactly the prose routes")
    void shouldDropBodySmugglingCheck_forExactlyThePostProseRoutes() throws IOException {
        // 921110 reads a method word, one token and a line break as a smuggled request line, on
        // the raw body as well as on each argument, so "day 3 post op" or "Order head CT" at the
        // end of a line refuses a note whose argument is excluded. Rule 1099 removes it from
        // REQUEST_BODY only (never from ARGS), on POST only, on the routes that carry prose: the
        // chart note (1010), the eForm save (1030) and the growth-graph print that posts the same
        // form, the pregnancy form (1098), every POST survey
        // row, every generated encounter-form route and the per-row prose routes. A new prose
        // route that is not added here keeps the refusal, so the two lists must move together.
        String rule = readExclusionRule("1099");
        assertThat(rule)
                .contains("\"id:1099,phase:1,pass,nolog,chain\"")
                .contains("SecRule REQUEST_METHOD \"@streq POST\"");
        List<String> controls = Stream.of(rule.split("\n"))
                .map(String::trim)
                .filter(line -> line.startsWith("ctl:"))
                .toList();
        assertThat(controls)
                .as("1099 removes one rule from one target and nothing else")
                .containsExactly("ctl:ruleRemoveTargetById=921110;REQUEST_BODY\"");

        Matcher uri = Pattern.compile("SecRule REQUEST_URI \"@rx \\^/carlos/\\(\\?:([^()\"]+)\\)\\(\\?:\\[;\\?\\]\\|\\$\\)\"")
                .matcher(rule);
        assertThat(uri.find()).as("1099 is anchored on /carlos/ and a whole route: %s", rule).isTrue();
        // A route with a dot (the OSCAR 19 ".do" alias) must escape it, or the dot matches any character.
        String listed = uri.group(1);
        assertThat(listed).as("1099 escapes every dot it matches").doesNotContainPattern("[^\\\\]\\.");
        List<String> routeList = Stream.of(listed.split("\\|"))
                .map(route -> route.replace("\\.", "."))
                .toList();
        Set<String> routes = new HashSet<>(routeList);
        assertThat(routes).as("1099 lists each route once").hasSameSizeAs(routeList);

        Set<String> expected = new HashSet<>();
        expected.add("CaseManagementEntry");
        expected.add("eform/addEForm");
        // The Rourke Baby Record 2014 eForm posts the same form to the growth-graph print as to the save.
        expected.add("eform/efmPrintPDF");
        expected.add("eform/efmPrintPDF.do");
        expected.add("Pregnancy");
        exemptedProseRoutes()
                .map(Arguments::get)
                .filter(row -> "POST".equals(row[2]))
                .forEach(row -> expected.addAll(expandRoute((String) row[1])));
        Matcher formRoutes = Pattern.compile("SecRule REQUEST_URI \"@rx \\^/carlos/([A-Za-z0-9/]+)\\(\\?:\\[;\\?\\]\\|\\$\\)\"")
                .matcher(Files.readString(FORM_PROSE_EXCLUSIONS, StandardCharsets.UTF_8));
        int formRules = 0;
        while (formRoutes.find()) {
            expected.add(formRoutes.group(1));
            formRules++;
        }
        assertThat(formRules).as("the generated encounter-form rules were read").isPositive();
        expected.addAll(PER_ROW_PROSE_ROUTES);
        assertThat(routes).as("1099 covers exactly the POST prose routes").isEqualTo(expected);

        // No other rule may drop 921110 from the body, and no rule may drop it from ARGS.
        String exclusions = read();
        Matcher bodyRemovals = Pattern.compile("ctl:ruleRemoveTargetById=921110;REQUEST_BODY").matcher(exclusions);
        Set<String> owners = new HashSet<>();
        while (bodyRemovals.find()) {
            Matcher id = Pattern.compile("\"id:(\\d+),").matcher(exclusions.substring(0, bodyRemovals.start()));
            String owner = null;
            while (id.find()) {
                owner = id.group(1);
            }
            owners.add(owner);
        }
        assertThat(owners).isEqualTo(BODY_SMUGGLING_EXCLUSION_IDS);
        assertThat(exclusions)
                .doesNotContain("ctl:ruleRemoveById=921110")
                .doesNotContain("ctl:ruleRemoveTargetById=921110;ARGS");
    }

    /** Expands a table route such as {@code /carlos/rx/(?:a|b)} into its literal routes. */
    private static List<String> expandRoute(String route) {
        String path = route.substring("/carlos/".length());
        Matcher alternation = Pattern.compile("^([^()]*)\\(\\?:([^()]+)\\)$").matcher(path);
        if (!alternation.matches()) {
            return List.of(path);
        }
        return Stream.of(alternation.group(2).split("\\|")).map(tail -> alternation.group(1) + tail).toList();
    }

    @Test
    @DisplayName("encounter reason should only be exempted on the unique setup operation")
    void shouldLimitEncounterReason_toUniqueSetupOperation() throws IOException {
        String rule = readExclusionRule("1144");
        assertThat(rule)
                .contains("SecRule &ARGS:method \"@eq 1\" \"t:none,chain\"")
                .contains("SecRule ARGS:method \"@streq setUpMainEncounter\"");
        assertThat(rule.indexOf("SecRule ARGS:method"))
                .isLessThan(rule.indexOf("ctl:ruleRemoveTargetByTag"));
    }

    @Test
    @DisplayName("clinical GET traversal targets should preserve raw and once-decoded path inspection")
    void shouldPreserveInitialUriDecode_forClinicalGetTraversalInspection() throws IOException {
        // Source contract only. Nested path encodings and encoded '?' are also
        // sent through real nginx/libmodsecurity/CRS by check-clinical-policy.py.
        String rawRule = readExclusionRule("1071");
        assertThat(rawRule)
                .contains("SecRule REQUEST_METHOD \"@streq GET\"")
                .contains("SecRule REQUEST_URI_RAW \"@rx ^([^?]+)\"")
                .contains("setvar:'tx.carlos_clinical_raw_path=%{TX.1}'")
                .contains("ctl:ruleRemoveTargetById=930100;REQUEST_URI_RAW")
                .doesNotContain("ctl:ruleRemoveTargetById=930110", "t:urlDecode");

        String source = read();
        String decodedRule = Stream.of(source.split("\n\n"))
                .filter(block -> block.contains("id:1074,"))
                .findFirst().orElseThrow();
        assertThat(source.indexOf("id:1074,")).isGreaterThan(source.indexOf("id:1071,"));
        assertThat(decodedRule)
                .contains("SecRule &TX:carlos_clinical_raw_path \"@eq 1\"")
                .contains("id:1074,phase:1,pass,nolog,t:none,chain")
                .contains("SecRule TX:carlos_clinical_raw_path \"@rx (?s)^(.+)\\z\"")
                .contains("t:none,t:urlDecode,capture,")
                .contains("setvar:'tx.carlos_clinical_decoded_path=%{TX.1}'")
                .contains("ctl:ruleRemoveTargetById=930110;REQUEST_URI");
        assertThat(decodedRule.indexOf("setvar:'tx.carlos_clinical_decoded_path"))
                .isLessThan(decodedRule.indexOf("ctl:ruleRemoveTargetById=930110"));

        List<String> targetUpdates = Files.readAllLines(AFTER_CRS_EXCLUSIONS, StandardCharsets.UTF_8).stream()
                .filter(line -> line.startsWith("SecRuleUpdateTargetById ")).toList();
        assertThat(targetUpdates).containsExactly(
                "SecRuleUpdateTargetById 930100 \"TX:carlos_clinical_raw_path\"",
                "SecRuleUpdateTargetById 930110 \"TX:carlos_clinical_decoded_path\"");
    }

    /** The DHDR (#3983) and OntarioMD OLIS v4.4 reply rules: id, route, method and the reply's MIME type. */
    static Stream<Arguments> dhdrReplyRules() {
        return Stream.of(
                Arguments.of("1300", "/carlos/dhdr/search", "POST", "application/json"),
                Arguments.of("1301", "/carlos/dhdr/consentDecision", "POST", "application/json"),
                Arguments.of("1302", "/carlos/dhdr/consentContext", "POST", "application/json"),
                Arguments.of("1303", "/carlos/dhdr/viewletOutcome", "POST", "application/json"),
                Arguments.of("1081", "/carlos/admin/dhdr/transactionLog", "GET", "text/html"),
                Arguments.of("1082", "/carlos/admin/dhdr/consentReport", "GET", "text/html"),
                Arguments.of("1083", "/carlos/admin/dhdr/consentReport", "POST", "text/html"),
                Arguments.of("1304", "/carlos/olis/query", "POST", "application/json"),
                Arguments.of("1305", "/carlos/olis/consentDecision", "POST", "application/json"),
                Arguments.of("1306", "/carlos/olis/consentContext", "POST", "application/json"),
                Arguments.of("1307", "/carlos/olis/viewletOutcome", "POST", "application/json"),
                Arguments.of("1308", "/carlos/admin/olis/transactionLog", "GET", "text/html"),
                Arguments.of("1309", "/carlos/admin/olis/consentReport", "GET", "text/html"),
                Arguments.of("1310", "/carlos/admin/olis/consentReport", "POST", "text/html"));
    }

    /** The Java, SQL and web-server error-text detectors, and nothing else. */
    private static final List<String> DHDR_REPLY_REMOVALS = List.of(
            "ctl:ruleRemoveTargetById=951100;RESPONSE_BODY",
            "ctl:ruleRemoveTargetById=952100;RESPONSE_BODY",
            "ctl:ruleRemoveTargetById=952110;RESPONSE_BODY",
            "ctl:ruleRemoveTargetById=954100;RESPONSE_BODY",
            "ctl:ruleRemoveTargetById=954110;RESPONSE_BODY",
            "ctl:ruleRemoveTargetById=954120;RESPONSE_BODY",
            "ctl:ruleRemoveById=954130");

    @ParameterizedTest(name = "rule {0}: {2} {1}")
    @MethodSource("dhdrReplyRules")
    @DisplayName("each DHDR reply rule should lift only the error-text detectors, on its own route's 200 reply")
    void shouldLiftOnlyErrorTextDetectors_forDhdrReply(String ruleId, String route, String method, String mime)
            throws IOException {
        String rule = readExclusionRule(ruleId);

        assertThat(rule)
                .contains("SecRule REQUEST_URI \"@rx ^" + route + "(?:[;?]|$)\"")
                .contains("\"id:" + ruleId + ",phase:3,pass,nolog,t:none,chain\"")
                .contains("SecRule REQUEST_METHOD \"@streq " + method + "\" \"t:none,chain\"")
                .contains("SecRule RESPONSE_STATUS \"@streq 200\" \"t:none,chain\"")
                .contains("SecRule RESPONSE_HEADERS:Content-Type \"@rx ^" + mime + "(?:[ \\t]*;|[ \\t]*$)\"")
                .doesNotContain("ruleRemoveByTag", "ARGS", "953");
        List<String> removals = Stream.of(rule.split("\n"))
                .map(String::trim)
                .filter(line -> line.startsWith("ctl:"))
                .map(line -> line.replaceAll("[,\"\\\\]+$", ""))
                .toList();
        assertThat(removals).as("rule %s removes exactly the error-text detectors", ruleId)
                .containsExactlyElementsOf(DHDR_REPLY_REMOVALS);
        assertThat(rule.indexOf("RESPONSE_HEADERS:Content-Type"))
                .as("rule %s checks the status and MIME type before removing anything", ruleId)
                .isLessThan(rule.indexOf("ctl:"))
                .isGreaterThan(rule.indexOf("RESPONSE_STATUS"));
    }

    @Test
    @DisplayName("only the DHDR reply rules should lift the Java, SQL and web-server detectors")
    void shouldConfineErrorTextRemovals_toDhdrReplyRules() throws IOException {
        String exclusions = read();
        long removals = Stream.of(exclusions.split("\n"))
                .map(String::trim)
                .filter(line -> line.matches("ctl:ruleRemove(?:Target)?ById=95[124]\\d{3}.*"))
                .count();

        assertThat(removals).isEqualTo(dhdrReplyRules().count() * DHDR_REPLY_REMOVALS.size());
    }

    /**
     * Returns the whole chained SecRule carrying {@code id:<ruleId>}, from its
     * {@code SecRule REQUEST_URI} line to the blank line that separates it from the next rule.
     * Bounded on the rule's structure, as {@code CaseManagementCppSaveRegressionTest} does, so
     * reordering or appending a clause cannot truncate the slice into vacuous assertions.
     */
    private String readExclusionRule(String ruleId) throws IOException {
        String exclusions = read();

        int idPosition = exclusions.indexOf("id:" + ruleId + ",");
        assertThat(idPosition).as("exclusion %s is present", ruleId).isGreaterThanOrEqualTo(0);

        int ruleStart = exclusions.lastIndexOf("SecRule REQUEST_URI", idPosition);
        assertThat(ruleStart).as("exclusion %s opens with a REQUEST_URI match", ruleId).isGreaterThanOrEqualTo(0);

        int ruleEnd = exclusions.indexOf("\n\n", idPosition);
        if (ruleEnd < 0) {
            ruleEnd = exclusions.length();
        }
        String rule = exclusions.substring(ruleStart, ruleEnd);
        assertThat(rule).as("exclusion %s slice spans its chained rule", ruleId).contains("SecRule REQUEST_METHOD");
        return rule;
    }

    static Stream<Arguments> legacyLabelExclusions() {
        return Stream.of(Arguments.of("1046", "label", 1, List.of("label", "Label")),
                Arguments.of("1047", "label2", 1, List.of("label2")),
                Arguments.of("1048", "label", 2, List.of("label", "Label")),
                Arguments.of("1049", "patientlabel", 1, List.of("patientlabel")));
    }

    @ParameterizedTest
    @MethodSource("legacyLabelExclusions")
    @DisplayName("legacy label exceptions should require a unique historical value on POST saves")
    void shouldLimitLegacyLabelExclusion_toUniqueHistoricalPostValues(
            String ruleId, String group, int count, List<String> fields) throws IOException {
        String rule = readExclusionRule(ruleId);
        assertThat(rule)
                .contains("SecRule REQUEST_URI \"@rx ^/carlos/eform/addEForm(?:[;?]|$)\"")
                .contains("\"id:" + ruleId + ",phase:2,pass,nolog,chain\"")
                .contains("SecRule REQUEST_METHOD \"@streq POST\" \"t:none,chain\"")
                .contains("SecRule &ARGS:" + group + " \"@eq " + count + "\" \"t:none,chain\"")
                .doesNotContain("ctl:ruleRemoveById=", "ctl:ruleRemoveByTag=", "ctl:ruleRemoveTargetByTag=");
        Matcher target = Pattern.compile("ctl:[^\\\"\\s,]+").matcher(rule);
        assertThat(target.results().map(java.util.regex.MatchResult::group).toList())
                .containsExactlyElementsOf(fields.stream().map(field -> "ctl:ruleRemoveTargetById=933210;ARGS:" + field).toList());

        String selector = count == 2 ? "Label" : fields.size() == 2 ? "[lL]abel" : fields.getFirst();
        String prefix = "SecRule ARGS:/^(?-i:" + selector + ")$/ \"@rx ";
        if (count == 2) {
            for (String field : fields) {
                assertThat(rule).contains("SecRule &ARGS:/^(?-i:" + field + ")$/ \"@eq 1\" \"t:none,chain\"");
            }
            assertThat(rule).contains("SecRule ARGS:/^(?-i:label)$/ \"@rx ")
                    .contains("\"t:none,chain\"\n    SecRule ARGS:/^(?-i:Label)$/");
        }
        int patternStart = rule.indexOf(prefix) + prefix.length();
        assertThat(rule.indexOf(prefix)).isGreaterThanOrEqualTo(0);
        String regex = rule.substring(patternStart, rule.indexOf('"', patternStart));
        // Java already matches Unicode code points; (*UTF) is the equivalent PCRE2 input mode.
        Pattern historical = Pattern.compile(regex.replace("(*UTF)", ""));
        assertThat(historical.matcher("DOE, JANE Tel:705-647-4399(W) 15/06/1985(M) HIN:7999962999CR").matches()).isTrue();
        assertThat(historical.matcher("O'NEILL, JOSÉ\n12 Main St, Toronto, ON N3R 1Q0\nTel:555-555-5555(H)  (W)\n15/06/1985(M) HIN:7999962999CR\n").matches()).isTrue();
        assertThat(historical.matcher("DOE, JANE \\n12 Main St, Toronto, ON \\nTel:555-555-5555(H) 555-555-5555(W) \\n15/06/1985(F) HIN:7999962999CR").matches()).isTrue();
        for (String other : List.of("ordinary label", "$f('id')", "<?php phpinfo(); ?>",
                "DOE, JANE Tel:705-647-4399(W) 15/06/1985(M) HIN:7999962999CR; $f('id')",
                "$f('id') DOE, JANE Tel:705-647-4399(W) 15/06/1985(M) HIN:7999962999CR")) {
            assertThat(historical.matcher(other).matches()).as("nonhistorical value remains inspected").isFalse();
        }
    }

    @Test
    @DisplayName("per-row prose fields should be exempted by anchored regex patterns, and nothing broader")
    void shouldExemptPerRowFields_byAnchoredPatternOnly() throws IOException {
        // A regex target is rejected inside a ctl action but accepted by a config-time
        // SecRuleUpdateTargetByTag, which applies to an argument of that name on ANY route.
        // That is the accepted trade-off for these fields, so what this pins is that
        // the patterns match exactly the page-generated shape (anchored, digits only) and
        // that the file never grows a bare ARGS, an unanchored pattern, or another field
        // without this table changing with it.
        String after = Files.readString(AFTER_CRS_EXCLUSIONS, StandardCharsets.UTF_8).replace("\r\n", "\n");
        Pattern directive = Pattern.compile(
                "^SecRuleUpdateTargetByTag\\s+\"([^\"]+)\"\\s+\"([^\"]+)\"\\s*$", Pattern.MULTILINE);
        Matcher matcher = directive.matcher(after);
        Map<String, Set<String>> tagsByTarget = new HashMap<>();
        while (matcher.find()) {
            tagsByTarget.computeIfAbsent(matcher.group(2), key -> new HashSet<>()).add(matcher.group(1));
        }

        for (String pattern : PER_ROW_PROSE_PATTERNS) {
            String target = "!ARGS:/" + pattern + "/";
            assertThat(pattern).as("pattern %s is anchored at both ends", pattern)
                    .startsWith("^").endsWith("$");
            assertThat(tagsByTarget.get(target))
                    .as("per-row field %s is exempted from exactly the six content-attack tags", pattern)
                    .containsExactlyInAnyOrder(CONTENT_ATTACK_TAGS);
        }
        for (String pattern : NATIVE_FORM_PROSE_PATTERNS) {
            String target = "!ARGS:/" + pattern + "/";
            assertThat(pattern).as("native form pattern %s is case-sensitive and \\z-anchored", pattern)
                    .startsWith("^(?-i:").endsWith("\\z");
            assertThat(tagsByTarget.get(target))
                    .as("native form field %s is exempted from exactly the six content-attack tags", pattern)
                    .containsExactlyInAnyOrder(CONTENT_ATTACK_TAGS);
        }
        for (String pattern : RX_CARD_PROSE_PATTERNS) {
            assertThat(tagsByTarget.get("!ARGS:/" + pattern + "/"))
                    .as("Rx card field %s exempts only its four observed families", pattern)
                    .containsExactlyInAnyOrder(RX_CARD_ATTACK_TAGS);
        }
        assertThat(tagsByTarget.get("!ARGS:'/" + FHIR_MESSAGE_PROSE_PATTERN + "/'"))
                .as("the prose of an eReferral message is exempted from exactly the six content-attack tags")
                .containsExactlyInAnyOrder(CONTENT_ATTACK_TAGS);
        Set<String> allowedTargets = new HashSet<>(AFTER_CRS_INFRASTRUCTURE_TARGETS);
        allowedTargets.add("!ARGS:'/" + FHIR_MESSAGE_PROSE_PATTERN + "/'");
        PER_ROW_PROSE_PATTERNS.forEach(pattern -> allowedTargets.add("!ARGS:/" + pattern + "/"));
        NATIVE_FORM_PROSE_PATTERNS.forEach(pattern -> allowedTargets.add("!ARGS:/" + pattern + "/"));
        RX_CARD_PROSE_PATTERNS.forEach(pattern -> allowedTargets.add("!ARGS:/" + pattern + "/"));
        assertThat(tagsByTarget.keySet())
                .as("exactly the session cookie, per-row fields, native form JSON prose, Rx card fields and eReferral prose")
                .isEqualTo(allowedTargets);
        assertThat(after)
                .doesNotContain("\"!ARGS\"")
                .doesNotContain("!ARGS:/^[^/]*[^$]/\"")
                .doesNotContain("SecRuleRemoveByTag")
                .doesNotContain("SecRuleRemoveById");
    }

    @Test
    @DisplayName("native form JSON patterns should match exact paths only and rule 1410 should suppress clinical audit parts")
    void shouldLimitNativeFormPatterns_andSuppressClinicalAuditParts() throws IOException {
        Pattern setPattern = Pattern.compile(NATIVE_FORM_PROSE_PATTERNS.get(0), Pattern.CASE_INSENSITIVE);
        for (String valid : List.of("json.set.note", "json.set._flag", "json.set.page1.note-2")) {
            assertThat(setPattern.matcher(valid).find()).as("valid set field %s", valid).isTrue();
        }
        for (String invalid : List.of("JSON.set.note", "json.SET.note", "json.set.note\n", "json.set.1bad",
                "json.set.", "json.token", "xjson.set.note")) {
            assertThat(setPattern.matcher(invalid).find()).as("non-matching set field %s", invalid).isFalse();
        }

        Pattern rowsPattern = Pattern.compile(NATIVE_FORM_PROSE_PATTERNS.get(1), Pattern.CASE_INSENSITIVE);
        for (String valid : List.of("json.rows.items.array_0.set.note", "json.rows.items.set.note",
                "json.rows.med_list.array_12.set.med.dose-1")) {
            assertThat(rowsPattern.matcher(valid).find()).as("valid row set field %s", valid).isTrue();
        }
        for (String invalid : List.of("json.rows.items.array_0.key", "json.rows.items.array_0.SET.note",
                "JSON.rows.items.array_0.set.note", "json.rows.items.array_0.set.note\n", "json.rows.items.array_0.set.1bad")) {
            assertThat(rowsPattern.matcher(invalid).find()).as("non-matching row field %s", invalid).isFalse();
        }

        Pattern inputPattern = Pattern.compile(NATIVE_FORM_PROSE_PATTERNS.get(2), Pattern.CASE_INSENSITIVE);
        for (String valid : List.of("json.input.query", "json.input.text_1", "json.input.items.array_0")) {
            assertThat(inputPattern.matcher(valid).find()).as("valid input field %s", valid).isTrue();
        }
        for (String invalid : List.of("JSON.input.query", "json.INPUT.query", "json.input.query\n",
                "json.input.1bad", "json.input._bad", "json.operation")) {
            assertThat(inputPattern.matcher(invalid).find()).as("non-matching input field %s", invalid).isFalse();
        }

        String exclusions = read();
        int idPos = exclusions.indexOf("id:1410,");
        assertThat(idPos).as("rule 1410 is present").isGreaterThanOrEqualTo(0);
        int ruleStart = exclusions.lastIndexOf("SecRule REQUEST_URI", idPos);
        int ruleEnd = exclusions.indexOf("\n\n", idPos);
        String rule1410 = exclusions.substring(ruleStart, ruleEnd < 0 ? exclusions.length() : ruleEnd);
        assertThat(rule1410)
                .contains("SecRule REQUEST_URI \"@rx ^/carlos/form/(?:native|nativeSave|nativeDraft|nativeInvoke|nativeWindow|nativeReport|nativeExport|nativeHistory)(?:[;?]|$)\"")
                .contains("\"id:1410,phase:1,pass,nolog,t:none,\\")
                .contains("ctl:auditLogParts=-ABCEFIH\"")
                .doesNotContain("ruleRemove");
    }

    @Test
    @DisplayName("Rx numeric patterns should reject case variants and trailing newlines even with caseless selectors")
    void shouldLimitRxPatterns_toExactNumericCardNames() {
        List<String> fields = List.of("drugName", "instructions", "rxComment");
        for (int i = 0; i < fields.size(); i++) {
            String field = fields.get(i);
            // libmodsecurity collection selectors default to caseless. Java's
            // inline flag scope and absolute-end anchor let this source contract
            // catch either guard being dropped; live PCRE checks are separate.
            Pattern pattern = Pattern.compile(RX_CARD_PROSE_PATTERNS.get(i), Pattern.CASE_INSENSITIVE);
            for (String name : List.of(field + "_0", field + "_288452")) {
                assertThat(pattern.matcher(name).find()).as("numeric card field %s", name).isTrue();
            }
            for (String name : List.of("comment_1", "comment_288452",
                    field.toUpperCase(java.util.Locale.ROOT) + "_1", field + "_1\n",
                    field + "_1extra", "x" + field + "_1", field + "_", field + "_-1", field + "_１")) {
                assertThat(pattern.matcher(name).find()).as("lookalike field %s stays inspected", name).isFalse();
            }
        }
    }

    @Test
    @DisplayName("the eReferral pattern should name the prose fields of a message's resources and nothing else")
    void shouldLimitFhirPattern_toProseFieldsOfMessageResources() {
        // Caseless like libmodsecurity's selectors, so a dropped (?-i:...) shows here.
        Pattern pattern = Pattern.compile(FHIR_MESSAGE_PROSE_PATTERN, Pattern.CASE_INSENSITIVE);
        String resource = "json.entry.array_12.resource.";
        for (String field : List.of("text.div", "section.array_1.section.array_0.text.div",
                "note.array_0.text", "reasonCode.array_1.text", "orderDetail.array_0.text", "dosage.array_0.text",
                "provision.action.array_0.text", "code.text", "reason.text", "statusReason.text",
                "businessStatus.text", "cancelationReason.text", "comment", "description", "extraDetails",
                "patientInstruction", "reaction.array_0.description", "reaction.array_0.substance.text",
                "reaction.array_0.note.array_0.text", "reaction.array_0.manifestation.array_0.text",
                "evidence.array_0.code.array_0.text", "stage.array_0.summary.text",
                "payload.array_0.contentString", "payload.array_0.contentAttachment.title",
                "content.array_0.attachment.title", "supportingInfo.array_0.display", "extension.array_0.valueMarkdown",
                "extension.array_0.extension.array_2.valueString", "item.array_3.text",
                "item.array_0.answer.array_0.valueString", "item.array_0.answer.array_1.valueCoding.display",
                "item.array_0.item.array_10.answer.array_0.item.array_2.answer.array_0.valueString")) {
            assertThat(pattern.matcher(resource + field).find()).as("prose field %s", field).isTrue();
        }
        for (String name : List.of("json.note.array_0.text", "json.entry.array_0.note.array_0.text",
                "xjson.entry.array_0.resource.comment", "json.entry.array_0.resource.comment\n",
                resource + "COMMENT", resource + "comments", resource + "id", resource + "name.array_0.family",
                resource + "contained.array_0.note.array_0.text", resource + "text.status",
                resource + "extension.array_0.valueString", resource + "valueString",
                resource + "content.array_0.attachment.data", resource + "content.array_0.attachment.url",
                resource + "supportingInfo.array_0.reference", resource + "subject.display",
                resource + "code.coding.array_0.display", resource + "reaction.array_0.severity",
                resource + "section.array_0.title")) {
            assertThat(pattern.matcher(name).find()).as("other name %s stays inspected", name).isFalse();
        }
    }

    @Test
    @DisplayName("growth-form and legacy Rx comment names should not inherit global exclusions")
    void shouldKeepGrowthFormCommentNamesOutsideGlobalExclusions() throws IOException {
        for (String form : List.of("formGrowth0_36.jsp", "formGrowthChart.jsp")) {
            String source = Files.readString(resolveProjectPath(
                    Path.of("src", "main", "webapp", "WEB-INF", "jsp", "form", form)), StandardCharsets.UTF_8);
            assertThat(source).as("actual shared numeric argument on %s", form)
                    .contains("name=\"comment_<%=i%>\"")
                    .contains("/form/formname\" method=\"post\"");
        }
        // Read actual config-time targets rather than only the expected Rx table.
        // Runtime CRS behavior is independently checked by the engine harness.
        Matcher targets = Pattern.compile(
                "^SecRuleUpdateTargetByTag\\s+\"[^\"]+\"\\s+\"!ARGS:([^\"]+)\"", Pattern.MULTILINE)
                .matcher(Files.readString(AFTER_CRS_EXCLUSIONS, StandardCharsets.UTF_8));
        while (targets.find()) {
            // A pattern that holds a "|" is written in single quotes, which are not part of it.
            String target = targets.group(1).replaceAll("^'(.*)'$", "$1");
            // PCRE accepts [[] and []] as literal bracket classes; Java needs
            // escaped brackets. Translate those two existing policy constructs.
            Pattern pattern = target.startsWith("/") && target.endsWith("/")
                    ? Pattern.compile(target.substring(1, target.length() - 1)
                            .replace("[[]", "\\[").replace("[]]", "\\]"), Pattern.CASE_INSENSITIVE)
                    : Pattern.compile("^" + Pattern.quote(target) + "\\z");
            for (String name : List.of("comment_0", "comment_1", "comment_9", "comment_16", "comment_288452")) {
                assertThat(pattern.matcher(name).find())
                        .as("global target %s must not exempt shared/legacy %s", target, name).isFalse();
            }
        }
    }

    private static String read() throws IOException {
        return Files.readString(EXCLUSIONS, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir"))).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate " + relativePath + " from " + System.getProperty("user.dir"));
    }
}
