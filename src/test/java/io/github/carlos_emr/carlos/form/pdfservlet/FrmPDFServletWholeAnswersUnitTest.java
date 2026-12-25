/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/** The original forms print each answer at its own place, and never leave out a part of it without a sign. */
@Tag("unit")
@Tag("form")
class FrmPDFServletWholeAnswersUnitTest {
    private static final float PAPER = 612;
    private static final float MARGIN = 12;
    private static final String BIG = "BaseFont.HELVETICA, 10";
    private static final String BOX = "left, 50, 100, 0, " + BIG + ", _, 250, 150, 12";

    private record Word(int page, String text, float x, float right, float y, float size) { }

    private static final class Printer extends FrmPDFServlet {
        /** Print lists of a test. The others are the ones that CARLOS brings along. */
        final Map<String, Properties> lists = new HashMap<>();

        @Override
        protected Properties getCfgProp(String name) {
            var list = lists.get(name.replace(".txt", ""));
            return list == null ? super.getCfgProp(name) : list;
        }

        byte[] print(MockHttpServletRequest request, int part) throws Exception {
            // The servlet adds ".txt" in the array of the request. A second print of a test needs the names again.
            String list = "__cfgfile" + (part > 0 ? part : "");
            request.setParameter(list, Stream.of(request.getParameterValues(list)).map(name -> name.replace(".txt", "")).toArray(String[]::new));
            return generatePDFDocumentBytes(request, getServletContext(), new ByteArrayOutputStream(), part).toByteArray();
        }
    }

    private final Printer printer = new Printer();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @BeforeEach
    void setUp() throws Exception {
        printer.init(new MockServletConfig(new MockServletContext() {
            @Override
            public InputStream getResourceAsStream(String path) {
                return getClass().getResourceAsStream(path.substring("/WEB-INF/classes".length()));
            }
        }));
        var actor = new LoggedInInfo();
        var provider = new Provider();
        provider.setFirstName("Ada");
        provider.setLastName("FAKE");
        actor.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        request.setParameter("demographic_no", "12");
        form("CounselingNoteForm", "own");
    }

    private void form(String template, String... lists) {
        request.setParameter("__template", template);
        request.setParameter("__cfgfile", lists);
    }

    /** A line of the print list of this test, and the answer for it. */
    private void place(String name, String place, String answer) {
        printer.lists.computeIfAbsent("own", list -> new Properties()).setProperty(name, place);
        if (answer != null) request.setParameter(name, answer);
    }

    private List<Word> print() throws Exception {
        return words(printer.print(request, 0));
    }

    private static List<Word> words(byte[] bytes) throws Exception {
        var words = new ArrayList<Word>();
        try (var pdf = Loader.loadPDF(bytes)) {
            new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> glyphs) {
                    if (text.isBlank()) return;
                    var first = glyphs.getFirst();
                    var last = glyphs.getLast();
                    words.add(new Word(getCurrentPageNo(), text, first.getXDirAdj(), last.getXDirAdj() + last.getWidthDirAdj(),
                            first.getYDirAdj(), first.getFontSizeInPt()));
                }
            }.getText(pdf);
        }
        return words;
    }

    private static Word word(List<Word> words, String text) {
        var found = words.stream().filter(word -> word.text().contains(text)).toList();
        assertThat(found).as(text).hasSize(1);
        return found.getFirst();
    }

    private static String text(List<Word> words, int page) {
        return words.stream().filter(word -> word.page() == page).map(Word::text).collect(Collectors.joining(" "));
    }

    private static String numbered(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(number -> "word" + number).collect(Collectors.joining(" "));
    }

    // The paper is a picture. Measured on it: the boxes under "No" are at 196 to 203, the boxes under "Yes" at 214 to 221.
    @ParameterizedTest
    @CsvSource({"Macerated,657", "IUGR,666", "RetroplacentalClot,676", "EvidenceofAnemia,685", "AutopsyConsented,694",
            "ObviousAnomaly,704"})
    void shouldPrintYesUnderYesAndNoUnderNo_forAStillborn2008(String question, float y) throws Exception {
        form("bcNewBorn2008pg1", "bcNB2008PrintCfgPg1");
        request.setParameter("Section7" + question + "Yes", "on");
        assertThat(print()).filteredOn(word -> "X".equals(word.text()))
                .extracting(Word::text, word -> Math.round(word.x()), word -> Math.round(word.y()))
                .containsExactly(tuple("X", 214, Math.round(y)));
        request.removeParameter("Section7" + question + "Yes");
        request.setParameter("Section7" + question + "No", "on");
        assertThat(print()).filteredOn(word -> "X".equals(word.text()))
                .extracting(Word::text, word -> Math.round(word.x()), word -> Math.round(word.y()))
                .containsExactly(tuple("X", 197, Math.round(y)));
    }

    @Test
    void shouldPrintItsOwnAnswers_onTheThirdNewbornPage() throws Exception {
        form("bcnewborn2", "bcnb2PrintCfgPg2");
        var own = new ArrayList<String>();
        for (String page : List.of("pg2", "pg3")) {
            var names = new ArrayList<>(List.of("formDate", "Signature"));
            for (int row = 1; row <= 13; row++) names.addAll(List.of("11Date" + row, "11List" + row));
            for (String name : names) {
                request.setParameter(page + "_" + name, "FAKE" + page + name);
                if ("pg3".equals(page)) own.add("FAKEpg3" + name);
            }
        }
        String printed = text(print(), 1);
        assertThat(printed.split(" ")).contains(own.toArray(String[]::new));
        assertThat(printed).doesNotContain("FAKEpg2");
    }

    /** The boxes that printed the first line only. A single line stands where it always stood. */
    @ParameterizedTest
    @CsvSource({"bcar1,bcar1PrintCfgPg1,pg1_curMedic,206,360,394,363", "bcar1,bcar1PrintCfgPg1,pg1_operationSpec,220,402,394,414",
            "bcar1,bcar1PrintCfgPg1,pg1_cvOrRespSpec,260,425,394,433", "bcar1,bcar1PrintCfgPg1,pg1_disOtherSpec,548,701,594,713",
            "bcar2,bcar2PrintCfgPg1,ar2_probComment,345,620,594,626", "bcar2,bcar2PrintCfgPg2,ar2_probComment,345,620,594,626",
            "bcbirthsummary2008,bclb2008PrintCfgPg1,birMDPres,385,550,572,571",
            "bcbirthsummary2008,bclb2008PrintCfgPg1,birNurPres,385,586,572,607",
            "bcbirthsummary2008,bclb2008PrintCfgPg1,birOtherPres,385,622,572,642",
            "bcNewBorn2008pg2,bcNB2008PrintCfgPg2,Section16Text,350,450,588,483",
            "bcNewBorn2008pg2,bcNB2008PrintCfgPg2,ProblemsrequiringFollowup,350,543,588,577",
            "bcNewBorn2008pg2,bcNB2008PrintCfgPg3,Section16TextPg3,350,450,588,483",
            "bcNewBorn2008pg2,bcNB2008PrintCfgPg3,ProblemsrequiringFollowupPg3,350,543,588,577",
            "PositionHazardForm,PositionHazardPrint_pg2,Nanotechnology,37,371,578,413", "PositionHazardForm,PositionHazardPrint_pg2,AdditionalNotes,37,565,578,623"})
    void shouldPrintEveryLine_inABoxOfThePaper(String template, String list, String name, float left, float baseline, float right,
                                             float bottom) throws Exception {
        form(template, list);
        request.setParameter(name, "FAKE-one");
        var single = word(print(), "FAKE-one");
        assertThat(single.x()).isEqualTo(left, within(1f));
        assertThat(single.y()).isEqualTo(baseline, within(0.1f));
        assertThat(single.size()).isEqualTo(8);

        request.setParameter(name, "FAKE-one\r\nFAKE-two");
        var words = print();
        var first = word(words, "FAKE-one");
        var second = word(words, "FAKE-two");
        assertThat(second.page()).isEqualTo(first.page());
        assertThat(second.y()).isGreaterThan(first.y() + 5).isLessThanOrEqualTo(bottom);
        assertThat(second.x()).isEqualTo(left, within(1f));
        assertThat(second.right()).isLessThanOrEqualTo(right);
        assertThat(second.size()).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
    }

    /** The column of the type of delivery is 33 points wide. Its neighbours are the hours of labour and the complications. */
    @ParameterizedTest
    @CsvSource({"1,240,228,246", "2,258,246,264", "3,276,264,282", "4,292,282,300", "5,310,300,317"})
    void shouldPrintTheTypeOfDeliveryInItsColumn_onTheAntenatalRecordOf2003(String birth, float baseline, float top, float bottom)
            throws Exception {
        form("bcar1", "bcar1PrintCfgPg1");
        request.setParameter("pg1_laboHr" + birth, "12");
        request.setParameter("pg1_periComp" + birth, "FAKE-complication");
        // The choices of the list on the page.
        for (String type : List.of("SVD", "C-section", "Vacuum", "Forceps", "Vacuum and Forceps", "Forceps Trial and C-section",
                // Own words of the user. No word is broken.
                "Caesarean", "Spontaneous", "Miscarriage", "Emergency C/S", "Spontaneous vaginal delivery")) {
            request.setParameter("pg1_deliType" + birth, type);
            var words = print().stream().filter(word -> word.x() > 210 && word.y() > top && word.y() < bottom).toList();
            var parts = words.stream().filter(word -> word.x() < 279 && !"12".equals(word.text())).toList();
            // A line may end behind the hyphen of C-section.
            assertThat(parts.stream().map(Word::text).collect(Collectors.joining(" ")).replace("C- section", "C-section")).isEqualTo(type);
            assertThat(parts).allSatisfy(word -> {
                assertThat(word.x()).isGreaterThan(word(words, "12").right() + 5);
                assertThat(word.right()).isLessThan(word(words, "FAKE-complication").x() - 2);
                assertThat(word.size()).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
            });
            if (!type.contains(" ") && type.length() < 10 && !type.equals("Caesarean")) {
                assertThat(parts).extracting(Word::size, word -> Math.round(word.y())).containsExactly(tuple(8f, Math.round(baseline)));
                assertThat((parts.getFirst().x() + parts.getFirst().right()) / 2).isEqualTo(258, within(0.5f));
            }
        }
    }

    /**
     * The type of birth on the later editions. The lines of the row and of the column are measured on the paper; a letter may
     * touch the line of the column, as the names of the three columns are close together.
     */
    @ParameterizedTest
    @CsvSource({"2007,1,234,226.3,244.7", "2007,2,252,244.7,263", "2007,3,271,263,281.8", "2007,4,290,281.8,300.1", "2007,5,308,300.1,319.2",
            "2012,1,219,212.7,230.7", "2012,2,238,230.7,248.7", "2012,3,256,248.7,266.7", "2012,4,273,266.7,284.7", "2012,5,292,284.7,303"})
    void shouldPrintTheTypeOfBirthInItsColumn_onTheLaterAntenatalRecords(String edition, String birth, float baseline, float top, float bottom)
            throws Exception {
        boolean older = "2007".equals(edition);
        form("bcar1_" + edition, "bcar1PrintCfgPg1_" + edition);
        request.setParameter("pg1_laboHr" + birth, "12 hrs");
        request.setParameter("pg1_deliWeek" + birth, "40+1");
        request.setParameter("pg1_periComp" + birth, "FAKE-complication");
        // The choices of the list on the page.
        for (String type : List.of("SVD", "C-section", "Vacuum", "Forceps", "Vacuum and Forceps", "Forceps Trial and C-section")) {
            request.setParameter("pg1_deliType" + birth, type);
            var words = print();
            assertThat(words).as(type).extracting(Word::page).containsOnly(1);
            var weeks = word(words, "40+1");
            var parts = words.stream().filter(word -> word.y() > top && word.y() < bottom && word.x() > weeks.x() + 1
                    && !word.text().contains("complication")).toList();
            // A line may end behind the hyphen of C-section.
            assertThat(parts.stream().map(Word::text).collect(Collectors.joining(" ")).replace("C- section", "C-section")).isEqualTo(type);
            assertThat(word(words, "12 hrs").right()).isLessThan(weeks.x() + 0.5f);
            assertThat(parts).as(type).allSatisfy(word -> {
                assertThat(word.x()).isGreaterThan(weeks.right() - 0.5f).isGreaterThan(older ? 177.9f : 198.5f);
                assertThat(word.right()).isLessThan(older ? 218.1f : 228.2f).isLessThan(word(words, "FAKE-complication").x() - 1);
                assertThat(word.size()).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
            });
            // One line stands where it always stood.
            if ("SVD".equals(type)) {
                assertThat(parts).extracting(Word::size, word -> Math.round(word.y())).containsExactly(tuple(older ? 7f : 6f, Math.round(baseline)));
            }
        }
    }

    /** The answers stand on the printed lines, 18 points apart, and the next heading begins below the third one. */
    @ParameterizedTest
    @CsvSource({"1,observation,532", "1,facts,600", "2,observation2,132", "2,facts2,202", "3,observationB,304", "3,factsB,372"})
    void shouldStayOnThePrintedLines_onMentalHealthForm1(int page, String name, float first) throws Exception {
        form("mentalHealthForm1", "mentalHealthForm1Print", "mentalHealthForm1Print_2", "mentalHealthForm1Print_3");
        for (int words : List.of(20, 55, 65, 90, 200)) {
            request.setParameter(name, numbered(words));
            var printed = print();
            var box = printed.stream().filter(word -> word.page() == page && word.text().contains("word")).toList();
            assertThat(box).allSatisfy(word -> {
                assertThat((word.y() - first) % 18).as(words + " words").isEqualTo(0, within(0.1f));
                assertThat(word.y()).isBetween(first - 0.1f, first + 36.1f);
            });
            if (words < 60) {
                assertThat(text(box, page).split("\\s+")).containsExactly(numbered(words).split(" "));
            } else {
                assertThat(text(printed, page)).contains("\u2026 See (a)");
                assertThat(text(printed, 4)).endsWith(numbered(words));
            }
        }
    }

    /** The page writes the street and the city into the first line. The second line has the province and the postal code. */
    @Test
    void shouldLeaveTheNextLineFree_whenAnAddressOfTheCounselingNoteIsLong() throws Exception {
        form("CounselingNoteForm", "CounselingNotePrint");
        request.setParameter("p_address1", "100 FAKE Street, Hamilton");
        request.setParameter("p_address2", "ON, L8L 8L8");
        var ordinary = print();
        assertThat(ordinary).extracting(Word::text, word -> Math.round(word.x()), word -> Math.round(word.y()), Word::size)
                .containsExactlyInAnyOrder(tuple("100 FAKE Street, Hamilton", 355, 99, 9f), tuple("ON, L8L 8L8", 355, 112, 9f));

        String address = "1234 FAKE-Wellington Street North, Unit 12, Hamilton";
        request.setParameter("p_address1", address);
        var words = print();
        assertThat(words).extracting(Word::page, Word::text, word -> Math.round(word.y()))
                .containsExactlyInAnyOrder(tuple(1, address, 99), tuple(1, "ON, L8L 8L8", 112));
        assertThat(word(words, address).size()).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
        // The frame of the paper.
        assertThat(word(words, address).right()).isLessThan(580);
    }

    /** The last column of the visits is so near to the edge that printers may cut it, but its usual answers were always whole. */
    @ParameterizedTest
    @CsvSource({"bcar2,bcar2PrintCfgPg1,pg2_retIn3", "bcar2,bcar2PrintCfgPg2,pg3_retIn3", "bcar2_2007,bcar2PrintCfgPg1_2007,pg2_retIn3",
            "bcar2_2007,bcar2PrintCfgPg2_2007,pg3_retIn3", "bcar2_2012,bcar2PrintCfgPg1_2012,pg2_retIn3"})
    void shouldPrintTheNextVisitInItsRow_whenItIsWholeOnTheSheet(String template, String list, String name) throws Exception {
        form(template, list);
        for (String answer : List.of("prn", "2 weeks", "10 weeks", "3 months", "tomorrow")) {
            request.setParameter(name, answer);
            var words = print();
            assertThat(words).extracting(Word::page).containsOnly(1);
            var printed = words.stream().filter(word -> word.x() > 560 && word.text().equals(answer)).toList();
            assertThat(printed).as(answer).hasSize(1);
            assertThat(printed.getFirst().right()).isLessThan(603);
            assertThat(printed.getFirst().size()).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
        }
    }

    @ParameterizedTest
    @CsvSource({"bcNB2008PrintCfgPg2,ProblemsrequiringFollowup", "bcNB2008PrintCfgPg3,ProblemsrequiringFollowupPg3"})
    void shouldPrintFiveProblems_onTheNewbornRecordOf2008(String list, String name) throws Exception {
        form("bcNewBorn2008pg2", list);
        request.setParameter(name, "FAKE-1\nFAKE-2\nFAKE-3\nFAKE-4\nFAKE-5");
        // The heading of section 17 begins at 584.
        assertThat(print()).filteredOn(word -> word.y() > 530).extracting(Word::text, word -> Math.round(word.y()), Word::size)
                .containsExactly(tuple("FAKE-1", 543, 8f), tuple("FAKE-2", 552, 8f), tuple("FAKE-3", 561, 8f), tuple("FAKE-4", 570, 8f), tuple("FAKE-5", 579, 8f));
    }

    /** Smaller letters bring the lines closer together. The next heading of the paper begins right below the old last line. */
    @ParameterizedTest
    @CsvSource({"bcar1,bcar1PrintCfgPg1,pg1_summary,756", "bcar1_2012,bcar1PrintCfgPg1_2012,pg1_variSkin,711",
            "bcar1_2012,bcar1PrintCfgPg1_2012,pg1_breaNipp,711", "bcar1_2012,bcar1PrintCfgPg1_2012,pg1_heartLung,731",
            "bcar1_2012,bcar1PrintCfgPg1_2012,pg1_pelvic,731", "bcbirthsummary,bclbPrintCfgPg1,comLabBirth,738"})
    void shouldNotReachTheNextHeading_withSmallerLetters(String template, String list, String name, float last) throws Exception {
        form(template, list);
        for (int count : List.of(15, 25, 40, 60, 90, 300)) {
            request.setParameter(name, numbered(count));
            // Without the names of the fields that some papers have in their text.
            var words = print().stream().filter(word -> word.text().contains("word")).toList();
            assertThat(words).filteredOn(word -> word.page() == 1).isNotEmpty()
                    .allSatisfy(word -> assertThat(word.y()).as(count + " words").isLessThanOrEqualTo(last + 0.5f));
            assertThat(text(words, words.getLast().page())).endsWith(numbered(count));
        }
    }

    @Test
    void shouldPrintAllLinesBehindEachOther_whereThePrintListHasNoBox() throws Exception {
        place("note", "left, 50, 100, 0, " + BIG, "One.\r\nTwo\n\n  Three \rFour,\nFive");
        assertThat(word(print(), "One").text()).isEqualTo("One. Two; Three; Four, Five");
    }

    @Test
    void shouldKeepSizeAndPlace_whenAnAnswerFits() throws Exception {
        place("left", "left, 500, 100, 0, " + BIG, "FAKE-left");
        place("right", "right, 90, 120, 0, " + BIG, "FAKE-right");
        place("middle", "center, 60, 140, 0, " + BIG, "FAKE-mid");
        place("fit", "left, 50, 160, 0, " + BIG + ", fit, 110", "FAKE-fit");
        place("box", "left, 50, 200, 0, " + BIG + ", _, 250, 236, 12", "\nFAKE-box\nlast\n\n\n");
        assertThat(print()).extracting(Word::page, Word::text, word -> Math.round(word.y()), Word::size).containsExactlyInAnyOrder(
                tuple(1, "FAKE-left", 100, 10f), tuple(1, "FAKE-right", 120, 10f),
                tuple(1, "FAKE-mid", 140, 10f), tuple(1, "FAKE-fit", 160, 10f),
                tuple(1, "FAKE-box", 224, 10f), tuple(1, "last", 236, 10f));
    }

    @Test
    void shouldPrintFixedTextUnchanged_whenItReachesTheEdgeOfThePaper() throws Exception {
        place("__caption", "left, 560, 100, 0, " + BIG + ", FAKE-caption of the form", null);
        place("tick", "left, 608, 120, 0, " + BIG + ", X", "a long value that is not printed");
        var words = print();
        assertThat(words).extracting(Word::text).containsExactly("FAKE-caption of the form", "X");
        assertThat(words).extracting(Word::size).containsOnly(10f);
    }

    @Test
    void shouldUseSmallerLetters_whenABoxIsAlmostLargeEnough() throws Exception {
        String answer = numbered(40);
        place("note", BOX, answer);
        var words = print();
        assertThat(words).extracting(Word::page).containsOnly(1);
        assertThat(text(words, 1).split("\\s+")).containsExactly(answer.split(" "));
        assertThat(words).allSatisfy(word -> {
            assertThat(word.size()).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE).isLessThan(10);
            assertThat(word.right()).isLessThanOrEqualTo(250.5f);
            assertThat(word.y()).isBetween(100f, 150f);
        });
    }

    /** The boxes for the date of birth are a little too narrow for the letters: the paper had 198, 1 and 2. */
    @ParameterizedTest
    @CsvSource({"labReqPrintEncounterForm2010,patientBirthYear,1984", "labReqPrintEncounterForm2010,patientBirthMth,12",
            "labReqPrintEncounterForm2010,patientBirthDay,28", "labReqPrint2010,patientBirthYear,1984", "labReqPrint2010,patientBirthMth,12",
            "labReqPrint2010,patientBirthDay,28"})
    void shouldPrintEveryDigitOfTheDateOfBirth_onTheLabRequisitionOf2010(String list, String name, String digits) throws Exception {
        form("labReqForm2010", list);
        request.setParameter(name, digits);
        assertThat(print()).filteredOn(word -> word.text().matches("\\d+") && word.x() > 485 && word.y() > 150 && word.y() < 165)
                .extracting(Word::page, Word::text).containsExactly(tuple(1, digits));
    }

    /** The last digit of a time was missing on paper, so that 14:35 read 14:3. A time that has no place at 6 points stands on the added page. */
    @ParameterizedTest
    @CsvSource({"labReqPrintEncounterForm2010,b_timeCollected1,14:35,1", "labReqPrintEncounterForm2010,b_timeCollected2,1645,1",
            "labReqPrintEncounterForm2010,b_timeLastDose1,08:15,1", "labReqPrintEncounterForm2010,b_timeLastDose2,20:25,1",
            "labReqPrintEncounterForm2010,b_timeNextDose1,10:55,1", "labReqPrintEncounterForm2010,b_timeNextDose2,2:35pm,2",
            "labReqPrintEncounterForm2010,b_childsAgeHours,1435,1", "labReqPrintEncounterForm2010,m_chlamydiaSource,endocervical swab,1",
            "labReqPrint2010,b_timeCollected1,14:35,1", "labReqPrint2010,b_timeNextDose2,2:35pm,2"})
    void shouldPrintTheWholeTime_onTheLabRequisitionOf2010(String list, String name, String answer, int page) throws Exception {
        form("labReqForm2010", list);
        request.setParameter(name, answer);
        var words = print();
        assertThat(words).filteredOn(word -> word.text().equals(answer)).extracting(Word::page).containsExactly(page);
        assertThat(words).filteredOn(word -> word.text().equals("See (a)")).hasSize(page - 1);
    }

    /** The first three boxes are narrower than the others of the form, and the paper lost the end of a name in them. */
    @ParameterizedTest
    @CsvSource({"Pg1,p1_signature1w", "Pg1,p1_signature1m", "Pg2,p2_signature6m", "Pg4,p4_signature48m"})
    void shouldPrintTheWholeSignature_onTheRourke2006(String page, String name) throws Exception {
        form("rourke2006p" + page.substring(2), "rourke2006printCfg" + page);
        request.setParameter(name, "Dr. J. FAKE-Smith");
        var signature = word(print(), "FAKE");
        assertThat(signature.page()).isEqualTo(1);
        assertThat(signature.text()).isEqualTo("Dr. J. FAKE-Smith");

        String longer = "FAKE-Smith-Montgomery, Jonathan Alexander";
        request.setParameter(name, longer);
        var last = print().stream().filter(word -> word.text().contains("FAKE")).toList().getLast();
        assertThat(last.text()).isEqualTo(longer);
        assertThat(last.page()).as("the sheet when it fits there, or the added page").isBetween(1, 2);
    }

    @Test
    void shouldReferToAnAddedPageWithTheWholeAnswer_whenABoxIsTooSmall() throws Exception {
        String answer = numbered(300);
        place("c_lastName", "left, 50, 30, 0, " + BIG, "FAKE-Patient");
        place("c_firstName", "left, 250, 30, 0, " + BIG, "Ada");
        place("note", BOX, answer);
        var words = print();
        String box = words.stream().filter(word -> word.page() == 1 && word.y() > 100).map(Word::text).collect(Collectors.joining(" "));
        assertThat(box).startsWith("word1 word2 word3").endsWith("\u2026 See (a)");
        assertThat(words).filteredOn(word -> word.page() == 1 && word.y() > 100).allSatisfy(word -> {
            assertThat(word.right()).isLessThanOrEqualTo(250.5f);
            assertThat(word.y()).isBetween(100f, 150f);
            assertThat(word.size()).isEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE);
        });
        assertThat(words).extracting(Word::page).containsOnly(1, 2);
        assertThat(text(words, 2)).startsWith("Continued answers Name: FAKE-Patient, Ada (a) page 1 of this print word1 ").endsWith(answer);
    }

    @ParameterizedTest
    @ValueSource(strings = {"left, 400, 100, 0, " + BIG, "right, 212, 100, 0, " + BIG, "center, 112, 100, 0, " + BIG, "left, 400, 100, 0, " + BIG + ", fit, 600"})
    void shouldStayOnThePaper_whenAnAnswerHasOneLine(String place) throws Exception {
        String little = numbered(7);
        place("note", place, little);
        var smaller = print();
        assertThat(smaller).hasSize(1);
        assertThat(smaller.getFirst().text()).isEqualTo(little);
        assertThat(smaller.getFirst().size()).isGreaterThanOrEqualTo(FrmPDFServlet.MIN_FIT_FONT_SIZE).isLessThan(10);
        assertThat(smaller.getFirst().x()).isGreaterThanOrEqualTo(MARGIN - 0.5f);
        assertThat(smaller.getFirst().right()).isLessThanOrEqualTo(PAPER - MARGIN + 0.5f);

        String much = numbered(60);
        place("note", place, much);
        var words = print();
        assertThat(words.getFirst().text()).startsWith("word1 ").endsWith("\u2026 See (a)");
        assertThat(words.getFirst().x()).isGreaterThanOrEqualTo(MARGIN - 0.5f);
        assertThat(words.getFirst().right()).isLessThanOrEqualTo(PAPER - MARGIN + 0.5f);
        assertThat(text(words, 2)).endsWith("(a) page 1 of this print " + much);
    }

    /** The letters that fill the room exactly can measure a little wider than the room, because each letter is rounded. */
    @ParameterizedTest
    @ValueSource(ints = {200, 300, 400, 520})
    void shouldNotCutAnAnswer_whenSmallerLettersFillTheRoom(int room) throws Exception {
        var printed = new ArrayList<String>();
        for (int length = 10; length <= 160; length++) {
            String answer = "Dr FAKE (" + length + ") in the " + "Medical Centre of the Long Names, Street North, ".repeat(4).substring(0, length).strip();
            place("note", "left, 50, 100, 0, BaseFont.HELVETICA, 9, fit, " + (50 + room), answer);
            var words = print();
            if (words.getFirst().size() <= FrmPDFServlet.MIN_FIT_FONT_SIZE + 0.1f || words.getFirst().size() >= 9) continue;
            assertThat(words).as(answer).hasSize(1);
            assertThat(words.getFirst().text()).isEqualTo(answer);
            assertThat(words.getFirst().right()).isLessThanOrEqualTo(50 + room + 0.5f);
            printed.add(answer);
        }
        assertThat(printed).hasSizeGreaterThan(10);
    }

    @Test
    void shouldPutTheReferenceOnThePaper_whenAPlaceHasNoRoomForIt() throws Exception {
        place("edge", "left, 598, 100, 0, " + BIG, "FAKE-answer at the edge");
        place("low", "left, 50, 200, 0, " + BIG + ", _, 250, 204, 12", "FAKE-answer in a flat box");
        var words = print();
        assertThat(words).filteredOn(word -> word.page() == 1).extracting(Word::text).containsExactlyInAnyOrder("See (a)", "See (b)");
        assertThat(word(words, "See (a)").right()).isLessThanOrEqualTo(PAPER - MARGIN + 0.5f);
        assertThat(text(words, 2)).contains("FAKE-answer at the edge", "FAKE-answer in a flat box");
    }

    @Test
    void shouldEndABoxAtThePaper_whenThePrintListGoesFurther() throws Exception {
        place("note", "left, 395, 100, 0, " + BIG + ", _, 695, 900, 12", numbered(30));
        var words = print();
        assertThat(text(words, 1).split("\\s+")).containsExactly(numbered(30).split(" "));
        assertThat(words).allSatisfy(word -> assertThat(word.right()).isLessThanOrEqualTo(PAPER - MARGIN + 0.5f));
    }

    @Test
    void shouldGiveLettersInReadingOrder_acrossAllPartsOfAPrint() throws Exception {
        request.setParameter("multiple", "2");
        request.setParameter("__title1", "FAKE part");
        request.setParameter("__template1", "CounselingNoteForm");
        request.setParameter("__cfgfile1", "own");
        place("lower", "left, 50, 300, 0, " + BIG, "lower " + numbered(80));
        place("upper", BOX, "upper " + numbered(200));
        var first = words(printer.print(request, 0));
        assertThat(first).extracting(Word::page).containsOnly(1);
        assertThat(text(first, 1)).contains("See (a)", "See (b)");
        assertThat(word(first, "See (a)").y()).isLessThan(word(first, "See (b)").y());
        var second = words(printer.print(request, 1));
        assertThat(text(second, 1)).contains("See (c)", "See (d)").doesNotContain("See (a)");
        assertThat(IntStream.rangeClosed(2, second.getLast().page()).mapToObj(page -> text(second, page)).collect(Collectors.joining(" ")))
                .containsSubsequence("(a) page 1 of this print upper word1 ", " word200 ", "(b) page 1 of this print lower word1 ",
                        "(c) FAKE part, page 2 of this print upper word1 ", "(d) FAKE part, page 2 of this print lower word1 ", " word80");
    }

    @Test
    void shouldContinueAnAnswerOnFurtherPages_whenItIsLongerThanAPage() throws Exception {
        place("c_pName", "left, 50, 30, 0, " + BIG, "FAKE-Patient");
        place("note", BOX, numbered(1800));
        var words = print();
        int last = words.getLast().page();
        assertThat(last).isGreaterThan(2);
        var whole = new ArrayList<String>();
        for (int page = 2; page <= last; page++) {
            String head = "Continued answers Name: FAKE-Patient (a) " + (page == 2 ? "page 1 of this print " : "continued ");
            assertThat(text(words, page)).startsWith(head);
            whole.addAll(List.of(text(words, page).substring(head.length()).split("\\s+")));
        }
        assertThat(whole).containsExactly(numbered(1800).split(" "));
        assertThat(words).filteredOn(word -> word.page() > 1).allSatisfy(word -> assertThat(word.y()).isLessThan(792 - 30));
    }

    @Test
    void shouldAddNoPage_whenEveryAnswerFits() throws Exception {
        place("note", BOX, "FAKE-short");
        try (var pdf = Loader.loadPDF(printer.print(request, 0))) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        }
    }

    @Test
    void shouldLeaveOutARemovedTick_whenThePageHasShownIt() throws Exception {
        var saved = new Properties();
        for (String name : List.of("removed", "stays", "otherPage")) saved.setProperty(name, "checked='checked'");
        saved.setProperty("note", "FAKE-saved");
        var record = mock(FrmRecord.class);
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(saved);
        request.setParameter("form_class", "FAKE");
        request.setParameter("carlosShownTicks", "removed,stays");
        place("removed", "left, 50, 100, 0, " + BIG + ", mark-removed", null);
        place("stays", "left, 50, 120, 0, " + BIG + ", mark-stays", "on");
        place("otherPage", "left, 50, 140, 0, " + BIG + ", mark-other", null);
        place("note", "left, 50, 160, 0, " + BIG, null);
        try (var factory = mockConstruction(FrmRecordFactory.class, (created, context) -> when(created.factory("FAKE")).thenReturn(record))) {
            assertThat(print()).extracting(Word::text).containsExactlyInAnyOrder("mark-stays", "mark-other", "FAKE-saved");
            assertThat(factory.constructed()).hasSize(1);
        }
        assertThat(saved).hasSize(4);
    }

    @Test
    void shouldPrintPropertyValue_whenDoubleUnderscoreEntryHasNoFixedTextColumn() throws Exception {
        place("__customNote", "left, 50, 100, 0, " + BIG, "FAKE-double-underscore");
        assertThat(print()).extracting(Word::text).containsExactly("FAKE-double-underscore");
    }

    @Test
    void shouldPrintPropertyValue_whenSeventhColumnIsBlankOrOnBirthSummary2008LabNumInserted() throws Exception {
        place("blankSeventh", "left, 50, 100, 0, " + BIG + ", ", "FAKE-value");
        assertThat(print()).extracting(Word::text).containsExactly("FAKE-value");

        form("bcbirthsummary2008", "bclb2008PrintCfgPg1");
        request.setParameter("labNumInserted", "2");
        assertThat(word(print(), "2").x()).isEqualTo(306f, within(1f));
    }
}
