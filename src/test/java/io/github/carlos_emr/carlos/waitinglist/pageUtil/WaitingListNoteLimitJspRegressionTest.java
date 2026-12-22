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
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * #6141: the waiting-list page keeps its note boxes to the column's limit, counted as the server
 * counts it, checks the selected note before its script submits the form (a script submit skips the
 * browser's own check), and shows a refusal the server gives.
 *
 * @since 2026-11-11
 */
@Tag("unit")
@Tag("waitinglist")
@DisplayName("The waiting-list page's note limit")
class WaitingListNoteLimitJspRegressionTest {

    @Test
    void shouldLimitAndCheckTheNoteBoxes_andShowTheServersRefusal() throws IOException {
        String page = Files.readString(projectRoot().resolve(
                "src/main/webapp/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp"), StandardCharsets.UTF_8);

        // The limit comes from the model, in code points, with each line break as the submitted CR LF.
        assertThat(page).contains("io.github.carlos_emr.carlos.commn.model.WaitingList.NOTE_MAX_LENGTH",
                "replace(/\\r?\\n/g, '\\r\\n')", "Array.from(submitted).length <= WAITING_LIST_NOTE_MAX",
                "key=\"admin.securityupdate.msgMaximumCharacters\"");
        // The script submit checks the selected note first.
        String update = page.substring(page.indexOf("function updateWaitingList("));
        assertThat(update.indexOf("waitingListNoteFits(selectedNote)"))
                .isGreaterThan(0)
                .isLessThan(update.indexOf("document.forms[0].submit()"));
        // A server refusal is shown, encoded.
        assertThat(page).contains("data-carlos-waiting-list-note-error=\"true\"",
                "items=\"${waitingListNoteErrors}\"", "<carlos:encode value=\"${noteError}\"/>");
        assertThat(WLSetupDisplayWaitingList2Action.NOTE_ERRORS).isEqualTo("waitingListNoteErrors");
    }

    @Test
    void shouldShowTheRefusal_byTheRefusedRowsNoteBoxToo() throws IOException {
        String page = Files.readString(projectRoot().resolve(
                "src/main/webapp/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp"), StandardCharsets.UTF_8);
        String row = page.substring(page.indexOf("<c:forEach var=\"waitingListBean\""));
        // The row is the one the action validated in wlNoteSelected, for the patient posted with it.
        assertThat(row).contains("<c:set var=\"noteRowSelector\" value=\"waitingListBean[${ctr.index}].note\"/>",
                "${not empty waitingListNoteErrors and param.wlNoteSelected eq noteRowSelector"
                        + " and param[param.demographicNumSelected] eq waitingListBean.demographicNo}");
        // The note box points at the message, which is an encoded alert right below it.
        String noteBox = row.substring(row.indexOf("<textarea cols=\"45\" name=\"waitingListBean[${ctr.index}].note\""));
        assertThat(noteBox.substring(0, noteBox.indexOf("</textarea>"))).contains(
                "<c:if test=\"${noteRefusedHere}\"> aria-invalid=\"true\" aria-describedby=\"waitingListNoteError_${ctr.index}\"</c:if>");
        String message = noteBox.substring(noteBox.indexOf("</textarea>"));
        message = message.substring(0, message.indexOf("</c:if>"));
        assertThat(message).contains("<c:if test=\"${noteRefusedHere}\">",
                "role=\"alert\" id=\"waitingListNoteError_${ctr.index}\" data-carlos-waiting-list-note-row-error=\"true\"",
                "items=\"${waitingListNoteErrors}\"", "<carlos:encode value=\"${noteError}\"/>");
    }

    @Test
    void shouldRefillTheRefusedRowsNoteBoxWithWhatWasPosted_andOtherRowsWithTheirSavedNote() throws IOException {
        String page = Files.readString(projectRoot().resolve(
                "src/main/webapp/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp"), StandardCharsets.UTF_8);
        String row = page.substring(page.indexOf("<c:forEach var=\"waitingListBean\""));
        String noteBox = row.substring(row.indexOf("<textarea cols=\"45\" name=\"waitingListBean[${ctr.index}].note\""));
        String body = noteBox.substring(noteBox.indexOf(">", noteBox.indexOf("onblur=\"setParameters(this);\"")) + 1,
                noteBox.indexOf("</textarea>"));
        // Only the row the action refused (the row and patient posted) shows the posted text, encoded for the
        // text-area body; every other row shows its saved note, encoded the same way.
        assertThat(body).isEqualTo("\n${noteRefusedHere ? carlos:forHtmlContent(waitingListSubmittedNote)"
                + " : carlos:forHtmlContent(waitingListBean.note)}");
        assertThat(row).contains("value=\"${carlos:forHtmlAttribute(noteRefusedHere"
                + " ? waitingListSubmittedDate : waitingListBean.onListSince)}\"");
        // The text comes from the action's request attribute, never from a raw parameter.
        assertThat(body).doesNotContain("param.");
        assertThat(WLSetupDisplayWaitingList2Action.NOTE_SUBMITTED).isEqualTo("waitingListSubmittedNote");
    }

    private static Path projectRoot() {
        try {
            Path location = Path.of(WaitingListNoteLimitJspRegressionTest.class
                    .getProtectionDomain().getCodeSource().getLocation().toURI());
            for (Path current = Files.isRegularFile(location) ? location.getParent() : location;
                 current != null; current = current.getParent()) {
                if (Files.isDirectory(current.resolve("src/main/webapp"))) {
                    return current;
                }
            }
        } catch (URISyntaxException invalid) {
            throw new IllegalStateException("Cannot locate the project root", invalid);
        }
        throw new IllegalStateException("Cannot locate the project root");
    }
}
