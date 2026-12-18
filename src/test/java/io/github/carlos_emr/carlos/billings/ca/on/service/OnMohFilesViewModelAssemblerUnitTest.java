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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Locale;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFileEntryDto;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.utility.WebUtils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link OnMohFilesViewModelAssembler}.
 *
 * @since 2026-12-18
 */
@DisplayName("OnMohFilesViewModelAssembler Unit Tests")
@Tag("unit")
@Tag("billing")
class OnMohFilesViewModelAssemblerUnitTest {

    private final OnMohFilesViewModelAssembler assembler = new OnMohFilesViewModelAssembler();

    @AfterEach
    void clearProperties() {
        CarlosProperties props = CarlosProperties.getInstance();
        for (OnEdtFolder folder : OnEdtFolder.values()) {
            props.remove(folder.getPropertyKey());
        }
    }

    @Test
    void shouldFilterHiddenScriptsDirsSymlinksSortNewestFirstAndPopFlashMessages_whenAssemblingInbox(
            @TempDir Path inbox) throws Exception {
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inbox.toString());

        Path older = Files.writeString(inbox.resolve("older file.txt"), "a");
        Path newer = Files.writeString(inbox.resolve("newer.txt"), "b");
        Files.setLastModifiedTime(older, FileTime.from(Instant.parse("2026-01-01T10:00:00Z")));
        Files.setLastModifiedTime(newer, FileTime.from(Instant.parse("2026-06-15T10:00:00Z")));

        Files.writeString(inbox.resolve(".hidden.txt"), "skip");
        Files.writeString(inbox.resolve("danger.SH"), "skip");
        Files.createDirectory(inbox.resolve("subdir"));
        Files.createSymbolicLink(inbox.resolve("symlink.txt"), newer);

        MockHttpSession session = new MockHttpSession();
        WebUtils.addInfoMessage(session, "Archived ok");
        WebUtils.addErrorMessage(session, "Sample warning");

        OnMohFilesViewModel model = assembler.assemble(
                OnEdtFolder.INBOX, "inbox", false, false, null, Locale.ENGLISH, session);

        assertThat(model.getSelectedFolder()).isEqualTo("INBOX");
        assertThat(model.isInbox()).isTrue();
        assertThat(model.isProvidesAccessToFiles()).isTrue();
        assertThat(model.getFiles()).extracting(OnMohFileEntryDto::getDisplayName)
                .containsExactly("newer.txt", "older file.txt");
        assertThat(model.getFiles().get(1).getUrlEncodedName()).isEqualTo("older+file.txt");
        assertThat(model.getInfoMessages()).containsExactly("Archived ok");
        assertThat(model.getErrorMessages()).containsExactly("Sample warning");
        assertThat(session.getAttribute(WebUtils.INFO_MESSAGE_SESSION_KEY)).isNull();
        assertThat(session.getAttribute(WebUtils.ERROR_MESSAGE_SESSION_KEY)).isNull();
        assertThatThrownBy(() -> model.getFiles().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldRejectNonZipAndTraversalUnzipCandidates_whenUnzipAllowed(@TempDir Path inbox) {
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inbox.toString());
        MockHttpSession session = new MockHttpSession();

        OnMohFilesViewModel nonZip = assembler.assemble(
                OnEdtFolder.INBOX, "inbox", false, true, "report.xml", Locale.ENGLISH, session);
        assertThat(nonZip.getUnzipMessage()).isNotEmpty();

        OnMohFilesViewModel traversal = assembler.assemble(
                OnEdtFolder.INBOX, "inbox", false, true, "../evil.zip", Locale.ENGLISH, session);
        assertThat(traversal.getUnzipMessage()).isNotEmpty();
    }

    @Test
    void shouldFallbackToInboxAndRecordInvalidFolderError_whenGetHasUnknownFolder() {
        MockHttpSession session = new MockHttpSession();
        OnMohFilesViewModel model = assembler.assemble(
                null, "bogus", true, false, null, Locale.ENGLISH, session);

        assertThat(model.getSelectedFolder()).isEqualTo("INBOX");
        assertThat(model.isInbox()).isTrue();
        assertThat(model.getErrorMessages()).isNotEmpty();
    }
}
