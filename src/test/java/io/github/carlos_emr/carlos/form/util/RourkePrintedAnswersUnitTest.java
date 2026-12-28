/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.util;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.renderers.DataRenderable;
import net.sf.jasperreports.renderers.Renderable;
import net.sf.jasperreports.renderers.SimpleDataRenderer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fills the Rourke 2017 and 2020 print templates with one answer at a time and looks where its mark lands.
 *
 * <p>The paper asks for a check (no concerns) or an X (concerns) in the circle in front of each item, so a mark that
 * is missing or stands in the circle of another item tells the reader of the print something the clinician never
 * recorded. {@code form/rourke2017-circles.txt} and {@code form/rourke2020-circles.txt} hold the circle of every
 * answer as measured on the scanned pages, independently of the templates.</p>
 */
@Tag("unit")
@Tag("report")
@DisplayName("Rourke 2017 and 2020 printed answers")
class RourkePrintedAnswersUnitTest {

    /** Answers the 2020 screen asks although the 2020 paper has no circle for them, with the page they print on. */
    private static final Map<String, Integer> WITHOUT_A_CIRCLE_2020 =
            Map.of("p1_supplementationSolids1m", 1, "p4_injuryMatches24m", 4);
    private static final String CHECKED = "checked='checked'";
    /** A mark is 20 by 24 points and rows are at least 19 points apart. */
    private static final double NEAR = 9.5;

    private record Circle(int page, String answer, int x, int y) { }

    private record Mark(double x, double y, String image) { }

    private record Filled(List<Mark> marks, List<JRPrintText> texts) { }

    static Stream<Arguments> pages() {
        return Stream.of("2017", "2020").flatMap(edition ->
                IntStream.rangeClosed(1, 4).mapToObj(page -> Arguments.of(edition, page)));
    }

    @ParameterizedTest(name = "Rourke {0} page {1}")
    @MethodSource("pages")
    void shouldPrintOneMarkInItsOwnCircle_forEveryAnswer(String edition, int page) throws Exception {
        List<Circle> circles = circles(edition, page);
        Page paper = new Page(edition, page);
        List<String> problems = new ArrayList<>();
        for (Circle circle : circles) {
            if (circle.answer().matches(".*supplementation\\d.*")) continue; // stands for several answers, see below
            for (String kind : List.of("check", "cross")) {
                String answer = circle.answer() + (kind.equals("check") ? "Ok" : "OkConcerns");
                List<Mark> marks = paper.fill(Map.of(answer, CHECKED)).marks();
                if (marks.size() != 1) {
                    problems.add(answer + " prints " + marks.size() + " marks");
                } else if (!marks.getFirst().image().equals(kind)) {
                    problems.add(answer + " prints a " + marks.getFirst().image());
                } else if (!marks(circle, marks.getFirst(), circles)) {
                    problems.add(answer + " prints at " + nearest(marks.getFirst(), circles).answer() + ", "
                            + marks.getFirst());
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    @ParameterizedTest(name = "Rourke {0} page {1}")
    @MethodSource("pages")
    void shouldKnowACircle_forEveryAnswerTheScreenAsks(String edition, int page) throws Exception {
        Set<String> known = circles(edition, page).stream().map(Circle::answer)
                .filter(answer -> !answer.matches(".*supplementation\\d.*")).collect(Collectors.toCollection(TreeSet::new));
        if (edition.equals("2020")) {
            WITHOUT_A_CIRCLE_2020.forEach((answer, on) -> {
                if (on == page) known.add(answer);
            });
        }
        assertThat(asked(edition, page)).isEqualTo(known);
    }

    @ParameterizedTest(name = "Rourke {0} page {1}")
    @MethodSource("pages")
    void shouldFindTheCircleOnThePaper_forEveryAnswer(String edition, int page) throws Exception {
        BufferedImage paper;
        try (InputStream scan = resource("/oscar/form/rourke" + edition + "/page" + page + ".png")) {
            paper = ImageIO.read(scan);
        }
        double scale = paper.getWidth() / 1700.0;
        List<Circle> circles = circles(edition, page);
        assertThat(circles).isNotEmpty().filteredOn(circle -> !isPrintedCircle(paper, scale, circle))
                .as("answers without a printed circle").isEmpty();
    }

    @ParameterizedTest(name = "Rourke {0} page {1}")
    @MethodSource("pages")
    void shouldMarkSupplementation_whenAllItsAnswersAgree(String edition, int page) throws Exception {
        List<Circle> circles = circles(edition, page);
        Page paper = new Page(edition, page);
        for (Circle summary : circles) {
            if (!summary.answer().matches(".*supplementation\\d.*")) continue;
            String stem = summary.answer().replaceFirst("supplementation", "supplementation(Water|OtherFluids|Solids)");
            List<String> answers = asked(edition, page).stream().filter(answer -> answer.matches(stem)).toList();
            assertThat(answers).hasSizeBetween(2, 3);
            for (String kind : List.of("check", "cross")) {
                String suffix = kind.equals("check") ? "Ok" : "OkConcerns";
                Map<String, String> values = answers.stream().collect(Collectors.toMap(answer -> answer + suffix, answer -> CHECKED));
                assertThat(paper.fill(values).marks()).as("%s %s", summary, kind).hasSize(answers.size() + 1)
                        .allMatch(mark -> mark.image().equals(kind))
                        .anyMatch(mark -> marks(summary, mark, circles));
                values.remove(answers.getFirst() + suffix);
                assertThat(paper.fill(values).marks()).as("part of %s %s", summary, kind).hasSize(answers.size() - 1)
                        .noneMatch(mark -> marks(summary, mark, circles));
            }
        }
    }

    /** "Matches" shares a circle with carbon monoxide, smoke detectors and burns on the 2020 paper. */
    @Test
    void shouldMarkMatchesBesideItsWord_onThePaperThatHasNoCircleForIt() throws Exception {
        Page paper = new Page("2020", 4);
        Circle row = circle("2020", 4, "p4_smokeSafety24m");
        for (String kind : List.of("check", "cross")) {
            String suffix = kind.equals("check") ? "Ok" : "OkConcerns";
            Filled filled = paper.fill(Map.of("p4_injuryMatches24m" + suffix, CHECKED));

            assertThat(filled.marks()).singleElement().satisfies(mark -> {
                assertThat(mark.image()).isEqualTo(kind);
                assertThat(mark.y()).isBetween(row.y() - NEAR, row.y() + NEAR);
                // The row's last word is "Matches"; it ends at 1457 of the 1640 points up to the border.
                assertThat(mark.x()).isBetween(1467.0, 1485.0);
            });
            assertThat(nearest(filled.marks().getFirst(), circles("2020", 4)).answer())
                    .isNotEqualTo("p4_smokeSafety24m");
        }
    }

    /** The 2020 screen still asks about solids at one month; the 2020 paper lists only water and other fluids. */
    @Test
    void shouldNameSolidsBesideItsMark_onThePaperThatNoLongerListsIt() throws Exception {
        Page paper = new Page("2020", 1);
        Circle row = circle("2020", 1, "p1_supplementationOtherFluids1m");
        for (String kind : List.of("check", "cross")) {
            String suffix = kind.equals("check") ? "Ok" : "OkConcerns";
            Filled filled = paper.fill(Map.of("p1_supplementationSolids1m" + suffix, CHECKED));

            assertThat(filled.marks()).singleElement().satisfies(mark -> {
                assertThat(mark.image()).isEqualTo(kind);
                assertThat(mark.y()).isBetween(row.y() - NEAR, row.y() + NEAR);
                // "other fluids" ends at 1482 points.
                assertThat(mark.x()).isBetween(1492.0, 1510.0);
            });
            assertThat(filled.texts()).filteredOn(text -> "solids".equals(text.getFullText())).singleElement()
                    .satisfies(text -> {
                        assertThat(text.getX()).isBetween(1500, 1530);
                        assertThat(text.getY() + text.getHeight() / 2.0).isBetween(row.y() - NEAR, row.y() + NEAR);
                    });
        }
        assertThat(paper.fill(Map.of()).texts()).noneMatch(text -> "solids".equals(text.getFullText()));
    }

    private static boolean marks(Circle circle, Mark mark, List<Circle> circles) {
        return Math.hypot(mark.x() - circle.x(), mark.y() - circle.y()) < NEAR && nearest(mark, circles).equals(circle);
    }

    private static Circle nearest(Mark mark, List<Circle> circles) {
        return circles.stream()
                .min(Comparator.comparingDouble(circle -> Math.hypot(mark.x() - circle.x(), mark.y() - circle.y())))
                .orElseThrow();
    }

    /** Whether the paper is empty at this place and has ink all the way round it. */
    private static boolean isPrintedCircle(BufferedImage paper, double scale, Circle circle) {
        int reach = (int) Math.ceil(9 * scale);
        int centreX = (int) Math.round(circle.x() * scale);
        int centreY = (int) Math.round(circle.y() * scale);
        int inside = 0;
        int inkInside = 0;
        BitSet inkedDirections = new BitSet(16);
        for (int dy = -reach; dy <= reach; dy++) {
            for (int dx = -reach; dx <= reach; dx++) {
                double distance = Math.hypot(dx, dy) / scale;
                // The red channel: the 2020 paper prints its new items in teal.
                boolean ink = (paper.getRGB(centreX + dx, centreY + dy) >> 16 & 255) < 170;
                if (distance <= 3) {
                    inside++;
                    if (ink) inkInside++;
                } else if (ink && distance >= 4.5 && distance <= 9) {
                    inkedDirections.set((int) ((Math.atan2(dy, dx) + Math.PI) / (2 * Math.PI) * 16) % 16);
                }
            }
        }
        return inkInside <= inside / 10 && inkedDirections.cardinality() == 16;
    }

    /** The answers one page of the form offers: the ones drawn by the answer tag and the ones written out. */
    private static Set<String> asked(String edition, int page) throws Exception {
        String name = (edition.equals("2017") ? "formrourke" : "formRourke") + edition + "p" + page + ".jsp";
        String jsp = Files.readString(Path.of(System.getProperty("basedir", "."), "src/main/webapp/WEB-INF/jsp/form", name));
        Set<String> answers = new TreeSet<>();
        for (String pattern : List.of("sectionName=\"(p\\d_\\w+)\"", "name=\"(p\\d_\\w+)OkConcerns\"")) {
            Pattern.compile(pattern).matcher(jsp).results().forEach(found -> answers.add(found.group(1)));
        }
        return answers;
    }

    private static Circle circle(String edition, int page, String answer) throws Exception {
        return circles(edition, page).stream().filter(circle -> circle.answer().equals(answer)).findFirst().orElseThrow();
    }

    private static List<Circle> circles(String edition, int page) throws Exception {
        List<Circle> circles = new ArrayList<>();
        try (var lines = new BufferedReader(new InputStreamReader(
                resource("/form/rourke" + edition + "-circles.txt"), StandardCharsets.UTF_8))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                if (line.startsWith("#")) continue;
                String[] field = line.split(" ");
                Circle circle = new Circle(Integer.parseInt(field[0]), field[1], Integer.parseInt(field[2]), Integer.parseInt(field[3]));
                if (circle.page() == page) circles.add(circle);
            }
        }
        return circles;
    }

    private static InputStream resource(String name) {
        InputStream input = RourkePrintedAnswersUnitTest.class.getResourceAsStream(name);
        assertThat(input).as(name).isNotNull();
        return input;
    }

    /** One compiled template with its own check and X; the background is replaced because only positions matter. */
    private static final class Page {
        private final String edition;
        private final int page;
        private final JasperReport template;
        private final Map<String, Object> images = new HashMap<>();
        private final byte[] check;
        private final byte[] cross;

        private Page(String edition, int page) throws Exception {
            this.edition = edition;
            this.page = page;
            String directory = "/oscar/form/rourke" + edition + "/";
            try (InputStream input = resource(directory + "page" + page + ".jrxml")) {
                template = JasperCompileManager.getInstance(Rourke2020PdfReport.context()).compile(input);
            }
            check = bytes(directory + "check.png");
            cross = bytes(directory + "cross.png");
            images.put("check_image", getClass().getResource(directory + "check.png").toString());
            images.put("cross_image", getClass().getResource(directory + "cross.png").toString());
            boolean renderable = Arrays.stream(template.getParameters()).anyMatch(parameter ->
                    parameter.getName().equals("background_image") && Renderable.class.equals(parameter.getValueClass()));
            Object background = renderable ? SimpleDataRenderer.getInstance(check) : images.get("check_image");
            images.put("background_image", background);
        }

        private static byte[] bytes(String name) throws Exception {
            try (InputStream input = resource(name)) {
                return input.readAllBytes();
            }
        }

        private Filled fill(Map<String, String> values) throws Exception {
            Map<String, Object> parameters = new HashMap<>(images);
            parameters.putAll(values);
            var textsForPrint = Rourke2020PdfReport.texts(Rourke2020PdfReport.fontFamily("Rourke " + edition));
            var print = Rourke2020PdfReport.fill(textsForPrint, template,
                    () -> resource("/oscar/form/rourke" + edition + "/page" + page + ".jrxml"), parameters, page,
                    edition.equals("2017") ? Rourke2020PdfReport.Edition.GUIDE_2017 : Rourke2020PdfReport.Edition.GUIDE_2020);
            assertThat(print.getPages()).hasSize(1);
            List<Mark> marks = new ArrayList<>();
            List<JRPrintText> texts = new ArrayList<>();
            for (JRPrintElement element : print.getPages().getFirst().getElements()) {
                if (element instanceof JRPrintText text) texts.add(text);
                // The paper itself is as wide as the page; a mark without an answer has no picture.
                if (!(element instanceof JRPrintImage image) || image.getWidth() > 1000 || image.getRenderer() == null) continue;
                byte[] data = ((DataRenderable) image.getRenderer()).getData(Rourke2020PdfReport.context());
                String kind = Arrays.equals(data, check) ? "check" : Arrays.equals(data, cross) ? "cross" : "unknown";
                marks.add(new Mark(image.getX() + image.getWidth() / 2.0, image.getY() + image.getHeight() / 2.0, kind));
            }
            return new Filled(marks, texts);
        }
    }
}
