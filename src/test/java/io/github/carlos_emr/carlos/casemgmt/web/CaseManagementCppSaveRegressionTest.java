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
package io.github.carlos_emr.carlos.casemgmt.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Case management CPP save regressions")
@Tag("unit")
@Tag("casemgmt")
class CaseManagementCppSaveRegressionTest {

    private static final Path CASE_MGMT_VIEW_JS_JSP =
            resolveProjectPath(Path.of("src/main/webapp/js/newCaseManagementView.js.jsp"));
    private static final Path NOTE_ISSUE_LIST_JSP =
            resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/noteIssueList.jsp"));
    private static final Path CASE_MGMT_ENTRY_JSP =
            resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp"));

    /**
     * Every clinician-authored free-text argument the note route accepts: the CPP editor body,
     * the encounter note under the three names it travels as (the serialized form, the draft
     * autosave, and the save-on-switch's {@code noteTxt}), and the editor's six prose
     * extension fields. Not every {@code <input type="text">} qualifies: the editor's date
     * boxes and age-at-onset are text inputs too but hold no prose, and they stay inspected
     * along with the {@code <select>} pickers — see the assertions below.
     */
    private static final String[] CLINICIAN_FREE_TEXT_ARGUMENTS = {
            "value", "caseNote_note", "note", "noteTxt", "problemdescription", "problemstatus",
            "treatment", "exposuredetail", "relationship", "procedure"};
    /** Editor controls that carry no prose and must never appear in exclusion 1010. */
    private static final String[] INSPECTED_EDITOR_CONTROLS = {
            "lifestage", "hidecpp", "startdate", "resolutiondate", "proceduredate", "ageatonset"};
    /**
     * The CRS tag groups that read prose as an attack. {@code attack-rfi} is on this list
     * for the note route, as on Letter (1045), even though formHtml (1050) keeps it: 931100 is anchored on the whole
     * argument and fires on a CPP box or note that IS a pasted IP-address link (an internal
     * PACS URL), measured 403 on the packaged install — see the rule's comment.
     */
    private static final String[] CONTENT_ATTACK_TAGS = {
            "attack-sqli", "attack-xss", "attack-rce",
            "attack-injection-php", "attack-protocol", "attack-lfi", "attack-rfi"};

    @Test
    @DisplayName("CPP saves should refresh Unresolved Issues without relying on a missing form element (#3422)")
    void shouldRefreshUnresolvedIssues_afterCppSave() throws IOException {
        String js = Files.readString(CASE_MGMT_VIEW_JS_JSP, StandardCharsets.UTF_8);

        int callbackStart = js.indexOf("function onIssueUpdate(complete)");
        assertThat(callbackStart).as("CPP issue update callback must exist").isGreaterThan(0);
        int callbackEnd = js.indexOf("    function submitIssue(", callbackStart);
        assertThat(callbackEnd).isGreaterThan(callbackStart);
        String callbackBody = js.substring(callbackStart, callbackEnd);
        assertThat(callbackBody)
                .as("the patient comes from chart state and is encoded as one query component")
                .doesNotContain("$(\"demographicNo\")")
                .contains("if (!demographicNo || !modules.length)")
                .contains("encodeURIComponent(demographicNo)")
                .contains("['unresolvedIssues', 'resolvedIssues']")
                .contains("'displayResolvedIssues' : 'displayIssues'")
                .contains("loadDiv(id, reloadUrl, 0,")
                .doesNotContain("loadDiv('unresolvedIssueslist'");
    }

    @Test
    @DisplayName("Repeated issue fragment updates should not redeclare block-scoped variables (#3422)")
    void shouldScopeFragmentVariables_whenIssueUpdatesRepeat() throws IOException {
        String jsp = Files.readString(NOTE_ISSUE_LIST_JSP, StandardCharsets.UTF_8);

        String noteTextAssignment = "var noteTxt = \"${carlos:forJavaScriptBlock(noteTxt)}\";";
        int noteTextStart = jsp.indexOf(noteTextAssignment);
        assertThat(noteTextStart).as("the AJAX note-text assignment must exist").isGreaterThanOrEqualTo(0);
        int fragmentScriptStart = jsp.lastIndexOf("<script type=\"text/javascript\">", noteTextStart);
        assertThat(fragmentScriptStart).as("the AJAX note text must be inside a script block").isGreaterThanOrEqualTo(0);
        int fragmentScriptEnd = jsp.indexOf("</script>", fragmentScriptStart);
        assertThat(fragmentScriptEnd)
                .as("the AJAX note text must be inside the same script block being tested")
                .isGreaterThan(noteTextStart);
        String fragmentScript = jsp.substring(fragmentScriptStart, fragmentScriptEnd + "</script>".length());

        assertThat(fragmentScript)
                .as("the script containing the AJAX note text may run repeatedly and must isolate all declarations")
                .containsPattern("<script type=\"text/javascript\">\\s*\\(function \\(\\) \\{")
                .containsPattern("\\}\\(\\)\\);\\s*</script>")
                .as("stored clinical text in the fragment must use JavaScript-block encoding")
                .doesNotContain("fn:escapeXml(noteTxt)")
                .contains(noteTextAssignment)
                .contains("${carlos:forJavaScriptBlock(caseManagementEntryForm.caseNote.encounter_type)}");
    }

    @Test
    @DisplayName("Note styling should read the note index from page scope, not the empty scriptlet local (#3422)")
    void shouldReadNoteIndexFromPageScope_forNoteStyling() throws IOException {
        String jsp = Files.readString(NOTE_ISSUE_LIST_JSP, StandardCharsets.UTF_8);

        // The scriptlet declares `String noteIndex = ""` and never reassigns it, while
        // <c:set var="noteIndex"> carries the real index in page scope. Reading the
        // scriptlet local yielded the element id "bgColour", which never resolves, so
        // note colour styling silently no-opped.
        assertThat(jsp)
                .doesNotContain("<%=noteIndex%>")
                .contains("\"bgColour\" + \"${carlos:forJavaScriptBlock(noteIndex)}\"")
                .contains("\"summary\" + \"${carlos:forJavaScriptBlock(noteIndex)}\"");
    }

    @Test
    @DisplayName("Clinician free text on the note route should be exempt from WAF content scoring (#3611)")
    void shouldExemptClinicianFreeText_fromPackagedWafScoring() throws IOException {
        // Verified on a packaged Ubuntu 26.04 install: ordinary clinical prose in the
        // encounter note — a pasted PACS link whose own query string contains "&cmd" —
        // scored CRS 932110 and answered POST /carlos/CaseManagementEntry with 403. That
        // one note text broke four workflows, because the same body travels under four
        // parameter names on this route: ARGS:caseNote_note on the serialized
        // caseManagementEntryForm, ARGS:note on the 5s draft autosave, ARGS:noteTxt on the
        // save that runs when unsaved text is left for another note, and ARGS:value in
        // the CPP editor. The CPP item itself still saved (its own POST carries ARGS:value,
        // already exempt for SQLi/XSS), so the clinician saw only a spurious
        // "403 ... your session has expired" alert on a Social History entry that was in
        // fact on disk. Miss any one name and the workflow only half works.
        String rule = readExclusionRule("1010");

        assertThat(rule)
                .contains("^/carlos/CaseManagementEntry(?:[;?]|$)")
                .contains("@streq POST");
        for (String argument : CLINICIAN_FREE_TEXT_ARGUMENTS) {
            for (String tag : CONTENT_ATTACK_TAGS) {
                assertThat(rule)
                        .as("clinician free text %s is exempt from %s", argument, tag)
                        .contains("ctl:ruleRemoveTargetByTag=" + tag + ";ARGS:" + argument + ",");
            }
        }
        // The editor's two <select> pickers, its three date boxes and age-at-onset carry no
        // prose, so they have nothing to false-positive on and stay fully inspected;
        // exempting one would only hand a forged POST a rule-free parameter to smuggle a
        // payload in.
        for (String control : INSPECTED_EDITOR_CONTROLS) {
            assertThat(rule)
                    .as("non-prose control %s is not exempted", control)
                    .doesNotContain(";ARGS:" + control + ",")
                    .doesNotContain(";ARGS:" + control + "\"");
        }
        assertThat(rule)
                // reloadUrl is an app-generated URL, not prose, and keeps its narrower
                // treatment: the keyword tags plus only rule 932110, never the whole
                // attack-rce family.
                .contains("ctl:ruleRemoveTargetById=932110;ARGS:reloadUrl")
                .doesNotContain("ctl:ruleRemoveTargetByTag=attack-rce;ARGS:reloadUrl")
                // reloadUrl is a relative app path with no scheme, so no RFI rule can fire
                // on a legitimate value; leave the family on it.
                .doesNotContain("ctl:ruleRemoveTargetByTag=attack-rfi;ARGS:reloadUrl")
                // Per-argument only: nothing in this rule may drop a signature request-wide,
                // wherever in the action list such a directive might sit.
                .doesNotContain("ctl:ruleRemoveById=")
                .doesNotContain("ctl:ruleRemoveByTag=");
        // The same for every tag family, by name: a ruleRemoveTargetByTag with the tag but
        // no ";ARGS:<name>" target would switch that whole family off for the request while
        // every per-argument assertion above still passed.
        for (String tag : CONTENT_ATTACK_TAGS) {
            assertThat(rule)
                    .as("tag %s is not removed request-wide", tag)
                    .doesNotContain("ctl:ruleRemoveTargetByTag=" + tag + ",")
                    .doesNotContain("ctl:ruleRemoveTargetByTag=" + tag + "\"")
                    .doesNotContain("ctl:ruleRemoveTargetByTag=" + tag + "\\");
        }
    }

    @Test
    @DisplayName("the legacy entry view should encode the note it puts back into the textarea")
    void shouldEncodeNoteBody_inLegacyEntryTextarea() throws IOException {
        // Exclusion 1010 stops the WAF scoring ARGS:caseNote_note for XSS, so the
        // application's output encoding is the whole stored-XSS defence for that text. The
        // Struts "view" result of the note route renders CaseManagementEntry.jsp, which used
        // to write ${caseNote.note} raw inside its <textarea>: a note containing
        // "</textarea><script>" would have run on the next open of that legacy view.
        String jsp = Files.readString(CASE_MGMT_ENTRY_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("${carlos:forHtmlContent(caseManagementEntryForm.caseNote.note)}")
                .doesNotContain("${caseNote.note}");
    }

    @Test
    @DisplayName("the legacy entry view's autosave should post the note with encodeURIComponent")
    void shouldEncodeLegacyAutosaveNote_asOneParameter() throws IOException {
        // escape() leaves "+" alone and form decoding turns it into a space, so "H&P +1"
        // arrived as "H&P  1" in the draft; encodeURIComponent keeps the note intact.
        String jsp = Files.readString(CASE_MGMT_ENTRY_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("\"&note=\" + encodeURIComponent(obj.value)")
                .doesNotContain("escape(obj.value)");
    }

    @Test
    @DisplayName("the save-on-switch view should HTML-escape the note before splicing it into markup")
    void shouldEscapeNoteText_beforeInsertingSavedNote() throws IOException {
        // noteIssueList.jsp hands completeChangeToView() the typed note as a JavaScript
        // string, and the function used to splice it straight into a <span> via
        // insertAdjacentHTML/update. With attack-xss off ARGS:noteTxt, that was a DOM XSS.
        String js = Files.readString(CASE_MGMT_VIEW_JS_JSP, StandardCharsets.UTF_8);

        assertThat(js)
                .contains("function escapeNoteText(text)")
                .contains("note = escapeNoteText(note).replace(/\\n/g, \"<br>\");")
                .doesNotContain("note = note.replace(/\\n/g, \"<br>\");");
    }

    @Test
    @DisplayName("reopening a saved note for editing should decode the rendered text, not copy its HTML")
    void shouldDecodeRenderedNote_whenReopenedForEditing() throws IOException {
        // editNote() used to take the view's innerHTML into the textarea, so a note holding
        // "A&B" (or, once the view escapes, "<") came back as literal "&amp;B" and was resaved
        // corrupted. The editor uses the fetched note text when available and decodes the
        // fallback from the rendered note, preserving <br> as newlines.
        String js = Files.readString(CASE_MGMT_VIEW_JS_JSP, StandardCharsets.UTF_8);

        assertThat(js)
                .contains("function renderedNoteText(el)")
                // Every editor the read opens gets the fetched text: the lock check after the read only
                // decides which lock it opens on.
                .contains("fetchNote(nId, el, function (text, stillCurrent) {")
                .contains("editNote(e, text, lockHeld, afterFailedMove);")
                .contains("editNote(e, text, nId, afterFailedMove);")
                .contains("editNote(e, text, undefined, afterFailedMove);")
                .contains("var payload = typeof storedText === \"string\" ? storedText : renderedNoteText($(txtId));")
                .doesNotContain("payload = $(txtId).innerHTML;");
    }

    @Test
    @DisplayName("the note escaper's behaviour should be pinned by the node test that runs it")
    void shouldPinEscaperBehaviour_inNodeTest() throws IOException {
        // The assertions here pin WHERE escapeNoteText() is called; what it does (the escape
        // map, and that "</textarea>" cannot close the editor while the text still decodes
        // back unchanged) is exercised by running the function itself under node, which a
        // Java test cannot do. Keep the two in step: npm run test:scripts.
        String nodeTest = read(Path.of("scripts", "note-text-escaping.test.js"));

        assertThat(nodeTest)
                .contains("function escapeNoteText(text)")
                .contains("</textarea><img src=x onerror=alert(1)>")
                .contains("decodeEntities(escapeNoteText(note))");
    }

    @Test
    @DisplayName("new and reopened note editors should assign raw text through the textarea value")
    void shouldAssignRawNoteValue_whenBuildingEditors() throws IOException {
        // Keep decoded notes and appointment reasons out of HTML construction. The Node
        // and Chromium checks exercise literal closing tags, leading newlines and submission.
        String js = Files.readString(CASE_MGMT_VIEW_JS_JSP, StandardCharsets.UTF_8);
        int createTextarea = js.indexOf("function createNoteTextarea(id, value, editing)");
        int editNote = js.indexOf("function editNote(", createTextarea);
        assertThat(createTextarea).as("the shared editor builder is defined").isGreaterThanOrEqualTo(0);
        assertThat(editNote).as("editNote() follows the builder").isGreaterThan(createTextarea);
        assertThat(js.substring(createTextarea, editNote))
                .contains("document.createElement(\"textarea\")", "input.value = value;")
                .doesNotContain("innerHTML", "insertAdjacentHTML");
        assertThat(js)
                .contains("createNoteTextarea(caseNote, payload, true)")
                .contains("createNoteTextarea(\"caseNote_note\" + safeNoteIdSuffix, reason, false)");
    }

    @Test
    @DisplayName("save-on-switch should hand the saved note text and its container to the view")
    void shouldRenderSavedNote_afterSaveOnSwitch() throws IOException {
        // The fragment reads ${noteTxt}, a scoped attribute, so ajaxsave() must set it or the
        // view of the note just saved renders empty. It then promoted the container with
        // $("nc" + origId), but the page renders the initial note as nc<offset><idx> ("nc00"
        // for n0), so that lookup was null and threw before the fragment finished.
        String action = read(Path.of("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntry2Action.java"));
        String jsp = Files.readString(NOTE_ISSUE_LIST_JSP, StandardCharsets.UTF_8);

        assertThat(action).contains("request.setAttribute(\"noteTxt\", noteTxt);");
        assertThat(jsp)
                .contains("var savedNoteDiv = $(\"n\" + newId);")
                .contains("noteContainer.id = \"nc\" + maxNcId;")
                .doesNotContain("$(\"nc\" + origId)");
    }

    @Test
    @DisplayName("save-on-switch should post the whole note as one noteTxt parameter")
    void shouldEncodeNoteTxt_asOneParameter() throws IOException {
        // ajaxSaveNote() is the save that runs when a note with unsaved text is left for
        // another note or a new one. It built its body with encodeURI, which leaves & = +
        // intact, so "H&P" or a pasted link with "&cmd=" reached ajaxsave() cut off at the
        // first "&" (the remainder became stray parameters) and a "+" arrived as a space.
        // Exempting ARGS:noteTxt in exclusion 1010 only helps once the text travels intact.
        String js = Files.readString(CASE_MGMT_VIEW_JS_JSP, StandardCharsets.UTF_8);

        assertThat(js)
                .contains("\"&noteTxt=\" + encodeURIComponent(noteTxt)")
                .doesNotContain("encodeURI(noteTxt)");
    }

    @Test
    @DisplayName("change detection should treat disagreeing duplicate rows as a change (#3739)")
    void shouldTreatDivergentDuplicatesAsChange_inIssueNoteSave() throws IOException {
        // THE RECONCILIATION IS UNREACHABLE IF THE SAVE RETURNS FIRST. getExtByNote() orders id
        // desc, so stopping at the first matching row reads the NEWEST, while
        // NotesService.getNote() assigns from every row and ends on the OLDEST. On a note that
        // already holds two rows for one key, submitting the value the newest row has looked like
        // "nothing changed": issueNoteSave returned early and the write loop that refreshes every
        // row never ran, so the chart kept showing the older value. The inner loop must therefore
        // walk EVERY row for the key rather than break at the first.
        String action = read(Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos",
                "casemgmt", "web", "CaseManagementEntry2Action.java"));

        int blockStart = action.indexOf("List<CaseManagementNoteExt> cmeList = caseManagementNoteExtDao.getExtByNote(");
        assertThat(blockStart)
                .as("issueNoteSave still reads the note's existing extensions for change detection")
                .isGreaterThan(-1);
        int blockEnd = action.indexOf("if (strNote.equals(note.getNote())", blockStart);
        String block = action.substring(blockStart, blockEnd);
        int actionStart = action.indexOf("public String issueNoteSave()");
        assertThat(action.substring(actionStart, blockStart))
                .as("the existing note named by the request's noteId must belong to the chart whose "
                        + "lock was checked before anything rewrites it")
                .containsPattern("!\\s*Objects\\.equals\\(\\s*demo\\s*,\\s*note\\.getDemographic_no\\(\\)\\s*\\)")
                .contains("throw new SecurityException(");

        assertThat(block)
                .as("every row for the key is compared, so a disagreeing duplicate is itself a change")
                .contains("extKeyMatched = true;")
                .doesNotContainPattern("extKeyMatched\\s*=\\s*true\\s*;\\s*break\\s*;");
        assertThat(block)
                .as("the date comparison is resolved once per key; re-normalising an already "
                        + "normalised value on a second row would compare the wrong thing")
                .contains("String comparableDate =")
                .contains("String comparableValue =");
        assertThat(block)
                .as("a date the write loop would discard (empty or malformed, so no partial-date "
                        + "format) is not counted as a change")
                .containsPattern("if\\s*\\(\\s*i\\s*<=\\s*2\\s*&&\\s*comparableValue\\s*==\\s*null\\s*\\)\\s*continue\\s*;");
        // partialDateFormat() returns the EMPTY STRING for a full YYYY-MM-DD date, so the
        // "was a value added?" test has to read what was submitted rather than its comparison
        // form -- otherwise a newly typed complete date reads as nothing added and the early
        // return discards it.
        assertThat(block)
                .as("a newly added full date is not mistaken for an empty field")
                .contains("filled(submitted) && !extKeyMatched")
                .doesNotContain("filled(comparableValue)");
    }

    /**
     * Returns the whole chained SecRule carrying {@code id:<ruleId>}, from its
     * {@code SecRule REQUEST_URI} line to the blank line that separates it from the next rule.
     *
     * <p>Bounding the slice on the rule's own structure rather than on the text of whichever
     * clause happens to sit last keeps the assertions about what the rule <em>says</em>.
     * Anchoring on a particular argument name meant that reordering the clauses, or adding one
     * after it, silently truncated the slice and turned real assertions into vacuous ones. A
     * closing quote is no good either: the {@code chain} action's own line ends in one while
     * the chained rule continues below it.</p>
     */
    private String readExclusionRule(String ruleId) throws IOException {
        String exclusions = read(Path.of("debian", "assets", "modsecurity",
                "REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"))
                .replace("\r\n", "\n");

        int idPosition = exclusions.indexOf("id:" + ruleId + ",");
        assertThat(idPosition).as("exclusion %s is present", ruleId).isGreaterThanOrEqualTo(0);

        int ruleStart = exclusions.lastIndexOf("SecRule REQUEST_URI", idPosition);
        assertThat(ruleStart).as("exclusion %s opens with a REQUEST_URI match", ruleId).isGreaterThanOrEqualTo(0);

        int ruleEnd = exclusions.indexOf("\n\n", idPosition);
        if (ruleEnd < 0) {
            ruleEnd = exclusions.length();
        }
        String rule = exclusions.substring(ruleStart, ruleEnd);

        // A rule that lost its body would satisfy every doesNotContain() below for the wrong
        // reason, so require the slice to actually span the chained rule.
        assertThat(rule).as("exclusion %s slice spans its chained rule", ruleId).contains("SecRule REQUEST_METHOD");
        return rule;
    }

    private static String read(Path relativePath) throws IOException {
        return Files.readString(resolveProjectPath(relativePath), StandardCharsets.UTF_8);
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("user.dir"))).toAbsolutePath().normalize();

        // Walk to the filesystem root. A launcher that starts inside the package
        // directory sits well below the repository root, so any fixed depth limit
        // turns a resolvable path into a class-initialization failure.
        while (current != null) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }

        throw new IllegalStateException("Unable to resolve project path: " + relativePath);
    }
}
