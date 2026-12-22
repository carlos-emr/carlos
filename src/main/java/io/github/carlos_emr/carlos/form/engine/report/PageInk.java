/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

/** What is printed in the strip along the lower edge of a page, as a fine grid. Text of the engine goes only where nothing is. */
final class PageInk {
    /** Height of the strip in points. */
    static final float STRIP = 48;
    private static final PageInk NONE = new PageInk(new BitSet[0]);
    private static final int FINE = 2;
    /** Darkest shade that still counts as paper: a scan is not perfectly white. */
    private static final int PAPER = 225;

    /** From the lower edge up; a set bit is a printed place. */
    private final BitSet[] rows;

    private PageInk(BitSet[] rows) {
        this.rows = rows;
    }

    static PageInk none() {
        return NONE;
    }

    /** One entry for each page. */
    static PageInk[] ofPages(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            var pages = new PageInk[document.getNumberOfPages()];
            for (int i = 0; i < pages.length; i++) {
                var box = document.getPage(i).getCropBox();
                pages[i] = of(document, i, box.getWidth(), box.getHeight());
            }
            return pages;
        }
    }

    /** @param page counted from 1; it is stretched over a page of this size */
    static PageInk ofPdf(byte[] pdf, int page, float width, float height) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return of(document, page - 1, width, height);
        }
    }

    private static PageInk of(PDDocument document, int index, float width, float height) throws IOException {
        var page = document.getPage(index);
        var box = page.getCropBox();
        boolean turned = page.getRotation() % 180 != 0;
        var strip = strip(width);
        var graphics = strip.createGraphics();
        try {
            graphics.setBackground(Color.WHITE);
            graphics.translate(0, strip.getHeight() - Math.round(height * FINE));
            new PDFRenderer(document).renderPageToGraphics(index, graphics, width * FINE / (turned ? box.getHeight() : box.getWidth()), height * FINE / (turned ? box.getWidth() : box.getHeight()));
        } finally {
            graphics.dispose();
        }
        return of(strip);
    }

    /** An image stretched over a page of this size. Every point of the image counts, however much it is reduced. */
    static PageInk ofImage(byte[] bytes, float width, float height) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image == null) throw new IOException("Not an image");
        var strip = strip(width);
        double across = (double) strip.getWidth() / image.getWidth();
        double down = (double) height * FINE / image.getHeight();
        for (int y = (int) Math.max(0, image.getHeight() - strip.getHeight() / down - 1); y < image.getHeight(); y++) {
            int row = (int) (strip.getHeight() - (image.getHeight() - y) * down);
            for (int x = 0; x < image.getWidth(); x++) {
                int colour = image.getRGB(x, y);
                if (row >= 0 && isInk(colour, colour >>> 24)) strip.setRGB((int) (x * across), row, 0);
            }
        }
        return of(strip);
    }

    private static BufferedImage strip(float width) {
        var strip = new BufferedImage(Math.max(1, Math.round(width * FINE)), Math.round(STRIP * FINE), BufferedImage.TYPE_INT_RGB);
        var graphics = strip.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, strip.getWidth(), strip.getHeight());
        graphics.dispose();
        return strip;
    }

    private static PageInk of(BufferedImage strip) {
        return new PageInk(IntStream.range(0, strip.getHeight()).mapToObj(row -> {
            var ink = new BitSet(strip.getWidth());
            for (int x = 0; x < strip.getWidth(); x++) if (isInk(strip.getRGB(x, strip.getHeight() - 1 - row), 255)) ink.set(x);
            return ink;
        }).toArray(BitSet[]::new));
    }

    private static boolean isInk(int colour, int opacity) {
        return opacity > 32 && Math.min(colour >> 16 & 255, Math.min(colour >> 8 & 255, colour & 255)) < PAPER;
    }

    /** Whether nothing is printed between these edges, in points from the lower left corner. */
    boolean isFree(float left, float bottom, float right, float top) {
        for (int row = Math.max(0, (int) (bottom * FINE)); row < Math.min(rows.length, Math.ceil(top * FINE)); row++) {
            int ink = rows[row].nextSetBit(Math.max(0, (int) (left * FINE)));
            if (ink >= 0 && ink < right * FINE) return false;
        }
        return true;
    }
}
