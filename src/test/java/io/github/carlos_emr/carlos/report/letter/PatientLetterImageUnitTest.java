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
package io.github.carlos_emr.carlos.report.letter;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.TestImages;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link PatientLetterImage}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterImage")
@Tag("unit")
@Tag("report")
class PatientLetterImageUnitTest {

    @Test
    void shouldAcceptImage_forEachSupportedFormat() {
        String pngUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(TestImages.png(2, 2));
        String jpegUri = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(TestImages.jpeg(2, 2, false));
        String gif87Uri = "data:image/gif;base64," + Base64.getEncoder().encodeToString(
                "GIF87a\u0001\u0000\u0001\u0000\u0000\u0000\u0000,".getBytes(StandardCharsets.ISO_8859_1));
        String gif89Uri = "data:image/gif;base64," + Base64.getEncoder().encodeToString(TestImages.gif(2, 2));

        assertThat(PatientLetterImage.canonicalDataUri(pngUri)).isEqualTo(pngUri);
        assertThat(PatientLetterImage.canonicalDataUri(jpegUri)).isEqualTo(jpegUri);
        assertThat(PatientLetterImage.canonicalDataUri(gif87Uri)).isEqualTo(gif87Uri);
        assertThat(PatientLetterImage.canonicalDataUri(gif89Uri)).isEqualTo(gif89Uri);
    }

    static Stream<String> refusedUris() {
        byte[] png = TestImages.png(1, 1);
        byte[] nonMultipleOfThree = java.util.Arrays.copyOf(png, png.length + (png.length % 3 == 0 ? 1 : 0));
        String pngB64 = Base64.getEncoder().encodeToString(nonMultipleOfThree);
        String unpaddedPngB64 = pngB64.replace("=", "");
        String pdfB64 = Base64.getEncoder().encodeToString("%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII));
        byte[] oversized = new byte[PatientLetterImage.MAX_IMAGE_BYTES + 1];
        oversized[0] = (byte) 0x89;
        oversized[1] = 'P';
        oversized[2] = 'N';
        oversized[3] = 'G';
        oversized[4] = 0x0D;
        oversized[5] = 0x0A;
        oversized[6] = 0x1A;
        oversized[7] = 0x0A;
        String tooBigB64 = Base64.getEncoder().encodeToString(oversized);

        return Stream.of(
                "http://example.invalid/logo.png",
                "file:///etc/passwd",
                "../images/logo.png",
                "data:image/svg+xml;base64,PHN2Zy8+",
                "data:image/webp;base64,UklGRh4AAABXRUJQVlA4",
                "data:image/png;base64," + pdfB64,
                "data:image/png;base64," + tooBigB64,
                "data:image/png;base64," + unpaddedPngB64
        );
    }

    @ParameterizedTest
    @MethodSource("refusedUris")
    void shouldRefuseImage_whenItIsNotAnEmbeddedRaster(String src) {
        assertThatThrownBy(() -> PatientLetterImage.canonicalDataUri(src))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
