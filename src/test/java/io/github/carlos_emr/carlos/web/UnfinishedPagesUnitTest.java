/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.util.List;
import java.util.function.BiPredicate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("The list of unfinished pages falls file by file")
class UnfinishedPagesUnitTest {

    private static final BiPredicate<String, String> NOBODY = (from, to) -> false;
    private static final UnfinishedPages LISTED = list(
            "4 1 1 5 0 0 2 1 lab/reviews.jsp",
            "9 0 0 0 0 0 0 0 lab/other.jsp");

    private static UnfinishedPages list(String... lines) {
        return UnfinishedPages.of(List.of(lines).stream().map(line -> line.replace(' ', '\t')).toList());
    }

    @Test
    void shouldAcceptEachCountThatFell_whenNoOtherRose() {
        assertThat(LISTED.risen(LISTED, NOBODY)).isEmpty();
        assertThat(LISTED.risen(list("3 1 1 5 0 0 0 1 lab/reviews.jsp"), NOBODY)).isEmpty();
        assertThat(LISTED.risen(list(), NOBODY)).isEmpty();
    }

    @Test
    void shouldNameTheCountThatRose_whenOthersFellByMore() {
        assertThat(LISTED.risen(list("0 1 2 0 0 0 0 1 lab/reviews.jsp", "1 0 0 0 0 0 0 0 lab/other.jsp"), (from, to) -> true))
                .containsExactly("lab/reviews.jsp: inline 1 -> 2");
    }

    @Test
    void shouldRefuseANewFile_whenNobodyGaveItAnything() {
        assertThat(LISTED.risen(list("0 0 0 0 0 0 1 0 lab/new.jsp"), NOBODY)).containsExactly("lab/new.jsp: unpinned 0 -> 1");
        assertThat(LISTED.risen(list("4 1 1 5 0 0 2 1 lab/reviews.jsp", "9 0 0 0 0 0 0 0 lab/other.jsp", "0 0 0 1 0 0 0 0 js/lab/reviews.js"),
                (from, to) -> true)).containsExactly("js/lab/reviews.js: handlers 0 -> 1");
    }

    @Test
    void shouldLetANewFileHaveWhatAnotherLost_whenThatOneNamesItOrIsGone() {
        BiPredicate<String, String> page = (from, to) -> from.equals("lab/reviews.jsp");
        UnfinishedPages moved = list("4 1 0 2 0 0 2 1 lab/reviews.jsp", "9 0 0 0 0 0 0 0 lab/other.jsp", "0 0 0 3 0 0 0 0 js/lab/reviews.js");
        assertThat(LISTED.risen(moved, page)).isEmpty();
        assertThat(LISTED.risen(moved, (from, to) -> from.equals("lab/other.jsp"))).containsExactly("js/lab/reviews.js: handlers 0 -> 3");
        assertThat(LISTED.risen(list("9 0 0 0 0 0 0 0 lab/other.jsp", "4 1 1 5 0 0 2 1 lab/list.jsp"), page)).isEmpty();
    }

    @Test
    void shouldGiveAwayEachLossOnce_whenTwoFilesAreNew() {
        assertThat(LISTED.risen(list("4 1 1 2 0 0 2 1 lab/reviews.jsp", "0 0 0 2 0 0 0 0 js/a.js", "0 0 0 2 0 0 0 0 js/b.js"),
                (from, to) -> from.equals("lab/reviews.jsp"))).containsExactly("js/b.js: handlers 1 -> 2");
    }

    @Test
    void shouldAllowNothing_whenTheListIsMissing() {
        assertThat(UnfinishedPages.of(List.of()).risen(LISTED, (from, to) -> true))
                .hasSize(7).contains("lab/reviews.jsp: java 0 -> 4", "lab/other.jsp: java 0 -> 9");
    }

    @Test
    void shouldWriteWhatItReads_untilNothingIsLeft() {
        assertThat(LISTED.lines()).startsWith(UnfinishedPages.HEADER).hasSize(3);
        assertThat(UnfinishedPages.of(LISTED.lines()).lines()).isEqualTo(LISTED.lines());
        assertThat(UnfinishedPages.of(List.of()).lines()).isEmpty();
    }
}
