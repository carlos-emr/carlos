/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EFormUtil#formExistsInDB(String)} and
 * {@link EFormUtil#getFiles(File, String, ArrayList)}.
 *
 * @since 2026-12-03
 */
@DisplayName("EFormUtil existence and directory listing")
@Tag("unit")
@Tag("eform")
class EFormUtilDirectoryAndExistsUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldReturnTrueOrFalse_basedOnActiveFormMaxId() {
        EFormDao eFormDao = createAndRegisterMock(EFormDao.class);
        when(eFormDao.findMaxIdForActiveForm("ActiveForm")).thenReturn(17);
        when(eFormDao.findMaxIdForActiveForm("RetiredForm")).thenReturn(null);

        assertThat(EFormUtil.formExistsInDB("ActiveForm")).isTrue();
        assertThat(EFormUtil.formExistsInDB("RetiredForm")).isFalse();
    }

    @Test
    void shouldReturnEmptyList_whenPathIsNotADirectory(@TempDir Path dir) throws Exception {
        Path regularFile = Files.writeString(dir.resolve("sample.rtl"), "content");

        assertThat(EFormUtil.getFiles(regularFile.toFile(), ".*(rtl)$", null)).isEmpty();
    }

    @Test
    void shouldReturnEmptyListWithoutThrowing_whenDirectoryListingReturnsNull() {
        File unreadableDir = mock(File.class);
        when(unreadableDir.isDirectory()).thenReturn(true);
        when(unreadableDir.list()).thenReturn(null);

        ArrayList<String> existing = new ArrayList<>();
        existing.add("kept.rtl");

        assertThat(EFormUtil.getFiles(unreadableDir, ".*(rtl)$", existing))
                .containsExactly("kept.rtl");
    }

    @Test
    void shouldMatchFilesCaseInsensitively_whenDirectoryContainsTemplates(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("Letter.RTL"), "a");
        Files.writeString(dir.resolve("notes.rtl"), "b");
        Files.writeString(dir.resolve("ignore.txt"), "c");

        ArrayList<String> matched = EFormUtil.getFiles(dir.toFile(), ".*(rtl)$", null);

        assertThat(matched).containsExactlyInAnyOrder("Letter.RTL", "notes.rtl");
    }
}
