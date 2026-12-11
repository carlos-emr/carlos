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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link PhotoMetadata}: a photo is filed without where, when and on what it was
 * taken, its picture and rotation unchanged (#4349).
 */
@Tag("unit")
@DisplayName("PhotoMetadata")
class PhotoMetadataUnitTest {

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (byte) values[i];
        }
        return out;
    }

    private static void segment(ByteArrayOutputStream out, int marker, byte[] payload) {
        out.write(0xff);
        out.write(marker);
        out.write((payload.length + 2) >> 8);
        out.write((payload.length + 2) & 0xff);
        out.write(payload, 0, payload.length);
    }

    /** An EXIF payload (little-endian) with the orientation and a GPS pointer, as a phone writes. */
    private static byte[] exif(int orientation) {
        return bytes('E', 'x', 'i', 'f', 0, 0,
                'I', 'I', 42, 0, 8, 0, 0, 0,
                2, 0,
                0x12, 0x01, 3, 0, 1, 0, 0, 0, orientation, 0, 0, 0,
                0x25, 0x88, 4, 0, 1, 0, 0, 0, 0x26, 0, 0, 0,
                0, 0, 0, 0);
    }

    private static boolean contains(byte[] haystack, String needle) {
        return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
    }

    @Test
    @DisplayName("should drop a JPEG's EXIF, XMP, IPTC and comments, keeping its rotation, frame and scan")
    void shouldStripJpegMetadata_keepingOrientation() {
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        jpeg.write(0xff);
        jpeg.write(0xd8);
        segment(jpeg, 0xe0, "JFIF\0FAKE".getBytes(StandardCharsets.ISO_8859_1));
        segment(jpeg, 0xe1, exif(6));
        segment(jpeg, 0xe1, "http://ns.adobe.com/xap/1.0/\0<x:xmpmeta>FAKE-place</x:xmpmeta>".getBytes(StandardCharsets.ISO_8859_1));
        segment(jpeg, 0xed, "Photoshop 3.0\0FAKE-IPTC".getBytes(StandardCharsets.ISO_8859_1));
        segment(jpeg, 0xfe, "FAKE-comment".getBytes(StandardCharsets.ISO_8859_1));
        segment(jpeg, 0xc0, bytes(8, 0, 1, 0, 1, 1, 1, 0x11, 0));
        segment(jpeg, 0xda, bytes(1, 1, 0, 0, 0x3f, 0));
        jpeg.write(0x12);
        jpeg.write(0x34);
        jpeg.write(0xff);
        jpeg.write(0xd9);
        byte[] in = jpeg.toByteArray();

        byte[] out = PhotoMetadata.strip(ChartSpacePhotoPersister.ImageKind.JPEG, in);

        assertThat(contains(out, "FAKE-place")).isFalse();
        assertThat(contains(out, "FAKE-IPTC")).isFalse();
        assertThat(contains(out, "FAKE-comment")).isFalse();
        assertThat(contains(out, "JFIF")).isTrue();
        int app1 = new String(out, StandardCharsets.ISO_8859_1).indexOf("Exif");
        assertThat(PhotoMetadata.exifOrientation(out, app1, out.length - app1)).as("rotation kept").isEqualTo(6);
        assertThat(new String(out, StandardCharsets.ISO_8859_1)).endsWith(
                new String(bytes(0xff, 0xda, 0, 8, 1, 1, 0, 0, 0x3f, 0, 0x12, 0x34, 0xff, 0xd9), StandardCharsets.ISO_8859_1));
        assertThat(out.length).isLessThan(in.length);
    }

    @Test
    @DisplayName("should drop a PNG's EXIF, text and time chunks, keeping the image chunks byte for byte")
    void shouldStripPngMetadata() {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.write(bytes(0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a), 0, 8);
        for (String[] chunk : new String[][]{{"IHDR", "13-bytes-head"}, {"tEXt", "Author\0FAKE-author"},
                {"eXIf", "FAKE-exif"}, {"IDAT", "FAKE-pixels"}, {"IEND", ""}}) {
            byte[] data = chunk[1].getBytes(StandardCharsets.ISO_8859_1);
            png.write(bytes(0, 0, 0, data.length), 0, 4);
            png.write(chunk[0].getBytes(StandardCharsets.ISO_8859_1), 0, 4);
            png.write(data, 0, data.length);
            png.write(bytes(1, 2, 3, 4), 0, 4);
        }

        byte[] out = PhotoMetadata.strip(ChartSpacePhotoPersister.ImageKind.PNG, png.toByteArray());

        assertThat(contains(out, "FAKE-author")).isFalse();
        assertThat(contains(out, "FAKE-exif")).isFalse();
        assertThat(contains(out, "IHDR13-bytes-head")).isTrue();
        assertThat(contains(out, "IDATFAKE-pixels")).isTrue();
        assertThat(contains(out, "IEND")).isTrue();
    }

    @Test
    @DisplayName("should drop a WebP's EXIF and XMP chunks, clearing their flags and fixing the size")
    void shouldStripWebpMetadata() {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write("WEBP".getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        for (Object[] chunk : new Object[][]{{"VP8X", bytes(0x0c, 0, 0, 0, 0, 0, 0, 0, 0, 0)},
                {"VP8 ", "FAKE-frame".getBytes(StandardCharsets.ISO_8859_1)},
                {"EXIF", "FAKE-gps".getBytes(StandardCharsets.ISO_8859_1)},
                {"XMP ", "FAKE-xmp!".getBytes(StandardCharsets.ISO_8859_1)}}) {
            byte[] data = (byte[]) chunk[1];
            body.write(((String) chunk[0]).getBytes(StandardCharsets.ISO_8859_1), 0, 4);
            body.write(bytes(data.length, 0, 0, 0), 0, 4);
            body.write(data, 0, data.length);
            if (data.length % 2 == 1) {
                body.write(0);
            }
        }
        byte[] content = body.toByteArray();
        ByteArrayOutputStream webp = new ByteArrayOutputStream();
        webp.write("RIFF".getBytes(StandardCharsets.ISO_8859_1), 0, 4);
        webp.write(bytes(content.length & 0xff, content.length >> 8, 0, 0), 0, 4);
        webp.write(content, 0, content.length);

        byte[] out = PhotoMetadata.strip(ChartSpacePhotoPersister.ImageKind.WEBP, webp.toByteArray());

        assertThat(contains(out, "FAKE-gps")).isFalse();
        assertThat(contains(out, "FAKE-xmp")).isFalse();
        assertThat(contains(out, "FAKE-frame")).isTrue();
        assertThat((out[4] & 0xff) | ((out[5] & 0xff) << 8)).as("RIFF size").isEqualTo(out.length - 8);
        assertThat(out[20] & 0x0c).as("EXIF and XMP flags cleared").isZero();
    }

    @Test
    @DisplayName("should return an image it cannot read as expected unchanged")
    void shouldReturnUnchanged_whenUnreadable() {
        byte[] truncated = ChartSpacePhotoPersisterUnitTest.JPEG;

        assertThat(PhotoMetadata.strip(ChartSpacePhotoPersister.ImageKind.JPEG, truncated)).isSameAs(truncated);
    }
}
