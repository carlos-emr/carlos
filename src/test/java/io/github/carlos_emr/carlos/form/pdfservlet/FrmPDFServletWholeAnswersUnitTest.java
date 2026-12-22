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
            request.setParameter(list, request.getParameter(list).replace(".txt", ""));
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

    private void form(String template, String list) {
        request.setParameter("__template", template);
        request.setParameter("__cfgfile", list);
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
            "bcbirthsummary2008,bclb2008PrintCfgPg1,birMDPres,385,550,572,571", "bcbirthsummary2008,bclb2008PrintCfgPg1,birOtherPres,385,622,572,642",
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
}
