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
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;

/**
 * Unit tests for {@link LabEmbeddedPdfPreviewModel}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("lab")
@DisplayName("LabEmbeddedPdfPreviewModel unit tests")
class LabEmbeddedPdfPreviewModelUnitTest {

    private static final LabPdfPreviewSettings ENABLED_10_MB =
            new LabPdfPreviewSettings(true, 10L * 1024L * 1024L);

    @Test
    void shouldBeHidden_whenDocumentIsAbsentOrNotPdfOrPreviewDisabled() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EmbeddedLabDocumentLoader.Inspection text =
                new EmbeddedLabDocumentLoader.Inspection(EmbeddedLabDocumentLoader.Status.TEXT, 100L);
        EmbeddedLabDocumentLoader.Inspection pdf =
                new EmbeddedLabDocumentLoader.Inspection(EmbeddedLabDocumentLoader.Status.PDF, 100L);
        LabPdfPreviewSettings disabled = new LabPdfPreviewSettings(false, 10L * 1024L * 1024L);

        assertThat(LabEmbeddedPdfPreviewModel.prepare(null, "/view", ENABLED_10_MB, 9, 0, request).visible())
                .isFalse();
        assertThat(LabEmbeddedPdfPreviewModel.prepare(text, "/view", ENABLED_10_MB, 9, 0, request).visible())
                .isFalse();
        assertThat(LabEmbeddedPdfPreviewModel.prepare(pdf, "/view", disabled, 9, 0, request).visible())
                .isFalse();
        assertThat(LabEmbeddedPdfPreviewModel.prepare(pdf, "/view", null, 9, 0, request).visible())
                .isFalse();
    }

    @Test
    void shouldReturnTooLargeNoticeWithoutConsumingOpenSlot_whenPdfExceedsLimit() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        long sizeBytes = 1001L * 1024L * 1024L + 1L;
        EmbeddedLabDocumentLoader.Inspection tooLarge =
                new EmbeddedLabDocumentLoader.Inspection(EmbeddedLabDocumentLoader.Status.TOO_LARGE, sizeBytes);

        LabEmbeddedPdfPreviewModel model =
                LabEmbeddedPdfPreviewModel.prepare(tooLarge, "/view?labNo=1", ENABLED_10_MB, 8, 2, request);

        assertThat(model.visible()).isTrue();
        assertThat(model.tooLarge()).isTrue();
        assertThat(model.rendersFrame()).isFalse();
        assertThat(model.open()).isFalse();
        assertThat(model.colspan()).isEqualTo(8);
        assertThat(model.sizeMb()).isEqualTo("1002");
        assertThat(model.maxMb()).isEqualTo("10");
        assertThat(model.viewHref()).isEmpty();
        assertThat(model.locale()).isNotNull().isInstanceOf(Locale.class);
    }

    @Test
    void shouldOpenOnlyFirstThreeRenderedFrames_forPreviewablePdfs() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        EmbeddedLabDocumentLoader.Inspection pdf =
                new EmbeddedLabDocumentLoader.Inspection(EmbeddedLabDocumentLoader.Status.PDF, 2048L);

        LabEmbeddedPdfPreviewModel first =
                LabEmbeddedPdfPreviewModel.prepare(pdf, "/view?n=1", ENABLED_10_MB, 9, 0, request);
        LabEmbeddedPdfPreviewModel third =
                LabEmbeddedPdfPreviewModel.prepare(pdf, "/view?n=3", ENABLED_10_MB, 9, 2, request);
        LabEmbeddedPdfPreviewModel fourth =
                LabEmbeddedPdfPreviewModel.prepare(pdf, null, ENABLED_10_MB, 9, 3, request);

        assertThat(first.visible()).isTrue();
        assertThat(first.tooLarge()).isFalse();
        assertThat(first.rendersFrame()).isTrue();
        assertThat(first.open()).isTrue();
        assertThat(first.viewHref()).isEqualTo("/view?n=1");
        assertThat(first.colspan()).isEqualTo(9);
        assertThat(third.open()).isTrue();
        assertThat(fourth.rendersFrame()).isTrue();
        assertThat(fourth.open()).isFalse();
        assertThat(fourth.viewHref()).isEmpty();
    }
}
