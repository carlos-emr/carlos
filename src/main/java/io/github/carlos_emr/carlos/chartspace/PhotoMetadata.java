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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/**
 * Takes the metadata out of a photo before it is filed (#4349): a phone photo's EXIF block holds
 * where it was taken (GPS), when, and on what device, none of which belongs in the chart. The image
 * itself is never decoded or re-encoded, so it is filed at its own quality. Each format keeps only
 * the blocks named here as part of the picture (an allow-list): metadata, and any block this class
 * does not know, is left out, so a new or vendor-specific metadata block cannot pass through. A
 * JPEG keeps its rotation (EXIF orientation), written back alone, so a phone photo still shows
 * upright; colour profiles stay.
 *
 * <p><b>Fail closed.</b> The image was accepted by its first bytes only, so its structure is
 * untrusted. When this class cannot walk the whole file as it expects (a truncated or malformed
 * segment, an offset outside the file, a structure it does not support, or any parser error),
 * {@link #strip} throws {@link ChartSpacePhotoPersister.MetadataNotRemovedException} and the photo is
 * not filed. An image is never stored with its original bytes because they could not be cleaned:
 * a chart photo that silently kept its location is a privacy leak, while a refused upload only asks
 * the provider to try another file. Only EXIF content that is not needed to strip the file is read
 * leniently: an unreadable orientation is treated as none, and the EXIF segment is still dropped.</p>
 *
 * <p>Bytes after the end of the image (a JPEG's EOI, a PNG's IEND, a WebP's RIFF size), such as an
 * appended second image, a vendor trailer or a phone's multi-picture depth map, are dropped: they
 * are not part of the picture shown, and they can carry their own metadata.</p>
 *
 * @since 2026-12-11
 */
final class PhotoMetadata {

    // JPEG segments kept: ITU-T T.81 image and coding markers, JFIF (APP0, cut down to its fixed
    // fields), an ICC colour profile (APP2) and the Adobe colour transform (APP14, cut down to its
    // fixed fields). Every other application segment (EXIF and XMP in APP1, IPTC in APP13, a JFXX
    // or other non-JFIF APP0, vendor and multi-picture blocks) and every comment is left out,
    // wherever it appears in the file; unknown reserved markers are refused.
    private static final int APP0 = 0xE0;
    private static final int APP1 = 0xE1;
    private static final int APP2 = 0xE2;
    private static final int APP14 = 0xEE;
    private static final int APP15 = 0xEF;
    private static final int COMMENT = 0xFE;
    private static final int START_OF_IMAGE = 0xD8;
    private static final int END_OF_IMAGE = 0xD9;
    private static final int START_OF_SCAN = 0xDA;
    private static final int TEM = 0x01;
    private static final int ORIENTATION_TAG = 0x0112;
    private static final byte[] JFIF = "JFIF\0".getBytes(StandardCharsets.US_ASCII);
    // The JFIF identifier and its fixed fields: version (2), units (1), X and Y density (2 each),
    // thumbnail width and height (1 each). Anything after them is a thumbnail or vendor payload.
    private static final int JFIF_FIXED_LENGTH = 14;
    private static final byte[] ICC_PROFILE = "ICC_PROFILE\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] ADOBE = "Adobe".getBytes(StandardCharsets.US_ASCII);
    // The Adobe identifier and its fixed fields: DCT encode version (2), flags 0 and 1 (2 each) and
    // the colour transform (1). Anything after them is not part of the transform.
    private static final int ADOBE_FIXED_LENGTH = 12;
    // PNG chunks kept: the image (IHDR, PLTE, IDAT, IEND), how it is shown (transparency, gamma,
    // chromaticities, sRGB, an ICC profile, coding-independent code points, HDR mastering display
    // and light levels in their final and draft spellings, significant bits, background, pixel
    // size) and an animated PNG's frames (acTL, fcTL, fdAT). Every other chunk is left out: EXIF,
    // text (author, place, software...), time, provenance (caBX), named palettes and any chunk not
    // known here. A critical chunk not known here is refused, as leaving it out could change the
    // picture and a decoder must not show a PNG that has one.
    private static final Set<String> PNG_KEPT = Set.of("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM",
            "sRGB", "iCCP", "cICP", "mDCV", "cLLI", "mDCv", "cLLi", "sBIT", "bKGD", "pHYs", "acTL", "fcTL", "fdAT");
    // The eight bytes every PNG starts with (its "signature" in the PNG specification).
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
    // WebP chunks kept: the image (VP8X, VP8, VP8L, ALPH), its ICC profile and an animation's
    // header and frames. Every other chunk (EXIF, XMP and any chunk not known here) is left out,
    // and the EXIF and XMP flags in the VP8X header are cleared. VP8X (10 bytes) and ANIM (6 bytes)
    // must match their fixed RFC 9649 lengths; an animation frame (ANMF) keeps its fixed header and
    // its image chunks only, and must hold at least one image chunk.
    private static final Set<String> WEBP_KEPT = Set.of("VP8X", "VP8 ", "VP8L", "ALPH", "ICCP", "ANIM", "ANMF");
    private static final Set<String> WEBP_FRAME_KEPT = Set.of("ALPH", "VP8 ", "VP8L");
    // Fixed RFC 9649 chunk payload lengths: VP8X (flags, reserved, canvas width/height less one),
    // ANIM (background colour, loop count) and an ANMF frame header (offsets, dimensions, duration, flags).
    private static final int WEBP_VP8X_LENGTH = 10;
    private static final int WEBP_ANIM_LENGTH = 6;
    private static final int WEBP_FRAME_HEADER_LENGTH = 16;
    private static final int WEBP_EXIF_FLAG = 0x08;
    private static final int WEBP_XMP_FLAG = 0x04;

    private PhotoMetadata() {
    }

    /**
     * @param kind  the image's kind, from its first bytes
     * @param bytes the image
     * @return the image without its metadata
     * @throws ChartSpacePhotoPersister.MetadataNotRemovedException when the image cannot be read as
     *         expected, so its metadata cannot be known to be gone; the photo must not be filed
     */
    static byte[] strip(ChartSpacePhotoPersister.ImageKind kind, byte[] bytes)
            throws ChartSpacePhotoPersister.MetadataNotRemovedException {
        try {
            return switch (kind) {
                case JPEG -> jpeg(bytes);
                case PNG -> png(bytes);
                case WEBP -> webp(bytes);
            };
        } catch (Unreadable | RuntimeException unreadable) {
            // Fail closed: never fall back to the original bytes (see the class comment).
            throw new ChartSpacePhotoPersister.MetadataNotRemovedException(kind, unreadable);
        }
    }

    /** A structure this class cannot walk; {@link #strip} turns it into a refusal. */
    private static final class Unreadable extends Exception {
        private static final long serialVersionUID = 1L;

        Unreadable(String reason) {
            super(reason, null, false, false);
        }
    }

    /**
     * Walks the whole JPEG marker by marker (ITU-T T.81 Annex B), through every scan, copying the
     * image segments and entropy-coded data and leaving out metadata segments wherever they are.
     */
    private static byte[] jpeg(byte[] in) throws Unreadable {
        if (in.length < 4 || (in[0] & 0xff) != 0xff || (in[1] & 0xff) != START_OF_IMAGE) {
            throw new Unreadable("no start of image");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(0xff);
        out.write(START_OF_IMAGE);
        int orientation = 0;
        boolean orientationWritten = false;
        int at = 2;
        while (true) {
            if (at >= in.length || (in[at] & 0xff) != 0xff) {
                throw new Unreadable("no marker where one is due");
            }
            // Any number of 0xFF fill bytes may precede a marker (T.81 B.1.1.2); they are not kept.
            while (at < in.length && (in[at] & 0xff) == 0xff) {
                at++;
            }
            if (at >= in.length) {
                throw new Unreadable("fill bytes run to the end");
            }
            int marker = in[at++] & 0xff;
            if (marker == END_OF_IMAGE) {
                out.write(0xff);
                out.write(END_OF_IMAGE);
                return out.toByteArray(); // anything after the image is dropped (see the class comment)
            }
            if (marker == TEM || isRestart(marker)) {
                out.write(0xff); // standalone markers: no length field
                out.write(marker);
                continue;
            }
            if (marker == 0x00 || marker == START_OF_IMAGE) {
                throw new Unreadable("unexpected marker");
            }
            if (at + 2 > in.length) {
                throw new Unreadable("truncated segment length");
            }
            int length = ((in[at] & 0xff) << 8) | (in[at + 1] & 0xff);
            if (length < 2 || at + length > in.length) {
                throw new Unreadable("segment length out of range");
            }
            if (isDroppedSegment(marker, in, at + 2, length - 2)) {
                // The first EXIF segment's rotation is the photo's. A rotation is written back only
                // once one was read (orientation > 1), so none has been written while this is 0.
                if (marker == APP1 && orientation == 0) {
                    orientation = exifOrientation(in, at + 2, length - 2);
                }
            } else if (!isKeptMarker(marker)) {
                throw new Unreadable("unknown marker");
            } else {
                if (orientation > 1 && !orientationWritten && (isFrameStart(marker) || marker == START_OF_SCAN)) {
                    writeOrientation(out, orientation);
                    orientationWritten = true;
                }
                if (marker == APP0) {
                    writeJfif(out, in, at + 2);
                } else if (marker == APP14) {
                    writeAdobe(out, in, at + 2, length - 2);
                } else {
                    out.write(0xff);
                    out.write(marker);
                    out.write(in, at, length);
                }
            }
            at += length;
            if (marker == START_OF_SCAN) {
                at = copyEntropyCodedData(in, at, out);
            }
        }
    }

    /**
     * Copies a scan's entropy-coded data as it is, stuffed {@code FF 00} bytes and restart markers
     * included, up to the marker that ends the scan.
     *
     * @return the offset of that marker (its first 0xFF)
     */
    private static int copyEntropyCodedData(byte[] in, int from, ByteArrayOutputStream out) throws Unreadable {
        int i = from;
        while (true) {
            if (i >= in.length) {
                throw new Unreadable("scan runs to the end without an end of image");
            }
            if ((in[i] & 0xff) != 0xff) {
                i++;
                continue;
            }
            int next = i + 1;
            while (next < in.length && (in[next] & 0xff) == 0xff) {
                next++;
            }
            if (next >= in.length) {
                throw new Unreadable("scan runs to the end without an end of image");
            }
            int code = in[next] & 0xff;
            if (code == 0x00 || isRestart(code)) {
                i = next + 1; // a stuffed zero or a restart marker: still the scan
                continue;
            }
            out.write(in, from, i - from);
            return i;
        }
    }

    private static boolean isRestart(int marker) {
        return marker >= 0xD0 && marker <= 0xD7;
    }

    /**
     * Whether a segment is metadata to leave out: every application segment but JFIF (with at least
     * its fixed fields), an ICC profile and the Adobe colour transform, and every comment.
     */
    private static boolean isDroppedSegment(int marker, byte[] in, int payload, int length) {
        if (marker == COMMENT) {
            return true;
        }
        if (marker < APP0 || marker > APP15) {
            return false;
        }
        return switch (marker) {
            case APP0 -> length < JFIF_FIXED_LENGTH || !startsWith(in, payload, length, JFIF);
            case APP2 -> !startsWith(in, payload, length, ICC_PROFILE);
            case APP14 -> !startsWith(in, payload, length, ADOBE);
            default -> true;
        };
    }

    /**
     * Whether a non-dropped segment marker is a known ITU-T T.81 image/coding marker or one of the
     * three kept colour/header application segments (APP0, APP2, APP14). Reserved markers
     * ({@code 0x02..0xBF}, {@code 0xC8}, {@code 0xF0..0xFD}) are refused rather than copied through.
     */
    private static boolean isKeptMarker(int marker) {
        return isFrameStart(marker)
                || marker == 0xC4 || marker == 0xCC // DHT, DAC
                || (marker >= START_OF_SCAN && marker <= 0xDF) // SOS, DQT, DNL, DRI, DHP, EXP
                || marker == APP0 || marker == APP2 || marker == APP14;
    }

    /**
     * A JFIF APP0 segment holding only the identifier and the fixed fields of the one at
     * {@code payload}, with no thumbnail: its dimensions are written as 0 and any payload after the
     * fixed fields (a thumbnail, or data hidden there) is left out. The length is rewritten to match.
     */
    private static void writeJfif(ByteArrayOutputStream out, byte[] in, int payload) {
        int length = JFIF_FIXED_LENGTH + 2;
        out.write(0xff);
        out.write(APP0);
        out.write(length >> 8);
        out.write(length & 0xff);
        out.write(in, payload, JFIF_FIXED_LENGTH - 2); // identifier, version, units, densities
        out.write(0); // thumbnail width
        out.write(0); // thumbnail height
    }

    /**
     * An Adobe APP14 segment holding only the identifier and the fixed fields of the one at
     * {@code payload}; any payload after them is left out and the length rewritten to match. A
     * shorter segment, having nothing after its fields, is written as it is.
     */
    private static void writeAdobe(ByteArrayOutputStream out, byte[] in, int payload, int payloadLength) {
        int kept = Math.min(payloadLength, ADOBE_FIXED_LENGTH);
        out.write(0xff);
        out.write(APP14);
        out.write((kept + 2) >> 8);
        out.write((kept + 2) & 0xff);
        out.write(in, payload, kept);
    }

    private static boolean startsWith(byte[] in, int at, int length, byte[] prefix) {
        return length >= prefix.length && Arrays.equals(in, at, at + prefix.length, prefix, 0, prefix.length);
    }

    /** Start-of-frame markers, before which the orientation segment is written back. */
    private static boolean isFrameStart(int marker) {
        return marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
    }

    /**
     * The orientation in an EXIF APP1 payload, or 0 when it holds none, is XMP, or is malformed.
     * Every offset is checked against the payload, so a malformed block never throws: the segment
     * is still dropped, the photo only loses its rotation.
     */
    static int exifOrientation(byte[] in, int start, int length) {
        if (start < 0 || length < 14 || (long) start + length > in.length
                || !"Exif".equals(new String(in, start, 4, StandardCharsets.US_ASCII))) {
            return 0;
        }
        int tiff = start + 6;
        boolean little;
        if (in[tiff] == 'I' && in[tiff + 1] == 'I') {
            little = true;
        } else if (in[tiff] == 'M' && in[tiff + 1] == 'M') {
            little = false;
        } else {
            return 0;
        }
        long end = (long) start + length;
        long ifdOffset = readInt(in, tiff + 4, little) & 0xffffffffL;
        long ifd = tiff + ifdOffset;
        if (ifdOffset < 8 || ifd + 2 > end) {
            return 0;
        }
        int entries = readShort(in, (int) ifd, little);
        for (int i = 0; i < entries; i++) {
            long entry = ifd + 2 + i * 12L;
            if (entry + 12 > end) {
                return 0;
            }
            if (readShort(in, (int) entry, little) == ORIENTATION_TAG) {
                int value = readShort(in, (int) entry + 8, little);
                return value >= 1 && value <= 8 ? value : 0;
            }
        }
        return 0;
    }

    /** An APP1 segment holding only the orientation (big-endian TIFF, one IFD entry). */
    private static void writeOrientation(ByteArrayOutputStream out, int orientation) {
        byte[] exif = {
            'E', 'x', 'i', 'f', 0, 0,
            'M', 'M', 0, 42, 0, 0, 0, 8,          // TIFF header, IFD0 at 8
            0, 1,                                  // one entry
            0x01, 0x12, 0, 3, 0, 0, 0, 1,          // orientation, SHORT, count 1
            0, (byte) orientation, 0, 0,           // its value
            0, 0, 0, 0                             // no next IFD
        };
        int length = exif.length + 2;
        out.write(0xff);
        out.write(APP1);
        out.write(length >> 8);
        out.write(length & 0xff);
        out.write(exif, 0, exif.length);
    }

    /** Walks every chunk up to IEND; a file that does not reach IEND intact is refused. */
    private static byte[] png(byte[] in) throws Unreadable {
        if (in.length < PNG_MAGIC.length || !Arrays.equals(in, 0, PNG_MAGIC.length, PNG_MAGIC, 0, PNG_MAGIC.length)) {
            throw new Unreadable("no PNG signature");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(in, 0, PNG_MAGIC.length);
        int at = PNG_MAGIC.length;
        while (true) {
            if (at + 12 > in.length) {
                throw new Unreadable("truncated chunk");
            }
            int length = readIntBig(in, at);
            if (length < 0 || (long) at + 12 + length > in.length) {
                throw new Unreadable("chunk length out of range");
            }
            if (!isPngChunkType(in, at + 4)) {
                throw new Unreadable("chunk type is not four letters");
            }
            String type = new String(in, at + 4, 4, StandardCharsets.US_ASCII);
            if (PNG_KEPT.contains(type)) {
                out.write(in, at, 12 + length); // length, type, data and CRC, unchanged
            } else if ((in[at + 4] & 0x20) == 0) {
                throw new Unreadable("unknown critical chunk"); // an upper-case first letter
            }
            at += 12 + length;
            if ("IEND".equals(type)) {
                return out.toByteArray(); // anything after IEND is dropped
            }
        }
    }

    /** Whether the four bytes at {@code at} are ASCII letters, as every PNG chunk type is. */
    private static boolean isPngChunkType(byte[] in, int at) {
        for (int i = at; i < at + 4; i++) {
            int letter = in[i] & 0xdf; // upper case
            if (letter < 'A' || letter > 'Z') {
                return false;
            }
        }
        return true;
    }

    /** Walks every chunk the RIFF header covers; chunks that do not fill it exactly are refused. */
    private static byte[] webp(byte[] in) throws Unreadable {
        if (in.length < 20 || in[0] != 'R' || in[1] != 'I' || in[2] != 'F' || in[3] != 'F'
                || in[8] != 'W' || in[9] != 'E' || in[10] != 'B' || in[11] != 'P') {
            throw new Unreadable("no WebP header");
        }
        long riffEnd = 8 + (readInt(in, 4, true) & 0xffffffffL);
        if (riffEnd > in.length) {
            throw new Unreadable("RIFF size out of range");
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream(in.length);
        body.write(in, 8, 4); // "WEBP"
        if (webpChunks(in, 12, (int) riffEnd, WEBP_KEPT, body) == 0) {
            throw new Unreadable("no chunks");
        }
        byte[] content = body.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream(content.length + 8);
        out.write(in, 0, 4); // "RIFF"
        writeIntLittle(out, content.length);
        out.write(content, 0, content.length);
        return out.toByteArray(); // anything after the RIFF size is dropped
    }

    /**
     * Copies the chunks in {@code kept} from those that fill {@code [from, end)} exactly; chunks
     * that do not fill it exactly are refused. A kept animation frame is filtered the same way.
     *
     * @return the number of chunks read, kept or not
     */
    private static int webpChunks(byte[] in, int from, int end, Set<String> kept, ByteArrayOutputStream out)
            throws Unreadable {
        int at = from;
        int chunks = 0;
        while (at < end) {
            if (at + 8 > end) {
                throw new Unreadable("truncated chunk");
            }
            String type = new String(in, at, 4, StandardCharsets.US_ASCII);
            long length = readInt(in, at + 4, true) & 0xffffffffL;
            long padded = length + (length & 1);
            if (at + 8 + padded > end) {
                throw new Unreadable("chunk length out of range");
            }
            int chunkEnd = (int) (at + 8 + padded);
            if (kept.contains(type)) {
                if ("ANMF".equals(type)) {
                    writeWebpFrame(in, at, (int) length, out);
                } else {
                    if ("VP8X".equals(type) && length != WEBP_VP8X_LENGTH) {
                        throw new Unreadable("VP8X length out of spec");
                    }
                    if ("ANIM".equals(type) && length != WEBP_ANIM_LENGTH) {
                        throw new Unreadable("ANIM length out of spec");
                    }
                    byte[] chunk = Arrays.copyOfRange(in, at, chunkEnd);
                    if ("VP8X".equals(type)) {
                        chunk[8] = (byte) (chunk[8] & ~(WEBP_EXIF_FLAG | WEBP_XMP_FLAG));
                    }
                    out.write(chunk, 0, chunk.length);
                }
            }
            at = chunkEnd;
            chunks++;
        }
        return chunks;
    }

    /**
     * An animation frame (ANMF) holding its fixed header and only its image chunks, its length
     * rewritten to match. Its chunks must fill its stated length exactly (its padding byte is not
     * part of the frame) and hold at least one image chunk, so an empty, odd-length, or truncated
     * frame is refused.
     */
    private static void writeWebpFrame(byte[] in, int at, int length, ByteArrayOutputStream out) throws Unreadable {
        if (length < WEBP_FRAME_HEADER_LENGTH) {
            throw new Unreadable("animation frame shorter than its header");
        }
        int header = at + 8;
        ByteArrayOutputStream frame = new ByteArrayOutputStream(length);
        frame.write(in, header, WEBP_FRAME_HEADER_LENGTH);
        webpChunks(in, header + WEBP_FRAME_HEADER_LENGTH, header + length, WEBP_FRAME_KEPT, frame);
        if (frame.size() == WEBP_FRAME_HEADER_LENGTH) {
            throw new Unreadable("animation frame has no image chunks");
        }
        byte[] content = frame.toByteArray(); // even: a 16-byte header and padded chunks
        out.write(in, at, 4); // "ANMF"
        writeIntLittle(out, content.length);
        out.write(content, 0, content.length);
    }

    private static void writeIntLittle(ByteArrayOutputStream out, int value) {
        out.write(value & 0xff);
        out.write((value >> 8) & 0xff);
        out.write((value >> 16) & 0xff);
        out.write((value >> 24) & 0xff);
    }

    private static int readShort(byte[] in, int at, boolean little) {
        return little ? (in[at] & 0xff) | ((in[at + 1] & 0xff) << 8) : ((in[at] & 0xff) << 8) | (in[at + 1] & 0xff);
    }

    private static int readInt(byte[] in, int at, boolean little) {
        return little
                ? (in[at] & 0xff) | ((in[at + 1] & 0xff) << 8) | ((in[at + 2] & 0xff) << 16) | ((in[at + 3] & 0xff) << 24)
                : readIntBig(in, at);
    }

    private static int readIntBig(byte[] in, int at) {
        return ((in[at] & 0xff) << 24) | ((in[at + 1] & 0xff) << 16) | ((in[at + 2] & 0xff) << 8) | (in[at + 3] & 0xff);
    }
}
