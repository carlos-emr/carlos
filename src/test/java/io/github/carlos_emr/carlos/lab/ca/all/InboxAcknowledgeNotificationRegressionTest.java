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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins the browser side of "an acknowledged item leaves the inbox".
 *
 * <p>Two things kept an acknowledged lab visible for alpha testers, and neither is reachable from
 * a Java test: a lab macro that only told the Inboxhub anything when it was configured to close
 * its window, and an inbox refresh that re-fetched the result LIST while its Documents/Labs/HRMs
 * counters kept counting the acknowledged item until a full page reload. Both are one-line
 * regressions to re-introduce, so the wiring is asserted at the source level here.
 *
 * @since 2026-09-06
 */
@DisplayName("Inbox acknowledge notification regression tests")
@Tag("unit")
@Tag("lab")
class InboxAcknowledgeNotificationRegressionTest {

    @Test
    @DisplayName("should use type-qualified DOM ids and typed selectors in both inbox modes")
    void shouldAvoidDuplicateIds_whenReportTypesShareSegmentNumbers() throws IOException {
        for (Path page : new Path[] {INBOXHUB_LIST_MODE_JSP, INBOXHUB_VIEW_MODE_JSP}) {
            assertThat(read(page)).contains("id=\"labdoc_${carlos:forHtmlAttribute(labResult.labType)}_${carlos:forHtmlAttribute(labResult.segmentID)}\"")
                    .contains("data-segment-id=\"${carlos:forHtmlAttribute(labResult.segmentID)}\"");
        }
        assertThat(read(OSCAR_MDS_INDEX_JS)).contains("labDocumentRows(fileId, file.split(\":\")[1])",
                "labDocumentRows(num, 'DOC').slideUp()", "labDocumentRows(doclabid, data.labType).slideUp()",
                "labDocumentRows(docId, 'DOC').slideUp()");
    }

    private static final Path LAB_DISPLAY_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "lab", "CA", "ALL", "labDisplay.jsp");
    private static final Path SHOW_DOCUMENT_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "documentManager", "showDocument.jsp");
    private static final Path INBOXHUB_FORM_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "web", "inboxhub", "InboxhubForm.jsp");
    private static final Path INBOXHUB_LIST_MODE_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "web", "inboxhub", "InboxhubListMode.jsp");
    private static final Path INBOXHUB_VIEW_MODE_JSP = Path.of(
            "src", "main", "webapp", "WEB-INF", "jsp", "web", "inboxhub", "InboxhubViewMode.jsp");
    private static final Path OSCAR_MDS_INDEX_JS = Path.of(
            "src", "main", "webapp", "share", "javascript", "oscarMDSIndex.js");
    private static final Path REPORT_MACRO_ACTION = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos", "mds", "pageUtil",
            "ReportMacro2Action.java");
    private static final Path HRM_ACTIONS_JS = Path.of(
            "src", "main", "webapp", "hospitalReportManager", "hrmActions.js");
    private static final Path REPORT_STATUS_UPDATE_ACTION = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos", "mds", "pageUtil",
            "ReportStatusUpdate2Action.java");
    private static final Path COMMON_LAB_RESULT_DATA = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos", "lab", "ca", "on",
            "CommonLabResultData.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should notify the inbox after a lab macro even when the macro does not close the window")
    void shouldNotifyInbox_whenLabMacroDoesNotCloseWindow() throws IOException {
        String labDisplay = read(LAB_DISPLAY_JSP);

        int notifyCall = labDisplay.indexOf("notifyInboxhubAfterMacro(formid, json.clearedCount, json);");
        int closeCall = labDisplay.indexOf("if (closeOnSuccess) {");
        assertThat(notifyCall)
                .as("lab macro success handler must notify the Inboxhub")
                .isGreaterThan(-1);
        assertThat(notifyCall)
                .as("the notification must not sit inside the closeOnSuccess branch")
                .isLessThan(closeCall);
    }

    @Test
    @DisplayName("should tell the inbox only when the macro actually acknowledged something")
    void shouldNotNotifyInbox_whenMacroDidNotAcknowledge() throws IOException {
        // A macro need not acknowledge: one that only files a tickler runs to completion and
        // leaves the lab NEW. Dropping it from the inbox on success alone hides work nobody
        // has done, so both macro handlers gate on the server's acknowledged flag.
        String labDisplay = read(LAB_DISPLAY_JSP);
        assertThat(labDisplay).contains("if (json.acknowledged) {");
        assertThat(labDisplay)
                .as("closing the window must not take an unacknowledged lab out of the inbox")
                .contains("closeLabAfterMacro(formid, json.acknowledged);")
                .contains("if (acknowledged && self.opener && segmentId.length > 0) {");
        assertThat(read(SHOW_DOCUMENT_JSP)).contains("if (json.acknowledged) {");
        assertThat(read(REPORT_MACRO_ACTION))
                .as("the server must report acknowledgement separately from success")
                .contains("result.put(\"acknowledged\", outcome.acknowledged());")
                .contains("return MacroOutcome.ran(acknowledged, clearedCount, chainUpdate);");
    }

    @Test
    @DisplayName("should notify the inbox after a document macro")
    void shouldNotifyInbox_whenDocumentMacroSucceeds() throws IOException {
        assertThat(read(SHOW_DOCUMENT_JSP))
                .as("document macro success handler must notify the Inboxhub")
                .contains("notifyInboxhubAfterDocMacro(formEl, json.clearedCount);");
    }

    @Test
    @DisplayName("should name the acknowledged item and its type on every inbox refresh broadcast")
    void shouldBroadcastSegmentIdAndType_fromEveryAcknowledgePath() throws IOException {
        // The id is what lets the inbox drop the item from its counters; a bare 'refresh'
        // message re-draws the list and leaves the badges counting an acknowledged item.
        // The type goes with it because segment ids are not unique across report types.
        assertThat(read(OSCAR_MDS_INDEX_JS))
                .contains("segmentID: String(doclabid),")
                .contains("labType: labType,");
        assertThat(read(LAB_DISPLAY_JSP))
                .contains("segmentID: segmentId,")
                .contains("labType: labType,");
        assertThat(read(SHOW_DOCUMENT_JSP))
                .contains("segmentID: segmentId,")
                .contains("labType: labType,");
        // Matched as separate fragments, the way the three files above are: the point is that the
        // id and type are named, not how the object literal happens to be wrapped.
        assertThat(read(HRM_ACTIONS_JS))
                .contains("segmentID: idStr,")
                .contains("labType: 'HRM'");
    }

    @Test
    @DisplayName("should match an inbox item by type as well as id, because ids repeat across types")
    void shouldMatchInboxItem_byTypeAndId() throws IOException {
        // Documents, HRM reports and HL7 labs have independent key sequences and all render
        // as id="labdoc_<id>", so an id alone can name another type's row — and decrementing
        // the wrong stored total is not repaired by the list re-fetch.
        String inboxhubForm = read(INBOXHUB_FORM_JSP);

        assertThat(inboxhubForm)
                .contains("candidates.filter('[data-lab-type=\"' + labType + '\"]')");
        assertThat(read(INBOXHUB_LIST_MODE_JSP))
                .as("removeReport must resolve its row through the type-qualified lookup")
                .contains("inboxhubItemElement(reportId, labType)")
                .doesNotContain("jQuery(\"#labdoc_\" + reportId)");
    }

    @Test
    @DisplayName("should move the overall total only when the type's own total moved")
    void shouldKeepTotalsConsistent_whenTypeCountIsAlreadyZero() throws IOException {
        // Decrementing the type total and the overall total independently let a type already
        // at zero walk the "all results" figure below the truth on every stray message.
        assertThat(read(INBOXHUB_FORM_JSP))
                .contains("if (isNaN(typeCount) || typeCount <= 0) { return; }");
    }

    @Test
    @DisplayName("should ignore a broadcast whose id or type is not shaped like a real one")
    void shouldIgnoreBroadcast_withMalformedIdentifiers() throws IOException {
        // These values reach a jQuery attribute selector and the counter bookkeeping, so a
        // malformed id must not be interpolated, nor mint fresh keys that each buy another
        // decrement of a counter.
        String inboxhubForm = read(INBOXHUB_FORM_JSP);

        assertThat(inboxhubForm)
                .contains("return value !== null && value !== undefined && /^[A-Za-z0-9_-]+$/.test(String(value));");
        assertThat(inboxhubForm)
                .as("the counter path must validate, not just the DOM lookup. The check lives in "
                        + "inboxhubItemKey(), which every counter and bookkeeping path goes through "
                        + "to build its key, so a malformed id yields no key at all")
                .contains("if (!isInboxhubItemToken(segmentId) || !isInboxhubItemToken(labType)) { return null; }")
                .as("and each caller must treat 'no key' as 'do nothing', not fall through")
                .contains("if (key === null) { return; }");
    }

    @Test
    @DisplayName("should still update the counters when the acknowledged row is no longer rendered")
    void shouldCountAcknowledgedItem_whenRowIsAlreadyGone() throws IOException {
        // A filter change while the popup was open removes the row without acknowledging
        // anything, and the stored totals still count the item. Keying the guard on the item
        // rather than on DOM presence is what keeps the badge correct in that case.
        assertThat(read(INBOXHUB_FORM_JSP))
                .contains("countAcknowledgedInboxhubItem(segmentId, resolvedType, clearedCount);")
                .contains("if (countedAcknowledgedItems[key]) { return; }");
    }

    @Test
    @DisplayName("should forget what is off screen when a fetch replaces the result set")
    void shouldForgetHandledItems_whenFetchReplacesTheResultSet() throws IOException {
        // handledInboxhubItems answers "is this already off screen", so it is only true of the
        // result set that was on screen when it was written. Carried across a fetch it claims
        // an item is dealt with in a result set that never showed it: acknowledge in the New
        // view, switch to the Acknowledged view where that item now BELONGS on the list, and a
        // later notification for it is answered with "already handled" instead of the re-fetch
        // that renders its row. The behaviour is exercised in
        // scripts/inbox-acknowledge-in-place.test.js; what is pinned here is the wiring that
        // test cannot reach, because it stubs fetchInboxhubData.
        String inboxhubForm = read(INBOXHUB_FORM_JSP);

        assertThat(inboxhubForm)
                .as("the fetch that empties #inboxhubMode must also drop the per-result-set record")
                .containsSubsequence(
                        "jQuery(\"#inboxhubMode\").empty();",
                        "forgetHandledInboxhubItems();");
    }

    @Test
    @DisplayName("should drop the acknowledged item from the inbox counters on refresh")
    void shouldDecrementCounters_whenAcknowledgementIsBroadcast() throws IOException {
        String inboxhubForm = read(INBOXHUB_FORM_JSP);

        assertThat(inboxhubForm)
                .as("the refresh listener must drop the item, and must READ the answer: it decides "
                        + "whether a re-fetch is still required, so calling and discarding it would "
                        + "re-run the whole search over an item already dealt with")
                .containsSubsequence("? dropAcknowledgedInboxhubItem(acknowledgedId, acknowledgedType, acknowledgedRows,",
                        "event.data.retainedVersionIds, event.data.affectedVersionIds)");
        assertThat(inboxhubForm)
                .as("the stored totals, not just the rendered badges, must be decremented")
                .contains("typeInput.val(typeCount - taken);")
                .contains("allInput.val(Math.max(0, allCount - taken));");
    }

    @Test
    @DisplayName("should decrement the stored totals from removeReport rather than the badge text")
    void shouldDecrementStoredTotals_whenRemovingAnInboxRow() throws IOException {
        // The badges are repainted from the hidden inputs on every list draw, so a badge-only
        // edit here is silently undone by the refresh that follows an acknowledgement.
        String listMode = read(INBOXHUB_LIST_MODE_JSP);

        assertThat(listMode)
                .as("removeReport reaches the stored totals through the shared contract, which counts")
                .contains("dropAcknowledgedInboxhubItem(reportId, resolvedType);");
        assertThat(listMode)
                .as("removeReport must not hand-edit the rendered badge")
                .doesNotContain("totalLabsCountStat');");
    }

    @Test
    @DisplayName("should count one routing row per cleared lab version, not one per collapsed row")
    void shouldCountEveryClearedRoutingRow_forAMultiVersionLab() throws IOException {
        // The inbox counters count providerLabRouting rows — one per lab VERSION — while the
        // list collapses a version chain to a single row. Acknowledging a two-version lab
        // therefore removes one row but takes two rows out of NEW, and a client that assumed
        // one left the badge one ahead of the figure the next page load computes.
        assertThat(read(COMMON_LAB_RESULT_DATA))
                .as("the server must report how many routing rows it cleared")
                .contains("return new ReportChainUpdate(clearedFromNew, new java.util.ArrayList<>(versions));");
        assertThat(read(REPORT_MACRO_ACTION))
                .as("the macro response must carry that count to the browser")
                .contains("result.put(\"clearedCount\", outcome.clearedCount());");
        assertThat(read(INBOXHUB_FORM_JSP))
                .as("the listener must move the totals by the reported count, not by one")
                .contains("const clearedRows = clearedRowsFrom(clearedCount);")
                .contains("decrementInboxhubStatFor(labType, clearedRows);")
                .as("and a zero must not consume the per-item key: two windows can acknowledge "
                        + "the same item at once, the second to commit reports 0, and that "
                        + "message can arrive first — spending the key on it discarded the "
                        + "positive count behind it and left the badge high until a reload")
                .contains("if (clearedRows === 0) { return; }\n"
                        + "        countedAcknowledgedItems[key] = true;");
    }

    @Test
    @DisplayName("should count one routing row for each id the manual acknowledge path clears")
    void shouldCountPerCall_whenOpenerClearsEachChainVersion() throws IOException {
        // The manual path receives the server-selected affected IDs and removes each
        // matching row. The separate cleared count controls routing totals. Making that
        // count conditional on a row being present dropped older versions from the badge; the inbox
        // collapses a chain and only the newest version ever has a row.
        assertThat(read(INBOXHUB_LIST_MODE_JSP))
                .as("removeReport counts its call, whether or not a row was on screen, through the "
                        + "shared contract; an unsaid cleared count is one routing row")
                .contains("dropAcknowledgedInboxhubItem(reportId, resolvedType);")
                .doesNotContain("if (rowEl.length === 0) { return; }");
        assertThat(read(INBOXHUB_FORM_JSP))
                .as("the shared contract counts before it asks whether a row was on screen")
                .containsSubsequence(
                        "removeInboxhubRow(segmentId, resolvedType);",
                        "countAcknowledgedInboxhubItem(segmentId, resolvedType, clearedCount);",
                        "if (!isInboxhubItemHandled(segmentId, resolvedType)) { return false; }");
        assertThat(read(OSCAR_MDS_INDEX_JS))
                .as("the legacy non-CML fallback must still reject malformed chain tokens")
                .contains("return at < 0 ? [target] : chain.slice(0, at + 1);")
                .contains("removeOpenerInboxRow(id, data.labType);");
    }

    @Test
    @DisplayName("should report one chain's cleared rows once when duplicate macro names both run")
    void shouldNotAddClearedCounts_whenTwoEntriesShareAMacroName() throws IOException {
        // Nothing stops a provider defining two macros with the same name, and every match
        // runs — against the one segmentID the request named. Two acknowledging entries
        // therefore clear the SAME routing rows, and summing their counts would move the
        // badge twice for one chain.
        assertThat(read(REPORT_MACRO_ACTION))
                .contains("Math.max(clearedCount, other.clearedCount())")
                .doesNotContain("clearedCount + other.clearedCount()");
    }

    @Test
    @DisplayName("should count only the routing rows that were actually new")
    void shouldCountOnlyRowsLeavingNew_whenPartOfTheChainIsAlreadyFiled() throws IOException {
        // updateReportStatus reports nothing usable — every path in it returns TRUE, including
        // the one that CREATES a routing row that never existed — so "one per version" counted
        // versions somebody had already filed, and the badge read low until the next reload.
        String commonLabResultData = read(COMMON_LAB_RESULT_DATA);

        assertThat(commonLabResultData)
                .contains("if (destination != 'N')")
                .contains("clearedFromNew += providerLabRoutingDao.transitionNewRoutingRows(")
                .as("the count must come from the conditional transition itself")
                .doesNotContain("return 1 + olderLabNos.size();");
        assertThat(read(Path.of("src/main/java/io/github/carlos_emr/carlos/commn/dao/ProviderLabRoutingJpaDao.java")))
                .as("only rows in the NEW state are in a total the badge is counting")
                .contains("AND r.providerNo = :providerNo AND r.status = :newStatus")
                .contains(".executeUpdate()");
    }

    @Test
    @DisplayName("should take the manual acknowledge count from the server, not the posted chain")
    void shouldUseServerClearedCount_forTheManualAcknowledgePath() throws IOException {
        // The posted multiID is the chain the page was RENDERED with. The server ignores it for
        // HL7 and re-derives the chain, and it alone can see which of those rows were still
        // NEW, so a stale or forged chain must not decide how far the badge moves.
        assertThat(read(REPORT_STATUS_UPDATE_ACTION))
                .as("the AJAX acknowledge response must carry the cleared count")
                .contains("json.put(\"clearedCount\", chain.clearedCount());")
                .contains("writeClearedCount(update.chain());");
        assertThat(read(OSCAR_MDS_INDEX_JS))
                .as("the browser must ask for that response and use it")
                .contains("data.ajaxcall = 'yes';")
                .contains("const clearedCount = serverClearedCount(responseBody);")
                .contains("notifyInboxhubAcknowledged(doclabid, data.labType, clearedCount, chain);");
        assertThat(read(OSCAR_MDS_INDEX_JS))
                .as("a chain token the server would skip must not be counted as a cleared row")
                .contains(".filter(function (id) { return /^\\d+$/.test(id); });");
    }

    @Test
    @DisplayName("should reach the inbox directly when the broadcast could not be posted")
    void shouldReachInboxDirectly_whenBroadcastChannelIsUnavailable() throws IOException {
        // BroadcastChannel is the channel that survives COOP, but it is not universal. The
        // fallback belongs in the notifier, NOT on the window-closing path: a macro with
        // closeOnSuccess:false never closes its window, so hanging it off the close path left
        // exactly the macros this PR exists to fix with a stale row and a stale badge.
        String labDisplay = read(LAB_DISPLAY_JSP);

        // Anchored to the notifier's own body. A bare contains("return true;") passes on
        // unrelated handlers elsewhere in this file and pins nothing.
        assertThat(labDisplay)
                .as("posting the message reports success from inside the notifier")
                .contains("            bc.close();\n"
                        + "            return true;\n"
                        + "        } catch (e) {")
                .as("and a failed post falls through to the direct route, not to a bare false")
                .contains("return dropFromInboxhubDirectly(segmentId, labType, clearedCount, chain);");
        assertThat(labDisplay)
                .as("the direct route does the whole job: row and counters, by the server's count")
                .containsSubsequence("inbox.dropAcknowledgedInboxhubItem(segmentId, labType, clearedCount,",
                        "chain ? [] : undefined, chain?.affectedVersionIds) === true;")
                .as("reaching the inbox in preview mode as well as from a popup")
                .contains("} else if (window.parent !== window")
                .as("and re-fetching ONLY when the inbox could not deal with the item itself: it "
                        + "now removes the preview card as well as the list row, and a re-fetch on "
                        + "top of that reloads every surviving card's iframe. The flag also carries "
                        + "the paging condition -- while pages remain unloaded the offsets have "
                        + "shifted and a re-sync is still required -- so this route cannot drift "
                        + "from the BroadcastChannel listener")
                .contains("if (!handledInPlace && typeof inbox.fetchInboxhubData === 'function') {\n"
                        + "                inbox.fetchInboxhubData();")

                .as("with a legacy rung for an Inboxhub loaded before this release — for BOTH "
                        + "window shapes, since such an inbox can be showing preview cards in an "
                        + "iframe just as readily as it can have opened this window")
                .contains("} else if (self.opener && typeof self.opener.removeReport === 'function') {\n"
                        + "                inbox = self.opener;\n"
                        + "                legacyInbox = true;\n"
                        + "            } else if (window.parent !== window\n"
                        + "                    && typeof window.parent.removeReport === 'function') {\n"
                        + "                inbox = window.parent;\n"
                        + "                legacyInbox = true;")
                .contains("            if (legacyInbox) {\n"
                        + "                inbox.removeReport(segmentId, labType);")
                .as("and every guard on a function this code CALLS tests for a function")
                .doesNotContain("typeof self.opener.removeReport !== 'undefined') {\n"
                        + "                    self.opener.removeReport(segmentId, labType);");
        assertThat(labDisplay)
                .as("the close path is row-only again, so closeOnSuccess no longer gates counting")
                .contains("closeLabAfterMacro(formid, json.acknowledged);")
                .doesNotContain("inboxNotified");

        // hrmActions.js is the third caller of this contract and was pinned nowhere, so when
        // the return value was introduced its direct route kept re-fetching unconditionally —
        // the exact page-boundary and preview-reload cost the flag exists to avoid. Pinned
        // here alongside labDisplay.jsp so the two cannot drift apart again.
        assertThat(read(HRM_ACTIONS_JS))
                .as("the HRM viewer reads the same in-place flag")
                .contains("target.dropAcknowledgedInboxhubItem(idStr, 'HRM', clearedCount) === true;")
                .as("and re-fetches only when the inbox could not finish the job itself")
                .contains("if (!dropped && typeof target.fetchInboxhubData === 'function') {")
                .contains("target.fetchInboxhubData();");
    }

    @Test
    @DisplayName("should move nothing when the server reports no rows were cleared")
    void shouldNotDecrement_whenServerReportsZeroClearedRows() throws IOException {
        // Zero is a real answer, not an absent one. The server reports it when the item's
        // routing rows had already left NEW — a second window acknowledging a lab already
        // dealt with, or an inbox viewed on another provider's behalf. Reading it as "the
        // sender did not say" and moving the badge by one drops a row nobody cleared.
        String inboxhubForm = read(INBOXHUB_FORM_JSP);

        assertThat(inboxhubForm)
                .as("only an absent count falls back to one")
                .contains("if (clearedCount === null || clearedCount === undefined) { return 1; }")
                .contains("return isNaN(rows) ? 1 : Math.max(0, rows);");
        assertThat(inboxhubForm)
                .as("a zero count must not reach the stored totals")
                .contains("if (!(rows > 0)) { return; }")
                .doesNotContain("(isNaN(rows) || rows < 1) ? 1 : rows");
    }

    @Test
    @DisplayName("should still drop the row when the opener predates the row-only API")
    void shouldFallBackToRemoveReport_whenOpenerHasNoInboxhubRowApi() throws IOException {
        // removeInboxhubRow only exists on the Inboxhub. An opener without it must still be
        // told to drop the row: over-counting a badge by one is corrected by the next page
        // load, whereas an acknowledged lab left visible reads as "the acknowledgement failed".
        //
        // === 'function', not !== 'undefined': these branches CALL what they find, so a value
        // that merely exists would throw where a missing one degrades quietly.
        assertThat(read(OSCAR_MDS_INDEX_JS))
                .contains("if (typeof self.opener.removeInboxhubRow === 'function') {")
                .contains("} else if (typeof self.opener.removeReport === 'function') {");
        assertThat(read(LAB_DISPLAY_JSP))
                .contains("if (typeof self.opener.removeInboxhubRow === 'function') {")
                .contains("} else if (typeof self.opener.removeReport === 'function') {");
    }

    @Test
    @DisplayName("should encode the id and type it renders into inbox row attributes")
    void shouldEncodeRowAttributes_forBothInboxModes() throws IOException {
        // segmentID is a String on LabResultData, not a numeric type, and both values land in
        // HTML attributes — and the id is then rebuilt into a jQuery attribute selector. The
        // repo standard is the null-safe CARLOS wrapper for every attribute context.
        assertThat(read(INBOXHUB_VIEW_MODE_JSP))
                .contains("id=\"labdoc_${carlos:forHtmlAttribute(labResult.labType)}_${carlos:forHtmlAttribute(labResult.segmentID)}\"")
                .contains("data-segment-id=\"${carlos:forHtmlAttribute(labResult.segmentID)}\"")
                .contains("data-lab-type=\"${carlos:forHtmlAttribute(labResult.labType)}\"");
        assertThat(read(INBOXHUB_LIST_MODE_JSP))
                .contains("id=\"labdoc_${carlos:forHtmlAttribute(labResult.labType)}_${carlos:forHtmlAttribute(labResult.segmentID)}\"")
                .contains("data-segment-id=\"${carlos:forHtmlAttribute(labResult.segmentID)}\"")
                .contains("data-lab-type=\"${carlos:forHtmlAttribute(labResult.labType)}\"");
        assertThat(read(INBOXHUB_VIEW_MODE_JSP) + read(INBOXHUB_LIST_MODE_JSP))
                .as("no raw interpolation of either value into an attribute survives")
                .doesNotContain("labdoc_${labResult.segmentID}")
                .doesNotContain("data-lab-type=\"${labResult.labType}\"");
    }

    @Test
    @DisplayName("should name the report type on every document acknowledge that reaches the opener")
    void shouldPassReportType_fromEveryDocumentOpenerCall() throws IOException {
        // Segment ids are not unique across report types, so an untyped call can remove a
        // lab's row and decrement the Labs total when a document was acknowledged.
        assertThat(read(OSCAR_MDS_INDEX_JS))
                .contains("self.opener.removeReport(num, 'DOC');")
                .contains("self.opener.removeReport(docId, 'DOC');")
                .as("no acknowledge path may reach removeReport without a type")
                .doesNotContain("self.opener.removeReport(num);")
                .doesNotContain("self.opener.removeReport(docId);");
    }

    @Test
    @DisplayName("should do nothing for an untyped id that two report types share")
    void shouldSkipAmbiguousItem_whenTypeIsUnknown() throws IOException {
        // One match is unambiguous; two means the id is shared across report types, and
        // picking either would remove a row and decrement a total at random.
        assertThat(read(INBOXHUB_FORM_JSP))
                .contains("return candidates.length === 1 ? candidates : jQuery();");
    }

    @Test
    @DisplayName("should count an acknowledged item once when the opener already removed its row")
    void shouldNotDoubleCount_whenOpenerAlreadyRemovedTheRow() throws IOException {
        // A popup whose window.opener survived has already called removeReport by the time
        // its broadcast lands; the per-item key is what makes the two routes idempotent.
        assertThat(read(INBOXHUB_FORM_JSP))
                .contains("countedAcknowledgedItems[key] = true;")
                .contains("var countedAcknowledgedItems = Object.create(null);");
    }

    @Test
    @DisplayName("should not tell the inbox anything when a document macro reports failure")
    void shouldNotNotifyInbox_whenDocumentMacroReportsFailure() throws IOException {
        // RunMacro reports a logical failure as HTTP 200 with {"success": false}; notifying
        // on response.ok alone would drop a document that was never acknowledged.
        String showDocument = read(SHOW_DOCUMENT_JSP);

        int successCheck = showDocument.indexOf("if (!json.success) {");
        int notifyCall = showDocument.indexOf("notifyInboxhubAfterDocMacro(formEl, json.clearedCount);");
        assertThat(successCheck).as("document macro must inspect the JSON body").isGreaterThan(-1);
        assertThat(successCheck)
                .as("the failure check must gate the notification")
                .isLessThan(notifyCall);
    }

    @Test
    @DisplayName("should touch the inbox table only when it is the mode on screen")
    void shouldGuardDataTableAccess_whenRemovingFromPreviewMode() throws IOException {
        // Popups call removeReport through window.opener and cannot know which mode the
        // inbox is showing; preview mode has cards and no #inbox_table, and reaching for the
        // DataTable API there would throw and take the counter update down with it.
        //
        // The guard used to be an early bail -- no table, do nothing -- which kept the API
        // safe but left the acknowledged CARD on screen, so only the full re-fetch cleared it.
        // It is now a branch per mode, and the guarantee is the stronger one: the DataTable
        // API is reached ONLY inside the branch that has already established the table is on
        // the page, and preview mode removes its own card instead of being skipped.
        assertThat(read(INBOXHUB_FORM_JSP))
                .as("the DataTable API is only ever touched once the table is known to be there")
                .containsSubsequence("if (jQuery('#inbox_table').length > 0) {",
                        "jQuery('#inbox_table').DataTable().row(rowEl).remove().draw(false);")
                .as("and preview mode removes its card rather than bailing out and leaving it")
                .contains("if (jQuery('#inboxViewItems').length > 0) {")
                .as("with nothing at all done when neither mode is on screen")
                .contains("        return false;\n"
                        + "    }");
    }

    @Test
    @DisplayName("should still accept the plain refresh message senders that carry no item id")
    void shouldTolerateIdlessMessage_fromLegacySenders() throws IOException {
        assertThat(read(INBOXHUB_FORM_JSP))
                .as("a message without a segmentID must still refresh rather than throw")
                .contains("const acknowledgedId = (event && event.data && event.data.segmentID) "
                        + "? event.data.segmentID : null;")
                .contains("const acknowledgedType = (event && event.data && event.data.labType) "
                        + "? event.data.labType : null;");
    }
}
