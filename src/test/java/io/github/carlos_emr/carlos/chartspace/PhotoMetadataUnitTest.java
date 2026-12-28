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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import io.github.carlos_emr.carlos.chartspace.ChartSpacePhotoPersister.ImageKind;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePhotoPersister.MetadataNotRemovedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;

/**
 * Unit tests for {@link PhotoMetadata}: a photo is filed without where, when and on what it was
 * taken, its picture and rotation unchanged (#4349), and a photo whose metadata cannot be removed
 * is refused rather than filed as it came.
 */
@Tag("unit")
@DisplayName("PhotoMetadata")
class PhotoMetadataUnitTest {

    private static final byte[] FRAME = bytes(8, 0, 1, 0, 1, 1, 1, 0x11, 0);
    private static final byte[] SCAN_HEADER = bytes(1, 1, 0, 0, 0x3f, 0);

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (byte) values[i];
        }
        return out;
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static void segment(ByteArrayOutputStream out, int marker, byte[] payload) {
        out.write(0xff);
        out.write(marker);
        out.write((payload.length + 2) >> 8);
        out.write((payload.length + 2) & 0xff);
        out.write(payload, 0, payload.length);
    }

    private static void raw(ByteArrayOutputStream out, int... values) {
        byte[] data = bytes(values);
        out.write(data, 0, data.length);
    }

    private static ByteArrayOutputStream startOfImage() {
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        raw(jpeg, 0xff, 0xd8);
        return jpeg;
    }

    /**
     * An EXIF payload (little-endian) as a phone writes it: IFD0 with the orientation and a pointer
     * to a real GPS sub-IFD, which holds a latitude reference and a processing method whose text is
     * {@code FAKE-gps-location}.
     */
    private static byte[] exif(int orientation) {
        return bytes('E', 'x', 'i', 'f', 0, 0,
                // TIFF header: little-endian, IFD0 at 8
                'I', 'I', 42, 0, 8, 0, 0, 0,
                // IFD0 (8..38): two entries, then no next IFD
                2, 0,
                0x12, 0x01, 3, 0, 1, 0, 0, 0, orientation, 0, 0, 0,
                0x25, 0x88, 4, 0, 1, 0, 0, 0, 38, 0, 0, 0,
                0, 0, 0, 0,
                // GPS IFD (38..68): latitude ref "N", processing method (17 bytes at 68)
                2, 0,
                0x01, 0x00, 2, 0, 2, 0, 0, 0, 'N', 0, 0, 0,
                0x1b, 0x00, 7, 0, 17, 0, 0, 0, 68, 0, 0, 0,
                0, 0, 0, 0,
                'F', 'A', 'K', 'E', '-', 'g', 'p', 's', '-', 'l', 'o', 'c', 'a', 't', 'i', 'o', 'n');
    }

    /** A JFIF APP0 payload: identifier, version 1.01, no units, 1:1 density, then the thumbnail size. */
    private static byte[] jfif(int thumbnailWidth, int thumbnailHeight) {
        return bytes('J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, thumbnailWidth, thumbnailHeight);
    }

    /** An Adobe APP14 payload: identifier, DCT encode version 100, no flags, YCbCr colour transform. */
    private static byte[] adobe() {
        return bytes('A', 'd', 'o', 'b', 'e', 0, 100, 0, 0, 0, 0, 1);
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] out = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, out, first.length, second.length);
        return out;
    }

    private static boolean contains(byte[] haystack, String needle) {
        return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
    }

    private static int count(byte[] haystack, String needle) {
        String text = new String(haystack, StandardCharsets.ISO_8859_1);
        int found = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) {
            found++;
        }
        return found;
    }

    private static byte[] strip(ImageKind kind, byte[] in) throws MetadataNotRemovedException {
        return PhotoMetadata.strip(kind, in);
    }

    @Test
    @DisplayName("should drop a JPEG's EXIF (GPS included), XMP, IPTC and comments, keeping only its rotation, frame and scan")
    void shouldStripJpegMetadata_keepingOrientation() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xe0, jfif(0, 0));
        segment(jpeg, 0xe1, exif(6));
        segment(jpeg, 0xe1, ascii("http://ns.adobe.com/xap/1.0/\0<x:xmpmeta>FAKE-place</x:xmpmeta>"));
        segment(jpeg, 0xed, ascii("Photoshop 3.0\0FAKE-IPTC"));
        segment(jpeg, 0xfe, ascii("FAKE-comment"));
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0x34, 0xff, 0xd9);
        byte[] in = jpeg.toByteArray();
        int inApp1 = new String(in, StandardCharsets.ISO_8859_1).indexOf("Exif");
        assertThat(PhotoMetadata.exifOrientation(in, inApp1, exif(6).length)).as("fixture rotation").isEqualTo(6);
        assertThat(contains(in, "FAKE-gps-location")).as("fixture GPS").isTrue();

        byte[] out = strip(ImageKind.JPEG, in);

        assertThat(contains(out, "FAKE-gps-location")).as("GPS gone").isFalse();
        assertThat(contains(out, "FAKE-place")).isFalse();
        assertThat(contains(out, "FAKE-IPTC")).isFalse();
        assertThat(contains(out, "FAKE-comment")).isFalse();
        assertThat(contains(out, "JFIF")).isTrue();
        assertThat(count(out, "Exif")).as("one EXIF segment, written back").isEqualTo(1);
        int app1 = new String(out, StandardCharsets.ISO_8859_1).indexOf("Exif");
        int app1Length = ((out[app1 - 2] & 0xff) << 8) | (out[app1 - 1] & 0xff);
        assertThat(app1Length).as("only the orientation entry, no GPS pointer").isEqualTo(34);
        assertThat(PhotoMetadata.exifOrientation(out, app1, app1Length - 2)).as("rotation kept").isEqualTo(6);
        assertThat(new String(out, StandardCharsets.ISO_8859_1)).endsWith(
                new String(bytes(0xff, 0xda, 0, 8, 1, 1, 0, 0, 0x3f, 0, 0x12, 0x34, 0xff, 0xd9), StandardCharsets.ISO_8859_1));
    }

    @Test
    @DisplayName("should keep a JPEG's ICC profile and Adobe segment, dropping other application segments")
    void shouldKeepColourSegments_whileDroppingOtherApplicationSegments() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xe2, ascii("ICC_PROFILE\0\1\1FAKE-icc"));
        segment(jpeg, 0xe2, ascii("MPF\0FAKE-multi-picture"));
        segment(jpeg, 0xec, ascii("Ducky\0FAKE-vendor"));
        segment(jpeg, 0xee, adobe());
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        assertThat(contains(out, "FAKE-icc")).isTrue();
        ByteArrayOutputStream adobeSegment = new ByteArrayOutputStream();
        segment(adobeSegment, 0xee, adobe());
        assertThat(contains(out, new String(adobeSegment.toByteArray(), StandardCharsets.ISO_8859_1)))
                .as("Adobe segment kept byte for byte").isTrue();
        assertThat(contains(out, "FAKE-multi-picture")).isFalse();
        assertThat(contains(out, "FAKE-vendor")).isFalse();
    }

    @Test
    @DisplayName("should skip 0xFF fill bytes before JPEG markers and still drop the metadata after them")
    void shouldStripJpegMetadata_afterFillBytes() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        raw(jpeg, 0xff, 0xff);
        segment(jpeg, 0xe1, exif(1));
        raw(jpeg, 0xff);
        segment(jpeg, 0xfe, ascii("FAKE-comment"));
        raw(jpeg, 0xff, 0xff, 0xff);
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        assertThat(contains(out, "FAKE-gps-location")).isFalse();
        assertThat(contains(out, "FAKE-comment")).isFalse();
        ByteArrayOutputStream expected = startOfImage();
        segment(expected, 0xc0, FRAME);
        segment(expected, 0xda, SCAN_HEADER);
        raw(expected, 0x12, 0xff, 0xd9);
        assertThat(out).as("fill bytes dropped, image segments and scan kept").isEqualTo(expected.toByteArray());
    }

    @Test
    @DisplayName("should keep standalone JPEG markers, stuffed bytes and restart markers as they are")
    void shouldKeepEntropyCodedData_withStuffedBytesAndRestartMarkers() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        raw(jpeg, 0xff, 0x01); // TEM: no length field
        segment(jpeg, 0xdd, bytes(0, 1)); // restart interval
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0x00, 0x34, 0xff, 0xd0, 0x56, 0xff, 0xd7, 0x78, 0xff, 0xd9);
        byte[] in = jpeg.toByteArray();

        assertThat(strip(ImageKind.JPEG, in)).isEqualTo(in);
    }

    @Test
    @DisplayName("should drop JPEG metadata that appears between scans and before the end of image")
    void shouldStripJpegMetadata_betweenScans() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xc2, FRAME); // progressive
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x11, 0xff, 0x00, 0x22);
        segment(jpeg, 0xe1, ascii("http://ns.adobe.com/xap/1.0/\0FAKE-between-scans"));
        segment(jpeg, 0xfe, ascii("FAKE-late-comment"));
        segment(jpeg, 0xc4, bytes(0x10, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x33, 0xff, 0xd1, 0x44);
        segment(jpeg, 0xe1, exif(3));
        raw(jpeg, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        assertThat(contains(out, "FAKE-between-scans")).isFalse();
        assertThat(contains(out, "FAKE-late-comment")).isFalse();
        assertThat(contains(out, "FAKE-gps-location")).isFalse();
        assertThat(contains(out, new String(bytes(0x11, 0xff, 0x00, 0x22), StandardCharsets.ISO_8859_1))).as("first scan").isTrue();
        assertThat(contains(out, new String(bytes(0x33, 0xff, 0xd1, 0x44, 0xff, 0xd9), StandardCharsets.ISO_8859_1))).as("second scan").isTrue();
        assertThat(count(out, new String(bytes(0xff, 0xda), StandardCharsets.ISO_8859_1))).isEqualTo(2);
    }

    @Test
    @DisplayName("should drop anything after a JPEG's end of image, such as an appended image with its own EXIF")
    void shouldDropTrailingData_afterJpegEndOfImage() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);
        byte[] image = jpeg.toByteArray();
        raw(jpeg, 0xff, 0xd8);
        segment(jpeg, 0xe1, exif(1));
        jpeg.write(ascii("FAKE-trailer"), 0, 12);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        assertThat(out).isEqualTo(image);
    }

    @Test
    @DisplayName("should read no orientation from an EXIF IFD offset outside its segment, and still drop the segment")
    void shouldReturnNoOrientation_whenExifIfdOffsetIsOutOfRange() throws Exception {
        byte[] malformed = bytes('E', 'x', 'i', 'f', 0, 0, 'I', 'I', 42, 0, 0xf0, 0xff, 0xff, 0x7f,
                'F', 'A', 'K', 'E', '-', 'e', 'x', 'i', 'f');
        byte[] negative = bytes('E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0xff, 0xff, 0xff, 0xf0, 0, 0);
        byte[] atEnd = bytes('E', 'x', 'i', 'f', 0, 0, 'I', 'I', 42, 0, 8, 0, 0, 0);
        assertThat(PhotoMetadata.exifOrientation(malformed, 0, malformed.length)).isZero();
        assertThat(PhotoMetadata.exifOrientation(negative, 0, negative.length)).isZero();
        assertThat(PhotoMetadata.exifOrientation(atEnd, 0, atEnd.length)).isZero();
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xe1, malformed);
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        assertThat(contains(out, "FAKE-exif")).isFalse();
        assertThat(contains(out, "Exif")).as("no rotation to write back").isFalse();
    }

    @Test
    @DisplayName("should refuse a JPEG whose structure cannot be walked, never returning its original bytes")
    void shouldRefuseJpeg_whenStructureIsUnreadable() {
        ByteArrayOutputStream overlong = startOfImage();
        raw(overlong, 0xff, 0xe1, 0x7f, 0xff);
        overlong.write(exif(1), 0, exif(1).length);
        ByteArrayOutputStream noEnd = startOfImage();
        segment(noEnd, 0xe1, exif(1));
        segment(noEnd, 0xc0, FRAME);
        segment(noEnd, 0xda, SCAN_HEADER);
        raw(noEnd, 0x12, 0x34);
        ByteArrayOutputStream garbage = startOfImage();
        segment(garbage, 0xe1, exif(1));
        garbage.write(ascii("FAKE-junk"), 0, 9);

        for (byte[] unreadable : new byte[][] {ChartSpacePhotoPersisterUnitTest.JPEG, overlong.toByteArray(),
                noEnd.toByteArray(), garbage.toByteArray()}) {
            assertThatThrownBy(() -> strip(ImageKind.JPEG, unreadable))
                    .isInstanceOf(MetadataNotRemovedException.class)
                    .hasMessage("The metadata of a JPEG photo could not be removed");
        }
    }

    private static byte[] png(String[][] chunks) {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.write(bytes(0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a), 0, 8);
        for (String[] chunk : chunks) {
            byte[] data = ascii(chunk[1]);
            png.write(bytes(0, 0, 0, data.length), 0, 4);
            png.write(ascii(chunk[0]), 0, 4);
            png.write(data, 0, data.length);
            png.write(bytes(1, 2, 3, 4), 0, 4);
        }
        return png.toByteArray();
    }

    @Test
    @DisplayName("should drop a PNG's EXIF, text and time chunks, keeping the image chunks byte for byte")
    void shouldStripPngMetadata_keepingImageChunks() throws Exception {
        byte[] in = png(new String[][] {{"IHDR", "13-bytes-head"}, {"tEXt", "Author\0FAKE-author"},
                {"eXIf", "FAKE-exif"}, {"IDAT", "FAKE-pixels"}, {"IEND", ""}});
        byte[] trailing = Arrays.copyOf(in, in.length + 12);
        System.arraycopy(ascii("FAKE-trailer"), 0, trailing, in.length, 12);

        byte[] out = strip(ImageKind.PNG, trailing);

        assertThat(contains(out, "FAKE-author")).isFalse();
        assertThat(contains(out, "FAKE-exif")).isFalse();
        assertThat(contains(out, "FAKE-trailer")).as("data after IEND dropped").isFalse();
        assertThat(contains(out, "IHDR13-bytes-head")).isTrue();
        assertThat(contains(out, "IDATFAKE-pixels")).isTrue();
        assertThat(contains(out, "IEND")).isTrue();
    }

    @Test
    @DisplayName("should keep a PNG's colour and animation chunks, dropping provenance, named palettes and chunks it does not know")
    void shouldKeepOnlyKnownPngChunks_droppingUnknownAncillaryChunks() throws Exception {
        String[][] kept = {{"IHDR", "13-bytes-head"}, {"iCCP", "FAKE-icc"}, {"sRGB", "0"}, {"pHYs", "FAKE-density"},
            {"acTL", "FAKE-animation"}, {"fcTL", "FAKE-frame-control"}, {"IDAT", "FAKE-pixels"},
            {"fdAT", "FAKE-frame-pixels"}, {"IEND", ""}};
        byte[] in = png(new String[][] {kept[0], kept[1], {"caBX", "FAKE-c2pa-manifest"}, kept[2], kept[3],
            {"sPLT", "FAKE-palette-name"}, kept[4], kept[5], {"vpAg", "FAKE-vendor"}, kept[6], {"prVt", "FAKE-private"},
            kept[7], {"iDOT", "FAKE-apple"}, kept[8]});

        assertThat(strip(ImageKind.PNG, in)).isEqualTo(png(kept));
    }

    @Test
    @DisplayName("should refuse a PNG holding a critical chunk it does not know, or a chunk type that is not four letters")
    void shouldRefusePng_whenChunkIsUnknownCriticalOrNotLetters() {
        String[][] unknownCritical = {{"IHDR", "13-bytes-head"}, {"FAKE", "FAKE-critical"}, {"IDAT", "FAKE-pixels"}, {"IEND", ""}};
        assertThatThrownBy(() -> strip(ImageKind.PNG, png(unknownCritical))).as("unknown critical chunk")
                .isInstanceOf(MetadataNotRemovedException.class);
        for (String type : new String[] {"eX1f", "tEX ", "tEX@", "tEX[", "tEX`", "tEX{", "t\u00c9Xt"}) {
            String[][] chunks = {{"IHDR", "13-bytes-head"}, {type, "FAKE-text"}, {"IEND", ""}};
            assertThatThrownBy(() -> strip(ImageKind.PNG, png(chunks))).as(type)
                    .isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    @Test
    @DisplayName("should refuse a PNG that does not reach IEND intact")
    void shouldRefusePng_whenStructureIsUnreadable() {
        byte[] noEnd = png(new String[][] {{"IHDR", "13-bytes-head"}, {"eXIf", "FAKE-exif"}});
        byte[] overlong = png(new String[][] {{"IHDR", "13-bytes-head"}, {"eXIf", "FAKE-exif"}, {"IEND", ""}});
        overlong[8 + 25 + 3] = 0x7f; // the eXIf chunk claims more bytes than the file has

        for (byte[] unreadable : new byte[][] {ChartSpacePhotoPersisterUnitTest.PNG_HEADER_ONLY, noEnd, overlong}) {
            assertThatThrownBy(() -> strip(ImageKind.PNG, unreadable)).isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    /** RIFF chunks as a WebP holds them: type, little-endian length, data, a pad byte to even length. */
    private static byte[] riffChunks(Object[][] chunks) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Object[] chunk : chunks) {
            byte[] data = (byte[]) chunk[1];
            body.write(ascii((String) chunk[0]), 0, 4);
            body.write(bytes(data.length, 0, 0, 0), 0, 4);
            body.write(data, 0, data.length);
            if (data.length % 2 == 1) {
                body.write(0);
            }
        }
        return body.toByteArray();
    }

    private static byte[] webp(Object[][] chunks, int extraSize) {
        byte[] content = concat(ascii("WEBP"), riffChunks(chunks));
        int size = content.length + extraSize;
        ByteArrayOutputStream webp = new ByteArrayOutputStream();
        webp.write(ascii("RIFF"), 0, 4);
        webp.write(bytes(size & 0xff, size >> 8, 0, 0), 0, 4);
        webp.write(content, 0, content.length);
        return webp.toByteArray();
    }

    private static final Object[][] WEBP_CHUNKS = {{"VP8X", bytes(0x0c, 0, 0, 0, 0, 0, 0, 0, 0, 0)},
        {"VP8 ", ascii("FAKE-frame")}, {"EXIF", ascii("FAKE-gps")}, {"XMP ", ascii("FAKE-xmp!")}};

    @Test
    @DisplayName("should drop a WebP's EXIF and XMP chunks, clearing their flags and fixing the size")
    void shouldStripWebpMetadata_clearingFlagsAndFixingSize() throws Exception {
        byte[] in = webp(WEBP_CHUNKS, 0);
        byte[] trailing = Arrays.copyOf(in, in.length + 12);
        System.arraycopy(ascii("FAKE-trailer"), 0, trailing, in.length, 12);

        byte[] out = strip(ImageKind.WEBP, trailing);

        assertThat(contains(out, "FAKE-gps")).isFalse();
        assertThat(contains(out, "FAKE-xmp")).isFalse();
        assertThat(contains(out, "FAKE-trailer")).as("data after the RIFF size dropped").isFalse();
        assertThat(contains(out, "FAKE-frame")).isTrue();
        assertThat((out[4] & 0xff) | ((out[5] & 0xff) << 8)).as("RIFF size").isEqualTo(out.length - 8);
        assertThat(out[20] & 0x0c).as("EXIF and XMP flags cleared").isZero();
    }

    /** An animation frame's fixed header: offsets, size, duration and flags (16 bytes). */
    private static final byte[] FRAME_HEADER = ascii("FAKE-frame-head!");

    @Test
    @DisplayName("should drop WebP chunks it does not know, inside an animation frame too, keeping the frame's header and image")
    void shouldDropUnknownWebpChunks_insideAndOutsideAnimationFrames() throws Exception {
        Object[] alpha = {"ALPH", ascii("FAKE-alpha")};
        Object[] frameImage = {"VP8 ", ascii("FAKE-frame")};
        byte[] frame = concat(FRAME_HEADER, riffChunks(new Object[][] {alpha, {"XMP ", ascii("FAKE-xmp-in-frame")},
            frameImage, {"FAKE", ascii("FAKE-unknown-in-frame")}, {"ANMF", concat(FRAME_HEADER, ascii("FAKE"))}}));
        Object[] icc = {"ICCP", ascii("FAKE-icc")};
        Object[] animation = {"ANIM", bytes(0, 0, 0, 0, 0, 0)};
        // VP8X flags: ICC, alpha, EXIF, XMP and animation
        byte[] in = webp(new Object[][] {{"VP8X", bytes(0x3e, 0, 0, 0, 0, 0, 0, 0, 0, 0)}, icc, animation,
            {"C2PA", ascii("FAKE-c2pa")}, {"ANMF", frame}, {"EXIF", ascii("FAKE-gps")}, {"FAKE", ascii("FAKE-unknown")}}, 0);

        byte[] out = strip(ImageKind.WEBP, in);

        byte[] keptFrame = concat(FRAME_HEADER, riffChunks(new Object[][] {alpha, frameImage}));
        assertThat(out).isEqualTo(webp(new Object[][] {{"VP8X", bytes(0x32, 0, 0, 0, 0, 0, 0, 0, 0, 0)}, icc,
            animation, {"ANMF", keptFrame}}, 0));
    }

    @Test
    @DisplayName("should refuse a WebP animation frame shorter than its header, or whose chunks do not fill it exactly")
    void shouldRefuseWebpFrame_whenStructureIsUnreadable() {
        byte[] image = riffChunks(new Object[][] {{"VP8 ", ascii("FAKE-frame")}});
        byte[][] frames = {ascii("FAKE-short"), concat(FRAME_HEADER, ascii("VP8 ")),
            concat(concat(FRAME_HEADER, image), bytes(0))};
        for (byte[] frame : frames) {
            byte[] in = webp(new Object[][] {{"VP8X", bytes(0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0)}, {"ANMF", frame}}, 0);
            assertThatThrownBy(() -> strip(ImageKind.WEBP, in)).as("frame of " + frame.length + " bytes")
                    .isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    @Test
    @DisplayName("should refuse a WebP whose chunks do not fill its RIFF size exactly")
    void shouldRefuseWebp_whenStructureIsUnreadable() {
        byte[] sizePastEnd = webp(WEBP_CHUNKS, 8);
        byte[] chunkPastSize = webp(WEBP_CHUNKS, -4);
        byte[] partialChunk = webp(new Object[][] {{"VP8 ", ascii("FAKE-frame")}}, 4);
        partialChunk = Arrays.copyOf(partialChunk, partialChunk.length + 4);

        for (byte[] unreadable : new byte[][] {ChartSpacePhotoPersisterUnitTest.WEBP, sizePastEnd, chunkPastSize, partialChunk}) {
            assertThatThrownBy(() -> strip(ImageKind.WEBP, unreadable)).isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    /** The orientation-only APP1 segment {@link PhotoMetadata} writes back: big-endian TIFF, one entry. */
    private static void orientationSegment(ByteArrayOutputStream out, int orientation) {
        segment(out, 0xe1, bytes('E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1,
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation, 0, 0, 0, 0, 0, 0));
    }

    /** A little-endian EXIF payload whose IFD0 declares {@code declared} entries and holds one. */
    private static byte[] littleExif(int ifdOffset, int declared, int tag, int value) {
        return bytes('E', 'x', 'i', 'f', 0, 0, 'I', 'I', 42, 0, ifdOffset, 0, 0, 0,
                declared, 0, tag & 0xff, tag >> 8, 3, 0, 1, 0, 0, 0, value, 0, 0, 0, 0, 0, 0, 0);
    }

    /** As {@link #littleExif}, big-endian ("MM"). */
    private static byte[] bigExif(int tag, int value) {
        return bytes('E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8,
                0, 1, tag >> 8, tag & 0xff, 0, 3, 0, 0, 0, 1, 0, value, 0, 0, 0, 0, 0, 0);
    }

    private static int orientation(byte[] payload) {
        return PhotoMetadata.exifOrientation(payload, 0, payload.length);
    }

    @Test
    @DisplayName("should write the rotation back just before the frame, after the table segments, keeping the first EXIF's")
    void shouldWriteOrientationBeforeFrame_afterTableSegments() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xe1, exif(6));
        segment(jpeg, 0xe1, exif(3)); // a second EXIF block: its rotation is not the photo's
        segment(jpeg, 0xdb, bytes(0, 1, 2)); // quantisation table
        segment(jpeg, 0xc4, bytes(0x10, 3)); // Huffman table: 0xC4 is not a frame
        segment(jpeg, 0xcc, bytes(0, 1)); // arithmetic conditioning: 0xCC is not a frame
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xe1, exif(8)); // after the rotation was written: dropped, rotation unchanged
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        ByteArrayOutputStream expected = startOfImage();
        segment(expected, 0xdb, bytes(0, 1, 2));
        segment(expected, 0xc4, bytes(0x10, 3));
        segment(expected, 0xcc, bytes(0, 1));
        orientationSegment(expected, 6);
        segment(expected, 0xc0, FRAME);
        segment(expected, 0xda, SCAN_HEADER);
        raw(expected, 0x12, 0xff, 0xd9);
        assertThat(out).isEqualTo(expected.toByteArray());
        assertThat(contains(out, "FAKE-gps-location")).isFalse();
    }

    @Test
    @DisplayName("should write the rotation back before the scan of a JPEG with no frame segment before it")
    void shouldWriteOrientationBeforeScan_whenNoFrameComesFirst() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xe1, exif(8));
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        ByteArrayOutputStream expected = startOfImage();
        orientationSegment(expected, 8);
        segment(expected, 0xda, SCAN_HEADER);
        raw(expected, 0x12, 0xff, 0xd9);
        assertThat(strip(ImageKind.JPEG, jpeg.toByteArray())).isEqualTo(expected.toByteArray());
    }

    @Test
    @DisplayName("should cut an Adobe APP14 to its fixed fields, keeping a shorter one as it is")
    void shouldCutAdobeToFixedFields_whenApp14CarriesExtraPayload() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xee, concat(adobe(), ascii("FAKE-app14-payload")));
        segment(jpeg, 0xee, ascii("Adobe\0d"));
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        ByteArrayOutputStream expected = startOfImage();
        segment(expected, 0xee, adobe());
        segment(expected, 0xee, ascii("Adobe\0d"));
        segment(expected, 0xc0, FRAME);
        segment(expected, 0xda, SCAN_HEADER);
        raw(expected, 0x12, 0xff, 0xd9);
        assertThat(out).isEqualTo(expected.toByteArray());
    }

    @Test
    @DisplayName("should keep a restart marker outside a scan, and drop an Adobe-less APP14 and a too-short APP2")
    void shouldKeepImageMarkers_whileDroppingUnrecognisedColourSegments() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        raw(jpeg, 0xff, 0xd3); // a restart marker between segments: standalone, kept
        segment(jpeg, 0xee, ascii("FAKE-app14"));
        segment(jpeg, 0xe2, ascii("ICC"));
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        ByteArrayOutputStream expected = startOfImage();
        raw(expected, 0xff, 0xd3);
        segment(expected, 0xc0, FRAME);
        segment(expected, 0xda, SCAN_HEADER);
        raw(expected, 0x12, 0xff, 0xd9);
        assertThat(out).isEqualTo(expected.toByteArray());
    }

    @Test
    @DisplayName("should refuse a JPEG at each malformed marker, segment length or scan end")
    void shouldRefuseJpeg_forEachMalformedMarker() {
        ByteArrayOutputStream scanEndsInFill = startOfImage();
        segment(scanEndsInFill, 0xc0, FRAME);
        segment(scanEndsInFill, 0xda, SCAN_HEADER);
        raw(scanEndsInFill, 0x12, 0xff, 0xff);
        byte[][] unreadable = {
            bytes(0xff, 0xd8), // too short to hold a marker
            bytes(0x00, 0xd8, 0xff, 0xd9), // no 0xFF before the start of image
            bytes(0xff, 0xd9, 0xff, 0xd9), // starts with the end of image
            bytes(0xff, 0xd8, 0xff, 0xfe, 0, 2), // a comment, then the file ends where a marker is due
            bytes(0xff, 0xd8, 0xff, 0xff), // fill bytes up to the end
            bytes(0xff, 0xd8, 0xff, 0x00, 0xff, 0xd9), // a stuffed zero outside a scan
            bytes(0xff, 0xd8, 0xff, 0xd8, 0xff, 0xd9), // a second start of image
            bytes(0xff, 0xd8, 0xff, 0xc0, 0), // the segment length is cut off
            bytes(0xff, 0xd8, 0xff, 0xc0, 0, 1, 0xff, 0xd9), // a length shorter than its own field
            scanEndsInFill.toByteArray()}; // the scan's data ends in fill bytes, with no marker
        for (byte[] jpeg : unreadable) {
            assertThatThrownBy(() -> strip(ImageKind.JPEG, jpeg))
                    .as(Arrays.toString(jpeg))
                    .isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    @Test
    @DisplayName("should read the orientation only from a well-formed EXIF IFD, in either byte order")
    void shouldReadOrientation_onlyFromWellFormedExif() {
        assertThat(orientation(littleExif(8, 1, 0x0112, 6))).as("little-endian").isEqualTo(6);
        assertThat(orientation(bigExif(0x0112, 8))).as("big-endian").isEqualTo(8);

        byte[] valid = littleExif(8, 1, 0x0112, 6);
        assertThat(PhotoMetadata.exifOrientation(valid, -1, valid.length)).as("negative start").isZero();
        assertThat(PhotoMetadata.exifOrientation(valid, 0, 13)).as("shorter than a TIFF header").isZero();
        assertThat(PhotoMetadata.exifOrientation(valid, 0, valid.length + 1)).as("past the end").isZero();
        assertThat(orientation(ascii("http://ns.adobe.com/xap/1.0/\0FAKE"))).as("XMP, not EXIF").isZero();
        for (String order : new String[]{"IM", "MI", "XX"}) {
            byte[] mixed = valid.clone();
            mixed[6] = (byte) order.charAt(0);
            mixed[7] = (byte) order.charAt(1);
            assertThat(orientation(mixed)).as("byte order " + order).isZero();
        }
        assertThat(orientation(littleExif(4, 1, 0x0112, 6))).as("IFD inside the TIFF header").isZero();
        assertThat(orientation(littleExif(8, 0, 0x0112, 6))).as("no entries").isZero();
        assertThat(orientation(littleExif(8, 2, 0x0100, 6))).as("a second entry past the end").isZero();
        assertThat(orientation(littleExif(8, 1, 0x0100, 6))).as("no orientation tag").isZero();
        assertThat(orientation(littleExif(8, 1, 0x0112, 0))).as("orientation 0").isZero();
        assertThat(orientation(littleExif(8, 1, 0x0112, 9))).as("orientation 9").isZero();
    }

    @Test
    @DisplayName("should refuse a PNG that is too short, has another signature or a negative chunk length")
    void shouldRefusePng_forBadSignatureOrLength() {
        byte[] negative = bytes(0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0x80, 0, 0, 0, 'I', 'H', 'D', 'R', 1, 2, 3, 4);
        for (byte[] png : new byte[][]{bytes(0x89, 'P', 'N'), ascii("FAKE-not-a-png"), negative}) {
            assertThatThrownBy(() -> strip(ImageKind.PNG, png))
                    .as(Arrays.toString(png))
                    .isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    @Test
    @DisplayName("should refuse a WebP whose RIFF or WEBP tag is wrong, that is too short, or that holds no chunk")
    void shouldRefuseWebp_forBadHeaderOrNoChunks() {
        byte[] valid = webp(WEBP_CHUNKS, 0);
        for (int at : new int[]{0, 1, 2, 3, 8, 9, 10, 11}) {
            byte[] wrong = valid.clone();
            wrong[at] = 'x';
            assertThatThrownBy(() -> strip(ImageKind.WEBP, wrong)).as("byte " + at)
                    .isInstanceOf(MetadataNotRemovedException.class);
        }
        assertThatThrownBy(() -> strip(ImageKind.WEBP, Arrays.copyOf(valid, 19))).as("shorter than a header")
                .isInstanceOf(MetadataNotRemovedException.class);
        byte[] noChunks = new byte[20];
        System.arraycopy(ascii("RIFF"), 0, noChunks, 0, 4);
        noChunks[4] = 4; // the RIFF size covers "WEBP" only
        System.arraycopy(ascii("WEBPFAKE-pad"), 0, noChunks, 8, 12);
        assertThatThrownBy(() -> strip(ImageKind.WEBP, noChunks)).as("no chunks")
                .isInstanceOf(MetadataNotRemovedException.class);
    }

    @Test
    @DisplayName("should refuse a WebP whose VP8X or ANIM chunk does not match its fixed RFC 9649 length")
    void shouldRefuseWebp_whenVp8xOrAnimLengthIsOutOfSpec() {
        byte[] emptyVp8x = webp(new Object[][] {{"VP8X", bytes()}, {"VP8 ", ascii("FAKE-frame")}}, 0);
        byte[] oversizedVp8x = webp(new Object[][] {{"VP8X", concat(bytes(0x0c, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            ascii("FAKE"))}, {"VP8 ", ascii("FAKE-frame")}}, 0);
        byte[] shortAnim = webp(new Object[][] {{"VP8X", bytes(0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0)},
            {"ANIM", bytes(0, 0, 0, 0)}, {"VP8 ", ascii("FAKE-frame")}}, 0);
        byte[] oversizedAnim = webp(new Object[][] {{"VP8X", bytes(0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0)},
            {"ANIM", concat(bytes(0, 0, 0, 0, 0, 0), ascii("FAKE"))}, {"VP8 ", ascii("FAKE-frame")}}, 0);

        for (byte[] bad : new byte[][] {emptyVp8x, oversizedVp8x, shortAnim, oversizedAnim}) {
            assertThatThrownBy(() -> strip(ImageKind.WEBP, bad)).isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    @Test
    @DisplayName("should refuse a WebP animation frame that holds no image chunks")
    void shouldRefuseWebpFrame_whenItHoldsNoImageChunks() {
        byte[] headerOnly = webp(new Object[][] {{"VP8X", bytes(0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0)},
            {"ANMF", FRAME_HEADER}}, 0);
        byte[] metadataOnly = webp(new Object[][] {{"VP8X", bytes(0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0)},
            {"ANMF", concat(FRAME_HEADER, riffChunks(new Object[][] {{"XMP ", ascii("FAKE-xmp")}}))}}, 0);

        for (byte[] bad : new byte[][] {headerOnly, metadataOnly}) {
            assertThatThrownBy(() -> strip(ImageKind.WEBP, bad)).isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    @Test
    @DisplayName("should keep known JPEG coding markers (DHT, DAC, DQT, DRI) and refuse unknown reserved markers")
    void shouldRefuseJpeg_whenReservedMarkerAppears() throws Exception {
        ByteArrayOutputStream valid = startOfImage();
        segment(valid, 0xdb, bytes(0, 1, 2)); // DQT
        segment(valid, 0xc4, bytes(0, 1)); // DHT
        segment(valid, 0xcc, bytes(0, 1)); // DAC
        segment(valid, 0xdd, bytes(0, 4)); // DRI
        segment(valid, 0xc0, FRAME);
        segment(valid, 0xda, SCAN_HEADER);
        raw(valid, 0x12, 0xff, 0xd9);
        assertThat(strip(ImageKind.JPEG, valid.toByteArray())).isEqualTo(valid.toByteArray());

        for (int reserved : new int[] {0x02, 0xc8, 0xf0, 0xfd}) {
            ByteArrayOutputStream bad = startOfImage();
            segment(bad, reserved, ascii("FAKE-hidden"));
            segment(bad, 0xc0, FRAME);
            segment(bad, 0xda, SCAN_HEADER);
            raw(bad, 0x12, 0xff, 0xd9);
            assertThatThrownBy(() -> strip(ImageKind.JPEG, bad.toByteArray()))
                    .as("reserved marker 0x%02x", reserved)
                    .isInstanceOf(MetadataNotRemovedException.class);
        }
    }

    @Test
    @DisplayName("should cut a JFIF APP0 to its fixed fields, dropping its thumbnail and any extra payload")
    void shouldCutJfifToFixedFields_whenApp0CarriesThumbnailAndExtraPayload() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        // A 2x1 RGB thumbnail (6 bytes), then payload no JFIF field accounts for.
        segment(jpeg, 0xe0, concat(jfif(2, 1), ascii("FAKE-tFAKE-app0-payload")));
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        assertThat(contains(out, "FAKE")).as("thumbnail and extra payload gone").isFalse();
        ByteArrayOutputStream expected = startOfImage();
        segment(expected, 0xe0, jfif(0, 0)); // length 16, thumbnail 0x0
        segment(expected, 0xc0, FRAME);
        segment(expected, 0xda, SCAN_HEADER);
        raw(expected, 0x12, 0xff, 0xd9);
        assertThat(out).isEqualTo(expected.toByteArray());
    }

    @Test
    @DisplayName("should drop an APP0 without the JFIF identifier, such as JFXX, and a JFIF APP0 too short for its fields")
    void shouldDropApp0_withoutCompleteJfifHeader() throws Exception {
        ByteArrayOutputStream jpeg = startOfImage();
        segment(jpeg, 0xe0, ascii("JFXX\0\u0013FAKE-jfxx-thumbnail"));
        segment(jpeg, 0xe0, ascii("JFIF\0FAKE"));
        segment(jpeg, 0xe0, ascii("FAKE-vendor-app0"));
        segment(jpeg, 0xc0, FRAME);
        segment(jpeg, 0xda, SCAN_HEADER);
        raw(jpeg, 0x12, 0xff, 0xd9);

        byte[] out = strip(ImageKind.JPEG, jpeg.toByteArray());

        ByteArrayOutputStream expected = startOfImage();
        segment(expected, 0xc0, FRAME);
        segment(expected, 0xda, SCAN_HEADER);
        raw(expected, 0x12, 0xff, 0xd9);
        assertThat(out).isEqualTo(expected.toByteArray());
    }

    @Test
    @DisplayName("should leave a real JFIF photo decodable, with the same pixels, after its APP0 thumbnail is dropped")
    void shouldKeepJfifPhotoDecodable_afterApp0IsCut() throws Exception {
        BufferedImage image = new BufferedImage(16, 8, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 8; y++) {
                image.setRGB(x, y, (x * 16) << 16 | (y * 32) << 8 | 0x40);
            }
        }
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, "jpg", written)).isTrue();
        byte[] plain = written.toByteArray();
        assertThat(plain[3] & 0xff).as("ImageIO writes JFIF first").isEqualTo(0xe0);
        int app0Length = ((plain[4] & 0xff) << 8) | (plain[5] & 0xff);
        // Replace its APP0 with one carrying a 1x1 thumbnail (3 bytes) the photo never shows.
        ByteArrayOutputStream withThumbnail = startOfImage();
        segment(withThumbnail, 0xe0, concat(jfif(1, 1), ascii("FAK")));
        withThumbnail.write(plain, 4 + app0Length, plain.length - 4 - app0Length);
        byte[] in = withThumbnail.toByteArray();

        byte[] out = strip(ImageKind.JPEG, in);

        assertThat(contains(out, "FAK")).isFalse();
        assertThat(out[3] & 0xff).as("JFIF kept").isEqualTo(0xe0);
        assertThat(((out[4] & 0xff) << 8) | (out[5] & 0xff)).as("APP0 length rewritten").isEqualTo(16);
        BufferedImage before = ImageIO.read(new ByteArrayInputStream(in));
        BufferedImage after = ImageIO.read(new ByteArrayInputStream(out));
        assertThat(after).isNotNull();
        assertThat(after.getWidth()).isEqualTo(16);
        assertThat(after.getHeight()).isEqualTo(8);
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 8; y++) {
                assertThat(after.getRGB(x, y)).isEqualTo(before.getRGB(x, y));
            }
        }
    }
}
