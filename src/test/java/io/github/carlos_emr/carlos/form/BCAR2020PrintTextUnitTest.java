/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.PrintResourceLogDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Prints a stored BC Antenatal Record 2020 through {@link FrmBCAR20202Action#printPdf} and reads the PDF back:
 * the whole of every entry must be on the paper, in letters large enough to read.
 *
 * <p>The boxes of pages 1 to 3 are drawn on a fixed picture of the form and cannot grow, while the pages accept up
 * to 150 characters in a field and 200 in the three text areas.
 */
@DisplayName("BC-AR 2020 print: long entries")
@Tag("unit")
@Tag("form")
@Tag("report")
class BCAR2020PrintTextUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 42;
    private static final int FORM = 7;
    private static final float READABLE_SIZE = 6f;
    private static final List<String> TEXT_AREAS = List.of("t_ethnicity", "t_comments", "t_prenatalGeneticResults");
    /** Printed from the master record, whatever the form holds. */
    private static final List<String> FROM_THE_CHART =
            List.of("t_patientSurname", "t_patientGivenName", "t_patientHIN", "t_patientDOB");
    private static final String WORDS = "Royal Columbian Hospital transfer arranged by midwife, repeat titre due at "
            + "28 weeks and suspected accreta reviewed with obstetrics on call, patient declined today, re-offer at the "
            + "next visit after the ultrasound report has arrived";

    private final FormBCAR2020TextDao textDao = mock(FormBCAR2020TextDao.class);
    private final Demographic patient = new Demographic();

    @BeforeEach
    void setUp() {
        FormBCAR2020 stored = new FormBCAR2020();
        stored.setDemographicNo(PATIENT);
        FormBCAR2020Dao formDao = mock(FormBCAR2020Dao.class);
        when(formDao.find(FORM)).thenReturn(stored);
        FormBCAR2020DataDao dataDao = mock(FormBCAR2020DataDao.class);
        when(dataDao.findFieldsForPage(anyInt(), anyInt())).thenReturn(List.of());
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-ANTENATAL");
        patient.setFirstName("FAKE");
        patient.setHin("9876543210");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("12");
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(LoggedInInfo.class), any(Integer.class))).thenReturn(patient);
        DemographicExtDao demographicExt = mock(DemographicExtDao.class);
        when(demographicExt.getAllValuesForDemo(any(Integer.class))).thenReturn(Map.of());

        registerMock(FormBCAR2020Dao.class, formDao);
        registerMock(FormBCAR2020DataDao.class, dataDao);
        registerMock(FormBCAR2020TextDao.class, textDao);
        registerMock(DemographicManager.class, demographics);
        registerMock(DemographicExtDao.class, demographicExt);
        registerMock(PrintResourceLogDao.class, mock(PrintResourceLogDao.class));
    }

    @ParameterizedTest(name = "page {0}")
    @ValueSource(ints = {1, 2, 3})
    @DisplayName("should print the longest text of every field in full and large enough to read")
    void shouldPrintLongestTextOfEveryField_inFull(int page) throws Exception {
        Map<String, String> entries = blankPage(page);
        List<String> fields = entries.keySet().stream()
                .filter(name -> name.startsWith("t_") || name.startsWith("d_"))
                .filter(name -> !FROM_THE_CHART.contains(name))
                .toList();
        for (int i = 0; i < fields.size(); i++) {
            // The number makes every text its own, so one field cannot answer for another.
            entries.put(fields.get(i), ("No" + i + "x " + WORDS).substring(0, TEXT_AREAS.contains(fields.get(i)) ? 200 : 150));
        }

        List<PrintedPage> printed = print(page, entries);

        assertThat(fields).as("fields of page %s, with the rows the record writes", page).hasSizeGreaterThan(140);
        assertThat(fields.stream().filter(field -> printed.stream().noneMatch(p -> p.holds(entries.get(field)))))
                .as("fields of page %s whose text is cut or split across sheets", page).isEmpty();
        assertThat(fields.stream().filter(field -> printed.stream()
                .noneMatch(p -> p.smallestLetterOf(entries.get(field)) >= READABLE_SIZE)))
                .as("fields of page %s whose text is nowhere large enough to read", page).isEmpty();
    }

    @Test
    void shouldPrintHospitalNamesInTheirBoxes_withoutAnotherPage() throws Exception {
        Map<String, String> entries = blankPage(2);
        entries.put("t_plannedBirthAt20Wks", "Royal Columbian Hospital");
        entries.put("t_plannedBirthAt36Wks", "Nanaimo Regional General");
        entries.put("t_plannedBirthReferralHospital", "St. Paul's Hospital");

        List<PrintedPage> printed = print(2, entries);

        assertThat(printed).hasSize(1);
        assertThat(List.of("Royal Columbian Hospital", "Nanaimo Regional General", "St. Paul's Hospital"))
                .allSatisfy(name -> assertThat(printed.getFirst().smallestLetterOf(name)).isGreaterThanOrEqualTo(READABLE_SIZE));
    }

    @Test
    void shouldLinkThePatientPageAndBox_toAnEntryTooLongForItsBox() throws Exception {
        Map<String, String> entries = blankPage(2);
        String comment = WORDS.substring(0, 150);
        entries.put("t_investigationsHIVComment", comment);

        List<PrintedPage> printed = print(2, entries);

        assertThat(printed).hasSize(2);
        assertThat(printed.getFirst().holds("(a)")).as("reference in its original box").isTrue();
        PrintedPage attached = printed.getLast();
        assertThat(attached.holds("FAKE-ANTENATAL")).isTrue();
        assertThat(attached.holds("12/05/1990")).isTrue();
        assertThat(attached.holds("(a) Page 2")).isTrue();
        assertThat(attached.smallestLetterOf(comment)).isGreaterThanOrEqualTo(9f);
    }

    /**
     * Every field the page stores, blank, as a stored form holds the fields nobody filled in. The names come from the
     * page and from the rows it lets the record write, not from the template: a template that prints another name
     * leaves the entry out.
     */
    private static Map<String, String> blankPage(int page) throws IOException {
        String markup = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/form/formBCAR2020pg" + page + ".jsp"));
        FrmBCAR2020Record record = new FrmBCAR2020Record();
        StringBuilder fields = new StringBuilder(markup);
        Pattern.compile("createToggleOption\\(props, \"(\\w+)\"").matcher(markup).results()
                .forEach(row -> fields.append(record.createToggleOption(new Properties(), row.group(1), "")));
        Pattern.compile("createPrenatalVisitRow\\(props, \"(\\d+)\"").matcher(markup).results()
                .forEach(row -> fields.append(record.createPrenatalVisitRow(new Properties(), row.group(1))));
        Map<String, String> values = new LinkedHashMap<>();
        Pattern.compile("\\bname=\"([a-z]_\\w+)\"").matcher(fields).results()
                .forEach(field -> values.put(field.group(1), ""));
        return values;
    }

    private List<PrintedPage> print(int page, Map<String, String> entries) throws IOException {
        when(textDao.findFieldsForPage(FORM, page)).thenReturn(entries.entrySet().stream()
                .map(entry -> new FormBCAR2020Text(FORM, "999998", page, entry.getKey(), entry.getValue()))
                .collect(Collectors.toList()));
        LoggedInInfo clinician = mock(LoggedInInfo.class);
        when(clinician.getLoggedInProviderNo()).thenReturn("999998");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(mock(HttpServletRequest.class));
            servlet.when(ServletActionContext::getResponse).thenReturn(mock(HttpServletResponse.class));
            new FrmBCAR20202Action(mock(FormBCAR2020Dao.class), mock(BCAR2020FormSaveService.class),
                    mock(SecurityInfoManager.class)).printPdf(output, clinician, PATIENT, FORM, List.of(page));
        }
        List<PrintedPage> pages = new ArrayList<>();
        try (PDDocument pdf = Loader.loadPDF(output.toByteArray())) {
            for (int number = 1; number <= pdf.getNumberOfPages(); number++) {
                pages.add(new PrintedPage(pdf, number));
            }
        }
        return pages;
    }

    /** The letters of one printed page in the order they were drawn, without white space, and the size of each. */
    private static final class PrintedPage extends PDFTextStripper {
        private final StringBuilder letters = new StringBuilder();
        private final List<Float> sizes = new ArrayList<>();

        private PrintedPage(PDDocument pdf, int number) throws IOException {
            setStartPage(number);
            setEndPage(number);
            writeText(pdf, new StringWriter());
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            for (TextPosition position : positions) {
                for (char letter : withoutSpaces(position.getUnicode()).toCharArray()) {
                    letters.append(letter);
                    sizes.add(position.getFontSizeInPt());
                }
            }
        }

        private boolean holds(String text) {
            return letters.indexOf(withoutSpaces(text)) >= 0;
        }

        /** The size of the smallest letter of the text, or 0 when the page does not hold all of it. */
        private float smallestLetterOf(String text) {
            String wanted = withoutSpaces(text);
            int start = letters.indexOf(wanted);
            return start < 0 ? 0 : sizes.subList(start, start + wanted.length()).stream().min(Float::compare).orElse(0f);
        }

        private static String withoutSpaces(String text) {
            return text.replaceAll("\\s+", "");
        }
    }
}
