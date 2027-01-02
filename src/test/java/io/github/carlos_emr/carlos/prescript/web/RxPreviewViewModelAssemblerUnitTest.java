/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link RxPreviewViewModelAssembler#parseFooterRows(String)}, verifying that
 * {@code RX_FOOTER} markup is reduced to safe table structure and plain text.
 */
@Tag("unit")
@Tag("prescript")
class RxPreviewViewModelAssemblerUnitTest {

    @Test
    @DisplayName("should return empty list when footer markup is null or blank")
    void shouldReturnEmptyList_whenFooterIsBlank() {
        assertThat(RxPreviewViewModelAssembler.parseFooterRows(null)).isEmpty();
        assertThat(RxPreviewViewModelAssembler.parseFooterRows("   ")).isEmpty();
    }

    @Test
    @DisplayName("should strip scripts, event handlers, and javascript links from footer table cells")
    void shouldStripActiveMarkup_fromFooterTableCells() {
        String raw = "<tr class=\"footerRow\" onclick=\"alert(1)\">"
                + "<td colspan=\"2\" class=\"noteCell\" onmouseover=\"evil()\">"
                + "FAKE Clinic<script>alert('xss')</script><a href=\"javascript:alert(2)\">Call</a>"
                + "</td>"
                + "<th colspan=\"abc\"><style>body{display:none}</style><b>Hours</b></th>"
                + "</tr>";

        List<RxPreviewViewModel.FooterRow> rows = RxPreviewViewModelAssembler.parseFooterRows(raw);

        assertThat(rows).hasSize(1);
        RxPreviewViewModel.FooterRow row = rows.get(0);
        assertThat(row.cssClass()).isEqualTo("footerRow");
        assertThat(row.cells()).containsExactly(
                new RxPreviewViewModel.FooterCell("2", "noteCell", "FAKE Clinic Call"),
                new RxPreviewViewModel.FooterCell("", "", "Hours"));
    }

    @Test
    @DisplayName("should fall back to plain text wrapped in a two-column row when no table rows exist")
    void shouldFallbackToPlainText_whenFooterHasNoTableRows() {
        String raw = "<b>FAKE Footer</b><script>alert(1)</script><img src=x onerror=alert(2)>";

        List<RxPreviewViewModel.FooterRow> rows = RxPreviewViewModelAssembler.parseFooterRows(raw);

        assertThat(rows).containsExactly(
                new RxPreviewViewModel.FooterRow(
                        "",
                        List.of(new RxPreviewViewModel.FooterCell("2", "", "FAKE Footer"))));
    }
}
