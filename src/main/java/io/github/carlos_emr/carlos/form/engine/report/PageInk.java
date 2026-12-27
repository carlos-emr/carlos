/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.report;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.BitSet;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

/** What is printed on a page, or in the strip along its lower or upper edge, as a fine grid. Text of the engine goes only where nothing is. */
final class PageInk {
    /** Height of the strip in points. */
    static final float STRIP = 48;

    /** Of the page as it is read. The whole page is counted from its lower edge. */
    enum Edge { LOWER, UPPER, WHOLE }

    private static final PageInk NONE = new PageInk(new BitSet[0]);
    private static final int FINE = 2;
    /** Darkest shade that still counts as paper: a scan is not perfectly white. */
    private static final int PAPER = 225;

    /** From the edge into the page; a set bit is a printed place. */
    private final BitSet[] rows;

    private PageInk(BitSet[] rows) {
        this.rows = rows;
    }

    static PageInk none() {
        return NONE;
    }

    /** One entry for each page. */
    static PageInk[] ofPages(byte[] pdf, Edge edge) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            var pages = new PageInk[document.getNumberOfPages()];
            for (int i = 0; i < pages.length; i++) {
                var box = document.getPage(i).getCropBox();
                pages[i] = of(document, i, box.getWidth(), box.getHeight(), edge);
            }
            return pages;
        }
    }

    /** @param page counted from 1; it is stretched over a page of this size */
    static PageInk ofPdf(byte[] pdf, int page, float width, float height, Edge edge) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return of(document, page - 1, width, height, edge);
        }
    }

    private static PageInk of(PDDocument document, int index, float width, float height, Edge edge) throws IOException {
        var page = document.getPage(index);
        var box = page.getCropBox();
        boolean turned = page.getRotation() % 180 != 0;
        var strip = strip(width, height, edge);
        var graphics = strip.createGraphics();
        try {
            graphics.setBackground(Color.WHITE);
            if (edge != Edge.UPPER) graphics.translate(0, strip.getHeight() - Math.round(height * FINE));
            new PDFRenderer(document).renderPageToGraphics(index, graphics, width * FINE / (turned ? box.getHeight() : box.getWidth()), height * FINE / (turned ? box.getWidth() : box.getHeight()));
        } finally {
            graphics.dispose();
        }
        return of(strip, edge);
    }

    /** An image stretched over a page of this size. Every point of the image counts, however much it is reduced or enlarged. */
    static PageInk ofImage(byte[] bytes, float width, float height, Edge edge) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null) throw new IOException("Not an image");
        var strip = strip(width, height, edge);
        double across = (double) strip.getWidth() / image.getWidth();
        double down = (double) height * FINE / image.getHeight();
        int part = (int) Math.min(image.getHeight(), Math.ceil(strip.getHeight() / down) + 1);
        int first = edge == Edge.UPPER ? 0 : Math.max(0, image.getHeight() - part);
        int stripWidth = strip.getWidth();
        int stripHeight = strip.getHeight();
        for (int y = first; y < Math.min(image.getHeight(), first + part); y++) {
            double rawTop = edge == Edge.UPPER ? y * down : stripHeight - (image.getHeight() - y) * down;
            double rawBottom = edge == Edge.UPPER ? (y + 1) * down : stripHeight - (image.getHeight() - y - 1) * down;
            int rowStart = Math.max(0, (int) Math.floor(rawTop));
            int rowEnd = Math.min(stripHeight, Math.max(rowStart + 1, (int) Math.ceil(rawBottom)));
            if (rowStart >= stripHeight || rowEnd <= 0) continue;
            for (int x = 0; x < image.getWidth(); x++) {
                int colour = image.getRGB(x, y);
                if (!isInk(colour, colour >>> 24)) continue;
                int colStart = Math.min(stripWidth - 1, Math.max(0, (int) Math.floor(x * across)));
                int colEnd = Math.min(stripWidth, Math.max(colStart + 1, (int) Math.ceil((x + 1) * across)));
                for (int row = rowStart; row < rowEnd; row++) {
                    for (int col = colStart; col < colEnd; col++) {
                        strip.setRGB(col, row, 0);
                    }
                }
            }
        }
        return of(strip, edge);
    }

    private static BufferedImage strip(float width, float height, Edge edge) {
        float high = edge == Edge.WHOLE ? height : STRIP;
        var strip = new BufferedImage(Math.max(1, Math.round(width * FINE)), Math.max(1, Math.round(high * FINE)), BufferedImage.TYPE_INT_RGB);
        var graphics = strip.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, strip.getWidth(), strip.getHeight());
        graphics.dispose();
        return strip;
    }

    private static PageInk of(BufferedImage strip, Edge edge) {
        return new PageInk(IntStream.range(0, strip.getHeight()).mapToObj(row -> {
            var ink = new BitSet(strip.getWidth());
            int y = edge == Edge.UPPER ? row : strip.getHeight() - 1 - row;
            for (int x = 0; x < strip.getWidth(); x++) if (isInk(strip.getRGB(x, y), 255)) ink.set(x);
            return ink;
        }).toArray(BitSet[]::new));
    }

    private static boolean isInk(int colour, int opacity) {
        return opacity > 32 && Math.min(colour >> 16 & 255, Math.min(colour >> 8 & 255, colour & 255)) < PAPER;
    }

    /** Whether nothing is printed between these edges, in points from the left and from the edge of the strip. */
    boolean isFree(float left, float bottom, float right, float top) {
        for (int row = Math.max(0, (int) (bottom * FINE)); row < Math.min(rows.length, Math.ceil(top * FINE)); row++) {
            int ink = rows[row].nextSetBit(Math.max(0, (int) (left * FINE)));
            if (ink >= 0 && ink < right * FINE) return false;
        }
        return true;
    }
}
