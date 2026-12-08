/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.InflaterInputStream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Bounds what a PDF's streams may decode to, before PDFBox decodes any of them (#3630 review F2).
 *
 * <p>PDFBox 3.0.8 has no cap on decoded stream size, and a document can make it decode a stream while it is only
 * being opened (an object stream holding the page tree, reached through a cross-reference stream), so a check on the
 * loaded document comes too late: a 1.5 MB file decoded to 1.5 GiB and ended in an OutOfMemoryError that also killed
 * the connector's poller thread. {@link #rawStreamsWithinLimit} therefore reads the raw bytes first.
 *
 * <p>It walks every {@code obj} in the file, parses the dictionary that follows with a small lexer (names with
 * {@code #xx} escapes, strings with nested parentheses, hex strings, arrays, nested dictionaries, comments), and for
 * each object that is a stream inflates its data through every deflate layer of its filter chain into a counter,
 * stopping when the total passes the limit. It does not trust {@code /Length}: the data runs to the next
 * {@code endstream}, so a stream cut short by a planted {@code endstream} fails to inflate and the document is
 * refused. It refuses, rather than guesses, when anything cannot be scanned reliably: a dictionary that does not
 * parse, a {@code /Filter} that is not a direct name or array of names, a filter this check cannot bound (LZW,
 * run-length, ASCII85, ASCIIHex, Crypt, anything unknown), a deflate after an image codec, a stream that does not
 * inflate. Ordinary object streams of a PDF 1.5 or later are read the same way and pass.
 *
 * <p>Every {@code obj} keyword is read wherever it sits: the scan resumes right after the keyword, never after the
 * dictionary or stream it introduces, so an object header hidden in a string, a hex string or another stream's data
 * (an xref offset can point into any object's bytes) is read like any other. The work is capped at a multiple of the
 * file's size, and a chain of more than {@link #MAX_DEFLATE_LAYERS} deflate layers or {@link #MAX_FILTERS} filters is
 * refused before any is built; StackOverflowError is caught and the document refused. Not covered: syntax that
 * PDFBox accepts and this scanner does not recognise as an object header. The check on the loaded document
 * ({@link ClinicalSummaryTextExtractor}) runs as well, for the streams PDFBox does decode later.
 *
 * <p>An image codec is not inflated here, but PDFBox sizes its buffer from what the stream declares, so each picture
 * is held to {@link #MAX_IMAGE_PIXELS} (a fax image by its declared columns and rows, a JPEG by the size its decoder
 * reads from the header), a size that cannot be read is refused, and so is a picture codec on an object or
 * cross-reference stream.
 */
final class PdfDecodedSizeCheck {
    /** Opens a stream's raw (still encoded) bytes. */
    interface RawSource {
        InputStream open() throws IOException;
    }

    private static final int MAX_NESTING = 64;
    /** No real PDF chains more filters than this; a longer list is refused before anything is built from it. */
    static final int MAX_FILTERS = 8;
    /** No real PDF deflates a stream more than this many times over. */
    static final int MAX_DEFLATE_LAYERS = 4;
    /** The scan may lex and inflate at most this many times the file's size, plus the floor, in all (#3630 review). */
    private static final long WORK_FACTOR = 64;
    private static final long WORK_FLOOR = 1L << 20;
    /** No page picture in a chart is larger than this: at 600 dpi, letter is 34 million pixels and legal 43 million. */
    static final long MAX_IMAGE_PIXELS = 45_000_000L;
    /** The width PDFBox assumes for a fax image that states none. */
    private static final long FAX_DEFAULT_COLUMNS = 1728;
    private static final Pattern PLAIN_NUMBER = Pattern.compile("[+-]?(\\d++(\\.\\d*+)?|\\.\\d++)");

    private PdfDecodedSizeCheck() { }

    /**
     * Whether every stream in these raw PDF bytes decodes to at most {@code limit} bytes in all. Fails closed: a
     * document it cannot scan within a bounded amount of work, or that overflows it in any way, is refused.
     */
    static boolean rawStreamsWithinLimit(byte[] pdf, long limit) {
        String text = new String(pdf, StandardCharsets.ISO_8859_1);
        long total = 0;
        long work = 0;
        long workLimit = WORK_FACTOR * pdf.length + WORK_FLOOR;
        int from = 0;
        try {
            while (true) {
                int keyword = text.indexOf("obj", from);
                if (keyword < 0) return true;
                // Always resume right after this keyword, never after the dictionary or the stream it introduces:
                // PDFBox follows xref offsets and does not care what surrounds an "N G obj", so a header inside a
                // string, a hex string or another stream's data must be read like any other (#3630 N2 and review 2).
                from = keyword + 3;
                if (keyword >= 3 && text.startsWith("end", keyword - 3)) continue;
                if (from < text.length() && isRegular(text.charAt(from))) continue;
                Lexer lexer = new Lexer(text, from);
                lexer.skipBlank();
                if (!lexer.startsWith("<<")) continue;
                Map<String, Object> dictionary = lexer.dictionary(0);
                lexer.skipBlank();
                work += lexer.position() - keyword;
                if (work > workLimit) return false;
                if (!lexer.startsWith("stream")) continue;
                int start = dataStart(text, lexer.position() + 6);
                int end = text.indexOf("endstream", start);
                if (end < 0) end = text.length();
                List<String> filters = filters(dictionary.get("Filter"));
                if (filters == null) return false;
                int dataStart = start;
                int length = end - start;
                work += length;
                if (work > workLimit) return false;
                RawSource raw = () -> new ByteArrayInputStream(pdf, dataStart, length);
                long decoded = decodedSize(filters, length, raw, limit - total);
                if (decoded < 0 || !imageSizeBounded(dictionary, filters, raw, limit - total)) return false;
                total += decoded;
            }
        } catch (RuntimeException | StackOverflowError unreadable) {
            // Malformed, or anything else the scan could not make sense of: refuse rather than guess.
            return false;
        }
    }

    /**
     * The decoded size of one stream if it is at most {@code room}; -1 when it is larger, cannot be bounded, or does
     * not decode. The chain must be some deflate layers from the start, then optionally image codecs; every deflate
     * layer is inflated, one inside the next, and each layer's output is held to {@code room}, so
     * [FlateDecode FlateDecode] cannot hide a bomb behind a first layer that looks small.
     */
    static long decodedSize(List<String> filters, long rawLength, RawSource raw, long room) {
        if (filters == null || room < 0 || filters.size() > MAX_FILTERS) return -1;
        int layers = 0;
        boolean imageCodec = false;
        for (String filter : filters) {
            switch (filter) {
                case "FlateDecode", "Fl" -> {
                    if (imageCodec) return -1;
                    // Each layer nests one more InflaterInputStream, and the first read recurses through all of them:
                    // refuse before building any, so a long list cannot raise a StackOverflowError (review 2).
                    if (++layers > MAX_DEFLATE_LAYERS) return -1;
                }
                case "DCTDecode", "DCT", "JPXDecode", "CCITTFaxDecode", "CCF", "JBIG2Decode" -> imageCodec = true;
                default -> { return -1; }
            }
        }
        if (layers == 0) return rawLength <= room ? Math.max(0, rawLength) : -1;
        try (InputStream chain = inflateLayers(raw.open(), layers, room)) {
            byte[] buffer = new byte[8192];
            long counted = 0;
            int read;
            while ((read = chain.read(buffer)) > 0) counted += read;
            return counted;
        } catch (IOException | RuntimeException | StackOverflowError corrupt) {
            return -1;
        }
    }

    /**
     * Whether this stream's image codec, if it has one, declares a picture of bounded size. {@link #decodedSize}
     * counts such a stream at its stored or inflated size only; call this after it has accepted the filter chain.
     */
    private static boolean imageSizeBounded(Map<String, Object> dictionary, List<String> filters, RawSource raw, long room) {
        List<String> codecs = filters.stream()
                .filter(filter -> !"FlateDecode".equals(filter) && !"Fl".equals(filter))
                .toList();
        if (codecs.isEmpty()) return true;
        // Opening a document decodes its object and cross-reference streams; no real PDF stores one as a picture.
        if (codecs.size() > 1 || isStructural(dictionary)) return false;
        return switch (codecs.get(0)) {
            case "CCITTFaxDecode", "CCF" -> faxWithinLimit(dictionary);
            case "DCTDecode", "DCT" -> jpegWithinLimit(raw, filters.size() - 1, room);
            // JPEG 2000 and JBIG2: pom.xml declares no reader for either, so nothing is allocated for them.
            // Adding one needs a bound here.
            default -> true;
        };
    }

    private static boolean isStructural(Map<String, Object> dictionary) {
        Object type = dictionary.get("Type");
        return "ObjStm".equals(type) || "XRef".equals(type) || dictionary.containsKey("W")
                || (dictionary.containsKey("N") && dictionary.containsKey("First"));
    }

    /**
     * Takes the largest {@code /Columns} any spelling gives, since PDFBox reads {@code /DP} before
     * {@code /DecodeParms}. Rows are chosen as PDFBox does: a positive {@code /Height} ({@code /H} only when there is no
     * {@code /Height}) wins over {@code /Rows}, which is often wrong; otherwise {@code /Rows} counts.
     */
    private static boolean faxWithinLimit(Map<String, Object> dictionary) {
        List<Object> parameters = new ArrayList<>();
        for (String key : List.of("DecodeParms", "DP")) {
            Object value = dictionary.get(key);
            if (value instanceof List<?> list) parameters.addAll(list);
            else if (value != null) parameters.add(value);
        }
        long columns = FAX_DEFAULT_COLUMNS;
        long rows = 0;
        for (Object item : parameters) {
            if (item == NULL) continue;
            if (!(item instanceof Map<?, ?> entry)) return false;
            columns = Math.max(columns, declared(entry, "Columns"));
            rows = Math.max(rows, declared(entry, "Rows"));
        }
        Object height = dictionary.get("Height");
        long pictureRows = declared(dictionary, height == null || height == NULL ? "H" : "Height");
        return columns * (pictureRows > 0 ? pictureRows : rows) <= MAX_IMAGE_PIXELS;
    }

    /** A declared dimension, 0 when absent. Anything but a direct number within the limit refuses the document. */
    private static long declared(Map<?, ?> dictionary, String key) {
        Object value = dictionary.get(key);
        if (value == null || value == NULL) return 0;
        // The limit holds either side of zero: a large negative integer wraps round to a positive one in PDFBox.
        if (value instanceof Double number && Math.abs(number) <= MAX_IMAGE_PIXELS) return number.longValue();
        throw new Malformed();
    }

    /**
     * Asks the reader PDFBox will decode with for the size, which reads the header and allocates no picture. As PDFBox
     * does, one line feed before the data is passed over. False when no size can be read.
     */
    private static boolean jpegWithinLimit(RawSource raw, int layers, long room) {
        ImageReader reader = jpegReader();
        if (reader == null) return false;
        try (InputStream data = inflateLayers(raw.open(), layers, room);
             var in = new MemoryCacheImageInputStream(data)) {
            if (in.read() != '\n') in.seek(0);
            reader.setInput(in);
            long width = reader.getWidth(0);
            long height = reader.getHeight(0);
            return width > 0 && height > 0 && width * height <= MAX_IMAGE_PIXELS;
        } catch (IOException unreadable) {
            return false;
        } finally {
            reader.dispose();
        }
    }

    /** The first JPEG reader that can read a raster, which is the one PDFBox takes; null when there is none. */
    private static ImageReader jpegReader() {
        var readers = ImageIO.getImageReadersByFormatName("JPEG");
        while (readers.hasNext()) {
            ImageReader reader = readers.next();
            if (reader.canReadRaster()) return reader;
        }
        return null;
    }

    private static InputStream inflateLayers(InputStream raw, int layers, long room) {
        InputStream in = raw;
        for (int layer = 0; layer < layers; layer++) in = new LimitedInputStream(new InflaterInputStream(in), room);
        return in;
    }

    /** The /Filter entry as a list of names; null when it is neither a name nor an array of names. */
    private static List<String> filters(Object filter) {
        if (filter == null) return List.of();
        if (filter instanceof String name) return List.of(name);
        if (filter instanceof List<?> list) {
            List<String> names = new ArrayList<>();
            for (Object item : list) {
                if (!(item instanceof String name)) return null;
                names.add(name);
            }
            return names;
        }
        return null;
    }

    /** Where a stream's data begins: after "stream", optional blanks, and one end of line (CRLF, LF or CR). */
    private static int dataStart(String text, int position) {
        int p = position;
        while (p < text.length() && (text.charAt(p) == ' ' || text.charAt(p) == '\t')) p++;
        if (p < text.length() && text.charAt(p) == '\r') {
            p++;
            if (p < text.length() && text.charAt(p) == '\n') p++;
        } else if (p < text.length() && text.charAt(p) == '\n') {
            p++;
        }
        return p;
    }

    private static boolean isBlank(char c) {
        return c == 0 || c == '\t' || c == '\n' || c == '\f' || c == '\r' || c == ' ';
    }

    private static boolean isDelimiter(char c) {
        return "()<>[]{}/%".indexOf(c) >= 0;
    }

    private static boolean isRegular(char c) {
        return !isBlank(c) && !isDelimiter(c);
    }

    /** Raised when a dictionary cannot be parsed: the document is then refused. */
    private static final class Malformed extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Malformed() {
            super(null, null, false, false);
        }
    }

    private static final Object OTHER = new Object();
    private static final Object NULL = new Object();

    /** A small PDF lexer: just enough to find a stream dictionary's /Filter without being fooled by what is in strings. */
    private static final class Lexer {
        private final String s;
        private int p;

        Lexer(String text, int position) {
            this.s = text;
            this.p = position;
        }

        int position() {
            return p;
        }

        boolean startsWith(String token) {
            return s.startsWith(token, p);
        }

        void skipBlank() {
            while (p < s.length()) {
                char c = s.charAt(p);
                if (isBlank(c)) {
                    p++;
                } else if (c == '%') {
                    while (p < s.length() && s.charAt(p) != '\n' && s.charAt(p) != '\r') p++;
                } else {
                    return;
                }
            }
        }

        Map<String, Object> dictionary(int depth) {
            if (depth > MAX_NESTING) throw new Malformed();
            p += 2;
            Map<String, Object> map = new HashMap<>();
            while (true) {
                skipBlank();
                if (p >= s.length()) throw new Malformed();
                if (startsWith(">>")) {
                    p += 2;
                    return map;
                }
                if (s.charAt(p) != '/') throw new Malformed();
                String key = name();
                map.put(key, value(depth + 1));
            }
        }

        Object value(int depth) {
            if (depth > MAX_NESTING) throw new Malformed();
            skipBlank();
            if (p >= s.length()) throw new Malformed();
            char c = s.charAt(p);
            if (c == '/') return name();
            if (c == '<') {
                if (startsWith("<<")) return dictionary(depth);
                hexString();
                return OTHER;
            }
            if (c == '[') return array(depth);
            if (c == '(') {
                literalString();
                return OTHER;
            }
            if (c == ']' || c == '>' || c == ')' || c == '{' || c == '}') throw new Malformed();
            return numberOrKeyword();
        }

        private String name() {
            p++;
            StringBuilder out = new StringBuilder();
            while (p < s.length() && isRegular(s.charAt(p))) {
                char c = s.charAt(p);
                if (c == '#' && p + 2 < s.length() && hex(s.charAt(p + 1)) >= 0 && hex(s.charAt(p + 2)) >= 0) {
                    out.append((char) (hex(s.charAt(p + 1)) * 16 + hex(s.charAt(p + 2))));
                    p += 3;
                } else {
                    out.append(c);
                    p++;
                }
            }
            return out.toString();
        }

        private List<Object> array(int depth) {
            p++;
            List<Object> list = new ArrayList<>();
            while (true) {
                skipBlank();
                if (p >= s.length()) throw new Malformed();
                if (s.charAt(p) == ']') {
                    p++;
                    return list;
                }
                list.add(value(depth + 1));
            }
        }

        private void literalString() {
            int open = 1;
            p++;
            while (p < s.length() && open > 0) {
                char c = s.charAt(p);
                if (c == '\\') {
                    p += 2;
                    continue;
                }
                if (c == '(') open++;
                else if (c == ')') open--;
                p++;
            }
            if (open > 0) throw new Malformed();
        }

        private void hexString() {
            p++;
            while (p < s.length() && s.charAt(p) != '>') p++;
            if (p >= s.length()) throw new Malformed();
            p++;
        }

        /**
         * A number (a Double), {@code null}, or OTHER: an indirect reference, a keyword such as true, or a number
         * written any unusual way. A /Filter rejects all three, and a picture's size rejects OTHER.
         */
        private Object numberOrKeyword() {
            int begin = p;
            while (p < s.length() && isRegular(s.charAt(p))) p++;
            if (p == begin) throw new Malformed();
            String token = s.substring(begin, p);
            if (token.chars().allMatch(Character::isDigit)) {
                // "12 0 R": the reference's two numbers and the R belong together.
                int save = p;
                skipBlank();
                int second = p;
                while (p < s.length() && Character.isDigit(s.charAt(p))) p++;
                if (p > second) {
                    skipBlank();
                    if (p < s.length() && s.charAt(p) == 'R' && (p + 1 >= s.length() || !isRegular(s.charAt(p + 1)))) {
                        p++;
                        return OTHER;
                    }
                }
                p = save;
            }
            if ("null".equals(token)) return NULL;
            return PLAIN_NUMBER.matcher(token).matches() ? Double.valueOf(token) : OTHER;
        }

        private static int hex(char c) {
            return Character.digit(c, 16);
        }
    }

    /** Fails with an IOException once more than the allowed number of bytes has been read through it. */
    private static final class LimitedInputStream extends FilterInputStream {
        private long left;

        LimitedInputStream(InputStream in, long limit) {
            super(in);
            this.left = limit;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) spend(1);
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) spend(read);
            return read;
        }

        private void spend(long bytes) throws IOException {
            left -= bytes;
            if (left < 0) throw new IOException("Decoded PDF stream limit reached");
        }
    }
}
