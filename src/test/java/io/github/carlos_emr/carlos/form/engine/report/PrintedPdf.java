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

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/** What a reader sees in a finished PDF, read back with a library that did not write it. */
public final class PrintedPdf {
    /** One run of text with the start of its baseline, measured in points from the bottom left corner. */
    record Run(int page, String text, float x, float y, float size, float width) { }

    private PrintedPdf() { }

    public static List<String> pages(byte[] pdf) {
        try (var document = Loader.loadPDF(pdf)) {
            var pages = new ArrayList<String>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                var stripper = new PDFTextStripper();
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
            var stripper = new PDFTextStripper() {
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
            var stripper = new PDFTextStripper() {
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
