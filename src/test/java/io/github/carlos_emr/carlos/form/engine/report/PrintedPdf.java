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

import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.OperatorProcessor;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.util.Vector;

/** What a reader sees in a finished PDF, read back with a library that did not write it. */
public final class PrintedPdf {
    /** One run of text with the start of its baseline, measured in points from the bottom left corner. */
    record Run(int page, String text, float x, float y, float size, float width) { }

    private PrintedPdf() { }

    /**
     * Leaves out every letter that is not wholly inside the clipping path or the paper, because nobody can read it. The printer of a
     * document sheet draws a line that touches the end of a page on both pages and clips it on one of them.
     */
    private static class VisibleText extends PDFTextStripper {
        /** Heights in a letter without a tail, as parts of the size of the font. */
        private static final float[] HEIGHTS = {0.02f, 0.5f};
        private final GeneralPath path = new GeneralPath();
        private boolean isClip;

        VisibleText() {
            on("m", at -> move(at[0], at[1]));
            on("l", at -> line(at[0], at[1]));
            on("c", at -> {
                Point2D.Float first = transformedPoint(at[0], at[1]);
                Point2D.Float second = transformedPoint(at[2], at[3]);
                Point2D.Float end = transformedPoint(at[4], at[5]);
                path.curveTo(first.x, first.y, second.x, second.y, end.x, end.y);
            });
            on("h", _ -> path.closePath());
            on("re", at -> {
                move(at[0], at[1]);
                line(at[0] + at[2], at[1]);
                line(at[0] + at[2], at[1] + at[3]);
                line(at[0], at[1] + at[3]);
                path.closePath();
            });
            for (String clip : List.of("W", "W*")) on(clip, _ -> isClip = true);
            for (String end : List.of("n", "S", "s", "f", "F", "f*", "B", "B*", "b", "b*")) on(end, _ -> end());
        }

        private void on(String name, Consumer<float[]> action) {
            addOperator(new OperatorProcessor(this) {
                @Override
                public void process(Operator operator, List<COSBase> operands) {
                    var numbers = new float[operands.size()];
                    for (int i = 0; i < numbers.length; i++) numbers[i] = ((COSNumber) operands.get(i)).floatValue();
                    action.accept(numbers);
                }

                @Override
                public String getName() {
                    return name;
                }
            });
        }

        private void move(float x, float y) {
            Point2D.Float point = transformedPoint(x, y);
            path.moveTo(point.x, point.y);
        }

        private void line(float x, float y) {
            Point2D.Float point = transformedPoint(x, y);
            path.lineTo(point.x, point.y);
        }

        /** A clipping path counts from the end of the path on. */
        private void end() {
            if (isClip) getGraphicsState().intersectClippingPath(new GeneralPath(path));
            isClip = false;
            path.reset();
        }

        @Override
        protected void showGlyph(Matrix place, PDFont font, int code, Vector displacement) throws IOException {
            var clip = getGraphicsState().getCurrentClippingPath();
            for (float height : HEIGHTS) if (!clip.contains(place.transformPoint(displacement.getX() / 2, height))) return;
            super.showGlyph(place, font, code, displacement);
        }
    }

    public static List<String> pages(byte[] pdf) {
        try (var document = Loader.loadPDF(pdf)) {
            var pages = new ArrayList<String>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                var stripper = new VisibleText();
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages.add(stripper.getText(document));
            }
            return pages;
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    static List<Run> runs(byte[] pdf) {
        try (var document = Loader.loadPDF(pdf)) {
            var runs = new ArrayList<Run>();
            var stripper = new VisibleText() {
                @Override
                protected void writeString(String text, List<TextPosition> places) {
                    TextPosition first = places.getFirst();
                    TextPosition last = places.getLast();
                    runs.add(new Run(getCurrentPageNo(), text, first.getTextMatrix().getTranslateX(), first.getTextMatrix().getTranslateY(),
                            first.getTextMatrix().getScalingFactorX(), last.getTextMatrix().getTranslateX() + last.getWidth() - first.getTextMatrix().getTranslateX()));
                }
            };
            stripper.getText(document);
            return runs;
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /** Every word with the start of its baseline from the top left corner, as a person measures on the paper. */
    static List<Run> words(byte[] pdf) {
        return words(pdf, _ -> true);
    }

    static List<Run> boldWords(byte[] pdf) {
        return words(pdf, place -> place.getFont().getName().contains("Bold"));
    }

    private static List<Run> words(byte[] pdf, Predicate<TextPosition> wanted) {
        try (var document = Loader.loadPDF(pdf)) {
            var words = new ArrayList<Run>();
            var stripper = new VisibleText() {
                @Override
                protected void writeString(String text, List<TextPosition> places) {
                    var word = new StringBuilder();
                    TextPosition first = null;
                    TextPosition last = null;
                    for (TextPosition place : places) {
                        if (place.getUnicode().isBlank() || !wanted.test(place)) {
                            end(word, first, last);
                            first = null;
                        } else {
                            if (first == null) first = place;
                            last = place;
                            word.append(place.getUnicode());
                        }
                    }
                    end(word, first, last);
                }

                private void end(StringBuilder word, TextPosition first, TextPosition last) {
                    if (first != null) words.add(new Run(getCurrentPageNo(), word.toString(), first.getXDirAdj(), first.getYDirAdj(), first.getFontSizeInPt(),
                            last.getXDirAdj() + last.getWidthDirAdj() - first.getXDirAdj()));
                    word.setLength(0);
                }
            };
            stripper.getText(document);
            return words;
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /** Without the line of the engine at the foot. */
    static List<Run> form(byte[] pdf) {
        return runs(pdf).stream().filter(run -> !run.text().contains("printed 2026-12-22")).toList();
    }

    static Run run(byte[] pdf, String text) {
        return runs(pdf).stream().filter(run -> run.text().equals(text)).findFirst().orElseThrow(() -> new AssertionError("Not printed: " + text));
    }

    /** One pixel per point. */
    static BufferedImage image(byte[] pdf, int page) {
        return image(pdf, page, 1);
    }

    static BufferedImage image(byte[] pdf, int page, int pixelsPerPoint) {
        try (var document = Loader.loadPDF(pdf)) {
            return new PDFRenderer(document).renderImage(page - 1, pixelsPerPoint);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }
}
