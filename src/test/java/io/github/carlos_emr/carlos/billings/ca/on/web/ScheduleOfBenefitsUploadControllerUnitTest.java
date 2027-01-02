/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleAppliedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleValidationError;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.utility.FileValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The import of the fees of the Schedule of Benefits: the review of a file, and what is changed. */
@DisplayName("ScheduleOfBenefitsUploadController")
@Tag("unit")
@Tag("billing")
class ScheduleOfBenefitsUploadControllerUnitTest {

    private static final String PAGE = "billing/CA/ON/ScheduleOfBenefitsUpload";
    private static final String GOOD_LINE = "A0012026042899999999" + "00000337000" + "0".repeat(44) + "\n";
    /** Ends in month 13. */
    private static final String BAD_LINE = "A0022026042820261301" + "00000337000" + "0".repeat(44) + "\n";
    private static final FeeScheduleChange CHANGE = new FeeScheduleChange("A001A", null, new BigDecimal("33.70"), null,
            "prices", "20260428", "99999999", "Minor assessment", 0, true);
    private static final FeeScheduleApplyResult APPLIED = new FeeScheduleApplyResult(
            List.of(new FeeScheduleAppliedChange("A001A", new BigDecimal("33.70"))), List.of());

    private final FeeScheduleImportService fees = mock(FeeScheduleImportService.class);
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final ScheduleOfBenefitsUploadController controller = new ScheduleOfBenefitsUploadController(fees);

    @ParameterizedTest
    @CsvSource({"show", "showForBookmark", "upload", "apply"})
    void shouldNeedTheRightToChangeBilling_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.billing");
    }

    @Test
    void shouldChangeFees_onlyByPost() {
        assertThat(DeclaredMethods.of(ScheduleOfBenefitsUploadController.class, "upload")).containsExactly("POST");
        assertThat(DeclaredMethods.of(ScheduleOfBenefitsUploadController.class, "apply")).containsExactly("POST");
    }

    @Test
    void shouldLeadABookmarkToTheForm_whenItNamesTheAddressOfTheUpload() {
        assertThat(controller.showForBookmark()).isEqualTo("redirect:/billing/CA/ON/ViewBenefitScheduleUpload");
        verifyNoInteractions(fees);
    }

    @Test
    void shouldListWhatAFileWouldChange_withoutChangingIt() {
        when(fees.preview(any(), any())).thenReturn(new FeeScheduleImportResult(List.of(CHANGE), List.of(), false));

        assertThat(controller.upload(file(GOOD_LINE), choices(null, null), model)).isEqualTo(PAGE);

        assertThat(model).containsEntry("outcome", "success")
                .containsEntry("warnings", List.of(CHANGE.toWarningMap()))
                .containsEntry("previewLineErrors", List.of());
        assertThat(CHANGE.toWarningMap()).containsEntry("feeCode", "A001A").containsEntry("terminationDate", "99999999");
        verify(fees, never()).applyAll(any());
        verify(fees, never()).applySelected(any());
    }

    static Stream<Arguments> choicesOfTheForm() {
        return Stream.of(
                Arguments.of(new ScheduleOfBenefitsUploadForm("on", null, null, null, null, null, null),
                        new FeeScheduleImportRequest(false, true, false, null, null)),
                Arguments.of(new ScheduleOfBenefitsUploadForm(null, "on", "on", "on", "12.34", "on", " "),
                        new FeeScheduleImportRequest(true, false, true, new BigDecimal("12.34"), null)),
                // An amount whose box is not ticked stays out; so does any other text for a box.
                Arguments.of(new ScheduleOfBenefitsUploadForm("true", "ON", null, null, "12.34", "on", "5"),
                        new FeeScheduleImportRequest(false, false, false, null, new BigDecimal("5"))));
    }

    @ParameterizedTest
    @MethodSource("choicesOfTheForm")
    void shouldReadTheFile_asTheFormAsks(ScheduleOfBenefitsUploadForm form, FeeScheduleImportRequest expected) {
        when(fees.preview(any(), any())).thenReturn(new FeeScheduleImportResult(List.of(), List.of(), false));

        controller.upload(file(GOOD_LINE), form, model);

        verify(fees).preview(any(), eq(expected));
    }

    @Test
    void shouldSayThatTheUploadFailed_withoutAFile() {
        assertThat(controller.upload(null, choices("on", null), model)).isEqualTo(PAGE);

        assertThat(model).containsOnly(Map.entry("outcome", "exception"));
        verifyNoInteractions(fees);
    }

    @Test
    void shouldRefuseAFileName_thatNamesAPath() {
        MultipartFile outside = new MockMultipartFile("importFile", "../FAKE.txt", "text/plain", new byte[0]);
        ScheduleOfBenefitsUploadForm form = choices("on", null);

        assertThatThrownBy(() -> controller.upload(outside, form, model)).isInstanceOf(FileValidationException.class);
        verifyNoInteractions(fees);
    }

    @Test
    void shouldSayThatTheUploadFailed_whenTheFileCannotBeRead() throws Exception {
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.getOriginalFilename()).thenReturn("FAKE.txt");
        when(broken.getInputStream()).thenThrow(new IOException("FAKE"));

        controller.upload(broken, choices("on", null), model);

        assertThat(model).containsOnly(Map.entry("outcome", "exception"));
        verifyNoInteractions(fees);
    }

    @Test
    void shouldChangeNothing_whenTheReviewOfAForcedUpdateFails() {
        when(fees.preview(any(), any())).thenThrow(new IllegalStateException("FAKE"));

        controller.upload(file(GOOD_LINE), choices("on", null), model);

        assertThat(model).containsOnly(Map.entry("outcome", "exception"));
        verify(fees, never()).applyAll(any());
    }

    @Test
    void shouldSayThatTheUploadFailed_whenATypedFeeIsNoAmount() {
        controller.upload(file(GOOD_LINE), choices("on", "12,34"), model);

        assertThat(model).containsOnly(Map.entry("outcome", "exception"));
        verifyNoInteractions(fees);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "on"})
    void shouldNameTheUnreadableLine_andChangeNothing(String forceUpdate) {
        BillingServiceDao codes = mock(BillingServiceDao.class);
        var form = new ScheduleOfBenefitsUploadForm("on", "on", forceUpdate, null, null, null, null);

        new ScheduleOfBenefitsUploadController(new FeeScheduleImportService(codes))
                .upload(file(GOOD_LINE + BAD_LINE), form, model);

        assertThat(model).containsEntry("outcome", "exception").containsEntry("previewLineErrors", List.of(
                Map.of("line", "2", "reason", "The termination date 20261301 is not a yyyyMMdd date")))
                .doesNotContainKey("changes");
        verify(codes, never()).persist(any());
        verify(codes, never()).merge(any());
    }

    @Test
    void shouldChangeEveryFeeAtOnce_whenAnUpdateIsForced() {
        when(fees.preview(any(), any())).thenReturn(new FeeScheduleImportResult(List.of(CHANGE), List.of(), true));
        var skipped = new FeeScheduleValidationError(3, "FAKE line", "fee", "FAKE reason");
        when(fees.applyAll(List.of(CHANGE)))
                .thenReturn(new FeeScheduleApplyResult(APPLIED.changes(), List.of(skipped)));

        controller.upload(file(GOOD_LINE), choices("on", null), model);

        assertThat(model).containsEntry("outcome", "success")
                .containsEntry("changes", APPLIED.viewMaps())
                .containsEntry("skippedChanges", List.of(skipped))
                .doesNotContainKey("warnings");
        verify(fees, never()).applySelected(any());
    }

    @Test
    void shouldGiveLineNumbersAsText_whenThePreviewNamesLines() {
        // The page would write the number 1186 as "1,186". An error without a line has no entry.
        assertThat(ScheduleOfBenefitsUploadController.lineErrorViews(List.of(
                new FeeScheduleValidationError(0, "", "stream", "file could not be read"),
                new FeeScheduleValidationError(1186, "raw", "line", "bad fee"),
                new FeeScheduleValidationError(5, "raw", "line", null)))).containsExactly(
                Map.of("line", "1186", "reason", "bad fee"),
                Map.of("line", "5", "reason", ""));
    }

    @Test
    void shouldChangeTheTickedFees_afterTheReview() {
        when(fees.applySelected(any())).thenReturn(APPLIED);

        assertThat(controller.apply(List.of("A001A|33.70|20260428|99999999|Minor assessment, limited"), model)).isEqualTo(PAGE);

        verify(fees).applySelected(List.of(new FeeScheduleSelectedChange("A001A", new BigDecimal("33.70"), "20260428",
                "99999999", "Minor assessment, limited")));
        assertThat(model.getAttribute("changes")).asInstanceOf(InstanceOfAssertFactories.LIST).singleElement()
                .asInstanceOf(InstanceOfAssertFactories.MAP)
                .containsEntry("code", "A001A").containsEntry("value", "33.70").extractingByKey("terminationDate").isNull();
        assertThat(model).doesNotContainKeys("invalidChanges", "warnings", "outcome");
        verify(fees, never()).applyAll(any());
    }

    @Test
    void shouldNameTheEndOfACode_thatAChangeEnds() {
        when(fees.applySelected(any())).thenReturn(new FeeScheduleApplyResult(
                List.of(new FeeScheduleAppliedChange("A765A", new BigDecimal("16.55"), "2026-04-01")), List.of()));

        controller.apply(List.of("A765A|16.55|20250601|20260400|Desc"), model);

        assertThat(model.getAttribute("changes")).asInstanceOf(InstanceOfAssertFactories.LIST).singleElement()
                .asInstanceOf(InstanceOfAssertFactories.MAP).containsEntry("terminationDate", "2026-04-01");
    }

    @Test
    void shouldChangeNothing_whenNothingIsTicked() {
        assertThat(controller.apply(null, model)).isEqualTo(PAGE);

        assertThat(model).isEmpty();
        verifyNoInteractions(fees);
    }

    @Test
    void shouldTakeADateLeftEmpty_fromTheClockOfTheImport() {
        when(fees.importDate()).thenReturn(LocalDate.of(2026, 4, 1));
        when(fees.applySelected(any())).thenReturn(new FeeScheduleApplyResult(List.of(), List.of()));
        List<String> ticked = List.of("A765A|16.55||20260400|Desc");

        controller.apply(ticked, model);

        verify(fees).applySelected(List.of(
                new FeeScheduleSelectedChange("A765A", new BigDecimal("16.55"), "20260401", "20260400", "Desc")));

        // One day later the empty start would lie after the end.
        when(fees.importDate()).thenReturn(LocalDate.of(2026, 4, 2));
        controller.apply(ticked, model);
        assertThat(model).containsEntry("invalidChanges", List.of(Map.of("code", "A765A", "position", "1")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "not-a-valid-change; ''",
            "Ａ007A|10.00|20260428|99999999|FAKE fee; ''",
            "A007A||20260428|99999999|FAKE fee; A007A",
            "A765A|16.55|20250601|20261301|Desc; A765A",
            "A765A|16.55|20250601|2026-04-01|Desc; A765A",
            "A765A|16.55|20250601||Desc; A765A",
            "A765A|16.55|2025060x|99999999|Desc; A765A"})
    void shouldChangeNoneOfTheTickedFees_whenOneCannotBeRead(String unreadable, String code) {
        controller.apply(List.of("A001A|33.70|20260428|99999999|Minor assessment", unreadable), model);

        assertThat(model).containsOnly(Map.entry("invalidChanges", List.of(Map.of("code", code, "position", "2"))));
        verify(fees, never()).applySelected(any());
        verify(fees, never()).applyAll(any());
    }

    @Test
    void shouldNameAnUnreadableChangeByItsPosition_whenItCarriesNoFeeCode() {
        String[] ticked = new String[1187];
        Arrays.fill(ticked, "A765A|16.55|20250601|20260400|Desc");
        ticked[1185] = "not-a-valid-change";
        ticked[1186] = "<b>x</b>|16.55|20250601|2026-04-01|Desc";

        controller.apply(List.of(ticked), model);

        // A text, because the page would write the number 1186 as "1,186".
        assertThat(model).containsEntry("invalidChanges",
                List.of(Map.of("code", "", "position", "1186"), Map.of("code", "", "position", "1187")));
    }

    private static MultipartFile file(String content) {
        return new MockMultipartFile("importFile", "FAKE.txt", "text/plain", content.getBytes(StandardCharsets.UTF_8));
    }

    private static ScheduleOfBenefitsUploadForm choices(String forceUpdate, String assistantFee) {
        return new ScheduleOfBenefitsUploadForm("on", null, forceUpdate, assistantFee == null ? null : "on", assistantFee, null, null);
    }
}
