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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Takes the metadata out of a photo before it is filed (#4349): a phone photo's EXIF block holds
 * where it was taken (GPS), when, and on what device, none of which belongs in the chart. The image
 * itself is never decoded or re-encoded, so it is filed at its own quality; only metadata blocks are
 * left out. A JPEG keeps its rotation (EXIF orientation), written back alone, so a phone photo still
 * shows upright; colour profiles stay.
 *
 * <p>Anything this class cannot read as it expects is returned unchanged: the image was already
 * accepted by its first bytes, and filing it as it came is safer than filing a damaged one.</p>
 *
 * @since 2026-12-11
 */
final class PhotoMetadata {

    // JPEG segments left out: APP1 (EXIF, XMP), APP13 (IPTC, Photoshop) and comments.
    private static final int APP1 = 0xE1;
    private static final int APP13 = 0xED;
    private static final int COMMENT = 0xFE;
    private static final int START_OF_SCAN = 0xDA;
    private static final int ORIENTATION_TAG = 0x0112;
    // PNG chunks left out: EXIF, the text chunks (author, place, software...) and the time.
    private static final Set<String> PNG_DROPPED = Set.of("eXIf", "tEXt", "zTXt", "iTXt", "tIME");
    // WebP chunks left out, and their flags in the VP8X header.
    private static final Set<String> WEBP_DROPPED = Set.of("EXIF", "XMP ");
    private static final int WEBP_EXIF_FLAG = 0x08;
    private static final int WEBP_XMP_FLAG = 0x04;

    private PhotoMetadata() {
    }

    /**
     * @param kind  the image's kind, from its first bytes
     * @param bytes the image
     * @return the image without its metadata, or {@code bytes} when it cannot be read as expected
     */
    static byte[] strip(ChartSpacePhotoPersister.ImageKind kind, byte[] bytes) {
        try {
            return switch (kind) {
                case JPEG -> jpeg(bytes);
                case PNG -> png(bytes);
                case WEBP -> webp(bytes);
            };
        } catch (RuntimeException unreadable) {
            return bytes;
        }
    }

    private static byte[] jpeg(byte[] in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(in, 0, 2); // start of image
        int orientation = 0;
        int at = 2;
        while (at + 4 <= in.length) {
            if ((in[at] & 0xff) != 0xff) {
                return in;
            }
            int marker = in[at + 1] & 0xff;
            if (marker == START_OF_SCAN) {
                break;
            }
            int length = ((in[at + 2] & 0xff) << 8) | (in[at + 3] & 0xff);
            if (length < 2 || at + 2 + length > in.length) {
                return in;
            }
            if (marker == APP1 || marker == APP13 || marker == COMMENT) {
                if (marker == APP1 && orientation == 0) {
                    orientation = exifOrientation(in, at + 4, length - 2);
                }
            } else {
                if (orientation > 1 && isFrameStart(marker)) {
                    writeOrientation(out, orientation);
                    orientation = 1;
                }
                out.write(in, at, 2 + length);
            }
            at += 2 + length;
        }
        if (orientation > 1) {
            writeOrientation(out, orientation);
        }
        out.write(in, at, in.length - at); // the scan and everything after it, as it was
        return out.toByteArray();
    }

    /** Start-of-frame markers, before which the orientation segment is written back. */
    private static boolean isFrameStart(int marker) {
        return marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
    }

    /** The orientation in an EXIF APP1 payload, or 0 when it holds none (or is XMP). */
    static int exifOrientation(byte[] in, int start, int length) {
        if (length < 14 || !"Exif".equals(new String(in, start, 4, StandardCharsets.US_ASCII))) {
            return 0;
        }
        int tiff = start + 6;
        boolean little = in[tiff] == 'I';
        int ifd = tiff + readInt(in, tiff + 4, little);
        int entries = readShort(in, ifd, little);
        for (int i = 0; i < entries; i++) {
            int entry = ifd + 2 + i * 12;
            if (entry + 12 > start + length) {
                return 0;
            }
            if (readShort(in, entry, little) == ORIENTATION_TAG) {
                int value = readShort(in, entry + 8, little);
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

    private static byte[] png(byte[] in) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(in, 0, 8); // signature
        int at = 8;
        while (at + 12 <= in.length) {
            int length = readIntBig(in, at);
            if (length < 0 || at + 12 + length > in.length) {
                return in;
            }
            String type = new String(in, at + 4, 4, StandardCharsets.US_ASCII);
            if (!PNG_DROPPED.contains(type)) {
                out.write(in, at, 12 + length); // length, type, data and CRC, unchanged
            }
            at += 12 + length;
            if ("IEND".equals(type)) {
                break;
            }
        }
        return at == 8 ? in : out.toByteArray();
    }

    private static byte[] webp(byte[] in) {
        ByteArrayOutputStream body = new ByteArrayOutputStream(in.length);
        body.write(in, 8, 4); // "WEBP"
        int at = 12;
        while (at + 8 <= in.length) {
            String type = new String(in, at, 4, StandardCharsets.US_ASCII);
            int length = readInt(in, at + 4, true);
            int padded = length + (length & 1);
            if (length < 0 || at + 8 + padded > in.length) {
                return in;
            }
            if (!WEBP_DROPPED.contains(type)) {
                byte[] chunk = java.util.Arrays.copyOfRange(in, at, at + 8 + padded);
                if ("VP8X".equals(type) && length >= 1) {
                    chunk[8] = (byte) (chunk[8] & ~(WEBP_EXIF_FLAG | WEBP_XMP_FLAG));
                }
                body.write(chunk, 0, chunk.length);
            }
            at += 8 + padded;
        }
        byte[] content = body.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream(content.length + 8);
        out.write(in, 0, 4); // "RIFF"
        int size = content.length;
        out.write(size & 0xff);
        out.write((size >> 8) & 0xff);
        out.write((size >> 16) & 0xff);
        out.write((size >> 24) & 0xff);
        out.write(content, 0, content.length);
        return out.toByteArray();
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
