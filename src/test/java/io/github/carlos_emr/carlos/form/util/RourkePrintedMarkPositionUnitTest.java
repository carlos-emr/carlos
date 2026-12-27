/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.util;

import java.awt.geom.Point2D;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import net.sf.jasperreports.engine.JRException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.util.Matrix;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Prints one answer at a time on the Rourke 2017 and 2020 records and checks that its mark stands at the
 * circle of the question that was answered.
 *
 * <p>The questions and their circles are part of the scanned page the templates print behind the marks, so
 * no template expression can show that a mark belongs to its row. The circle centres below were measured on
 * those scans ({@code rourke2017/page<N>.png}, {@code rourke2020/page<N>.png}), beside the text quoted with
 * each of them, in the 1700 by 2200 units of the page. Neighbouring rows are about 20 units apart.
 */
@Tag("unit")
@Tag("report")
class RourkePrintedMarkPositionUnitTest {
    private static final double PAGE_HEIGHT = 2200;

    private interface Printer {
        void write(ByteArrayOutputStream output, Properties record, List<Integer> pages) throws JRException;
    }

    private static Arguments row2017(int page, String question, String text, double x, double y) {
        Printer printer = Rourke2017PdfReport::write;
        return arguments("2017", printer, page, question, text, x, y);
    }

    private static Arguments row2020(int page, String question, String text, double x, double y) {
        Printer printer = Rourke2020PdfReport::write;
        return arguments("2020", printer, page, question, text, x, y);
    }

    static Stream<Arguments> questions() {
        return Stream.of(
                row2017(1, "p1_hotWater", "Hot water <49C/Bath safety", 80, 1000),
                row2017(1, "p1_pacifier", "Pacifier use", 80, 1049),
                row2017(4, "p4_points2body18m", "Points to several different body parts", 79, 1416),
                row2017(4, "p4_getAttn18m", "Tries to get your attention to show you something", 79, 1435),
                row2017(4, "p4_recsName18m", "Turns/Responds when name is called", 79, 1455),
                row2017(4, "p4_feedsSelf18m", "Feeds self with spoon with little spilling", 79, 1591),
                row2017(4, "p4_walksbackAlone18m", "Walks alone", 389, 1591),
                row2017(4, "p4_eyes48m", "4-5 years: Eyes (red reflex)/Visual acuity", 1139, 1716),
                row2017(4, "p4_hearing48m", "4-5 years: Hearing inquiry", 1439, 1716),
                row2020(1, "p1_nightWaking", "Night waking", 606, 913),
                row2020(1, "p1_crying", "Crying", 606, 938),
                row2020(1, "p1_pFatigue", "Parental fatigue/Postpartum depression", 606, 986),
                row2020(1, "p1_makingEndsMeetInquiry", "Inquire re: difficulty making ends meet", 606, 1010),
                row2020(2, "p2_iron6m", "6 months: Iron containing foods", 1135, 772),
                row2020(2, "p2_allergenic6m", "6 months: Allergenic foods", 1135, 817),
                row2020(3, "p3_independentSelfFeed15m", "15 months: Independent/self-feeding", 1139, 815),
                row2020(3, "p3_inquireVegetarian15m", "15 months: Inquire re: vegetarian diets", 1139, 836),
                row2020(3, "p3_SafeSleep", "Safe sleep", 80, 998),
                row2020(3, "p3_poisons", "Poisons; PCC#", 80, 1019),
                row2020(3, "p3_firearmSafety", "Firearm safety", 80, 1041),
                row2020(3, "p3_pacifier", "Pacifier use", 80, 1062),
                row2020(3, "p3_hotWater", "Bath safety/Burns", 80, 1084),
                row2020(3, "p3_smokeSafety", "Carbon monoxide/Smoke detectors", 80, 1105));
    }

    @ParameterizedTest(name = "{0} page {2}: {4}")
    @MethodSource("questions")
    @DisplayName("should print the mark of an answer at the circle of its own question")
    void shouldPrintMark_atCircleOfItsQuestion(String edition, Printer printer, int page, String question, String text,
            double circleX, double circleY) throws Exception {
        for (String answer : List.of("Ok", "OkConcerns")) {
            Properties record = new Properties();
            record.setProperty(question + answer, "x");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            printer.write(output, record, List.of(page));

            List<Point2D> marks = marks(output.toByteArray());

            assertThat(marks).as("marks for %s%s", question, answer).hasSize(1);
            assertThat(marks.getFirst().getY()).as("height of the mark for %s%s", question, answer)
                    .isBetween(circleY - 5, circleY + 5);
            assertThat(marks.getFirst().getX()).as("column of the mark for %s%s", question, answer)
                    .isBetween(circleX - 6, circleX + 6);
        }
    }

    /** The centres of the images drawn over the page's scan, measured from its top left corner. */
    private static List<Point2D> marks(byte[] pdf) throws IOException {
        List<Point2D> marks = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDPage page = document.getPage(0);
            new ImagePlacements(marks).processPage(page);
        }
        return marks;
    }

    private static final class ImagePlacements extends PDFStreamEngine {
        private final List<Point2D> marks;

        private ImagePlacements(List<Point2D> marks) {
            this.marks = marks;
            addOperator(new Concatenate(this));
            addOperator(new Save(this));
            addOperator(new Restore(this));
            addOperator(new DrawObject(this));
        }

        @Override
        protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
            if ("Do".equals(operator.getName())) {
                Matrix placed = getGraphicsState().getCurrentTransformationMatrix();
                if (placed.getScalingFactorY() < PAGE_HEIGHT / 2) {
                    marks.add(new Point2D.Double(placed.getTranslateX() + placed.getScalingFactorX() / 2,
                            PAGE_HEIGHT - placed.getTranslateY() - placed.getScalingFactorY() / 2));
                }
            } else {
                super.processOperator(operator, operands);
            }
        }
    }
}
