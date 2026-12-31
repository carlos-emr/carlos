/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** @since 2026-12-31 */
@Tag("unit")
@DisplayName("Lists that can only get shorter")
class ShrinkingListUnitTest {

    @TempDir
    private Path folder;
    private Path file;
    private ShrinkingList list;

    @BeforeEach
    void writeList() throws IOException {
        file = folder.resolve("list.txt");
        Files.write(file, List.of("# What it is about", "one", "three", "two"));
        list = new ShrinkingList(file);
    }

    @Test
    @DisplayName("should accept a list that is still true")
    void shouldAcceptList_thatIsTrue() throws IOException {
        list.compare(Set.of("three", "two", "one"));

        assertThat(file).hasContent("# What it is about\none\nthree\ntwo");
    }

    @Test
    @DisplayName("should name what is new and what is done and leave the list alone")
    void shouldNameDifferences_withoutAnOption() {
        assertThatThrownBy(() -> list.compare(Set.of("one", "two", "four"), false, false)).isInstanceOf(AssertionError.class)
                .hasMessageMatching("(?s).*New.*four.*Done.*three.*");

        assertThat(file).hasContent("# What it is about\none\nthree\ntwo");
    }

    @Test
    @DisplayName("should take off what is done when asked to shorten")
    void shouldTakeOffDoneLines_whenShortening() throws IOException {
        list.compare(Set.of("two"), true, false);

        assertThat(file).hasContent("# What it is about\ntwo");
    }

    @Test
    @DisplayName("should take nothing off while a line is new, so that it can still be recorded as another name")
    void shouldLeaveListAlone_whenShorteningWithNewLines() throws IOException {
        assertThatThrownBy(() -> list.compare(Set.of("one", "two", "four"), true, false)).isInstanceOf(AssertionError.class)
                .hasMessageMatching("(?s).*New.*" + ShrinkingList.RENAME + ".*four.*Done.*three.*");
        assertThat(file).hasContent("# What it is about\none\nthree\ntwo");

        assertThatThrownBy(() -> list.compare(Set.of("one", "two", "four"), false, true)).isInstanceOf(AssertionError.class);
        assertThat(file).hasContent("# What it is about\nfour\none\ntwo");
    }

    @Test
    @DisplayName("should fail once after renaming and say which lines took the place of which")
    void shouldReportReplacedLines_whenRenaming() throws IOException {
        assertThatThrownBy(() -> list.compare(Set.of("one", "two", "four"), false, true)).isInstanceOf(AssertionError.class)
                .hasMessageMatching("(?s).*three.*four.*").hasMessageNotContainingAny("  one", "two");
        assertThat(file).hasContent("# What it is about\nfour\none\ntwo");

        list.compare(Set.of("one", "two", "four"), false, true);
        assertThat(file).hasContent("# What it is about\nfour\none\ntwo");
    }

    @Test
    @DisplayName("should refuse to rename when more lines are new than done")
    void shouldRefuseLongerList_whenRenaming() {
        assertThatThrownBy(() -> list.compare(Set.of("one", "two", "four", "five"), true, true)).isInstanceOf(AssertionError.class)
                .hasMessageMatching("(?s).*five.*four.*");

        assertThat(file).hasContent("# What it is about\none\nthree\ntwo");
    }
}
