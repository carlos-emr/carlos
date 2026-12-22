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

import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.util.Vector;

/**
 * The characters of a PDF in the order in which they were drawn, without white space and without those that a clipping path or
 * the edge of the page cuts off. The usual text extraction returns cut off text as well, which would prove too much.
 */
final class VisibleText extends PDFGraphicsStreamEngine {
    private static final int NO_CLIP = -1;
    private final StringBuilder text;
    private final GeneralPath path = new GeneralPath();
    private int clip = NO_CLIP;

    private VisibleText(PDPage page, StringBuilder text) {
        super(page);
        this.text = text;
    }

    static String of(byte[] pdf) throws IOException {
        var text = new StringBuilder();
        try (var document = Loader.loadPDF(pdf)) {
            for (PDPage page : document.getPages()) new VisibleText(page, text).processPage(page);
        }
        return PrintedAnswers.compact(text.toString());
    }

    @Override
    protected void showGlyph(Matrix place, PDFont font, int code, Vector advance) throws IOException {
        // A point a little above the baseline in the middle of the character.
        Point2D middle = place.transformPoint(advance.getX() / 2, 0.2f);
        String character = font.toUnicode(code);
        if (character != null && getGraphicsState().getCurrentClippingPath().contains(middle)) text.append(character);
    }

    @Override
    public void appendRectangle(Point2D first, Point2D second, Point2D third, Point2D fourth) {
        path.moveTo(first.getX(), first.getY());
        path.lineTo(second.getX(), second.getY());
        path.lineTo(third.getX(), third.getY());
        path.lineTo(fourth.getX(), fourth.getY());
        path.closePath();
    }

    @Override
    public void clip(int rule) {
        clip = rule;
    }

    @Override
    public void moveTo(float x, float y) {
        path.moveTo(x, y);
    }

    @Override
    public void lineTo(float x, float y) {
        if (path.getCurrentPoint() == null) path.moveTo(x, y);
        else path.lineTo(x, y);
    }

    @Override
    public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) {
        if (path.getCurrentPoint() == null) path.moveTo(x3, y3);
        else path.curveTo(x1, y1, x2, y2, x3, y3);
    }

    @Override
    public Point2D getCurrentPoint() {
        return path.getCurrentPoint();
    }

    @Override
    public void closePath() {
        if (path.getCurrentPoint() != null) path.closePath();
    }

    /** The clipping operator takes effect after the path has been painted. */
    @Override
    public void endPath() {
        if (clip != NO_CLIP) {
            path.setWindingRule(clip == Path2D.WIND_EVEN_ODD ? Path2D.WIND_EVEN_ODD : Path2D.WIND_NON_ZERO);
            getGraphicsState().intersectClippingPath(path);
            clip = NO_CLIP;
        }
        path.reset();
    }

    @Override
    public void strokePath() {
        endPath();
    }

    @Override
    public void fillPath(int rule) {
        endPath();
    }

    @Override
    public void fillAndStrokePath(int rule) {
        endPath();
    }

    @Override
    public void drawImage(PDImage image) { }

    @Override
    public void shadingFill(COSName name) { }
}
