/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanRemittanceLocks;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS21Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS22Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS23Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS25Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS21;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS25;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS23;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS22;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;


import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * What an import keeps of the records of a remittance, and which state it gives the claims. The database takes it all or
 * nothing: {@code BcBillingNativeMariaDbIntegrationTest} proves that with the real tables and locks.
 *
 * @since 2026-10-17
 */
@Tag("unit")
@Tag("billing")
@DisplayName("TeleplanRemittanceImportService")
class TeleplanRemittanceImportServiceUnitTest extends CarlosUnitTestBase {

    private static final String FILE_NAME = "FAKE-remittance.TXT";
    private static final String PAYMENT = "20261016";
    private static final String PAYEE = "12345";

    private MockedConstruction<BillingHistoryDAO> histories;
    private BillingmasterDAO claims;
    /** The claims that an import asked for, by their numbers. */
    private final Map<Integer, Billingmaster> clinic = new TreeMap<>();
    /** The archives of claims, each as number and sequence of the record. */
    private final List<String> archived = new ArrayList<>();
    private TeleplanS21Dao s21Dao;
    private TeleplanS00Dao s00Dao;
    private TeleplanS22Dao s22Dao;
    private TeleplanS23Dao s23Dao;
    private TeleplanS25Dao s25Dao;
    private TeleplanC12Dao c12Dao;
    private Path documentDir;
    private String originalDocumentDir;
    private boolean originalDocumentDirPresent;

    @BeforeEach
    void setUp() throws IOException {
        claims = mock(BillingmasterDAO.class);
        when(claims.lockForRemittance(anyInt())).thenAnswer(
                asked -> clinic.computeIfAbsent(asked.getArgument(0), _ -> claim(MSPReconcile.SUBMITTED)));
        s21Dao = mock(TeleplanS21Dao.class);
        s00Dao = mock(TeleplanS00Dao.class);
        s23Dao = mock(TeleplanS23Dao.class);
        s25Dao = mock(TeleplanS25Dao.class);
        s22Dao = mock(TeleplanS22Dao.class);
        c12Dao = mock(TeleplanC12Dao.class);

        originalDocumentDirPresent = CarlosProperties.getInstance().containsKey("DOCUMENT_DIR");
        originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        documentDir = Files.createTempDirectory("remittance-store");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        histories = mockConstruction(BillingHistoryDAO.class, (history, _) -> doAnswer(call -> {
            archived.add(call.getArgument(0) + " " + call.getArgument(1));
            return null;
        }).when(history).createBillingHistoryArchive(anyString(), anyString()));
    }

    @AfterEach
    void tearDown() throws IOException {
        histories.close();
        if (originalDocumentDirPresent) {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
        } else {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        }
        try (Stream<Path> files = Files.walk(documentDir)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        }
    }

    private static Billingmaster claim(String state) {
        Billingmaster claim = new Billingmaster();
        claim.setBillingstatus(state);
        return claim;
    }

    private Map<Integer, String> states() {
        Map<Integer, String> states = new TreeMap<>();
        clinic.forEach((number, claim) -> states.put(number, claim.getBillingstatus()));
        return states;
    }

    private TeleplanRemittanceImportService service() {
        return new TeleplanRemittanceImportService(s21Dao, s00Dao, s22Dao, s23Dao, s25Dao, c12Dao, claims);
    }

    /** One S21 (remittance header) record, fixed width as the service reads it. */
    private static String s21Line() {
        String line = "S21" + "T9999" + "0000001" + PAYMENT + "1" + PAYEE + "999999" + String.format("%-25s", "FAKE-PAYEE")
                + "000012345" + "000012345" + "000000000" + "000012345" + "000000000" + " ".repeat(60);
        assertThat(line).hasSize(165);
        return line;
    }

    /** Teleplan 4.8 §§3.2.5 and 3.8. A moved payee can reuse another centre's local folio. */
    @ParameterizedTest
    @ValueSource(strings = {"S00", "S02", "S03"})
    void shouldStoreFullDetailAndOnlyMatchLocalClaims_whenProcessingARemittance(String type) throws Exception {
        doAnswer(call -> {
            call.getArgument(0, TeleplanS21.class).setId(42);
            return null;
        }).when(s21Dao).persist(any(TeleplanS21.class));
        String centre = type.equals("S00") ? "A1234" : "T9999";
        String code = type.equals("S03") ? "R" : "P";
        String amount = type.equals("S03") ? "0000000" : "0012345";
        String detail = type + centre + "0000002" + PAYMENT + code + PAYEE + "123456" + "91234"
                + "20260422" + "AB" + "TEST" + " ".repeat(14) + "9012372173" + "00" + "20260421" + "00"
                + "00201001000023467" + "0010200101" + amount + "0000123"
                + " ".repeat(14 + 63 + 10) + "O" + "00000000" + " ".repeat(2 + 8 + 31);
        assertThat(detail).hasSize(268);
        Files.writeString(documentDir.resolve(FILE_NAME), s21Line() + " \r\n" + detail + "\r\n",
                StandardCharsets.US_ASCII);
        assertThat(service().importFile(FILE_NAME)).isFalse();

        var saved = ArgumentCaptor.forClass(TeleplanS00.class);
        verify(s00Dao).importDetail(saved.capture());
        assertThat(saved.getValue().getS21Id()).isEqualTo(42);
        assertThat(saved.getValue().getS00Type()).isEqualTo(type);
        assertThat(saved.getValue().getDataCentre()).isEqualTo(centre);
        assertThat(saved.getValue().getOfficeNo()).isEqualTo("0000123");
        assertThat(saved.getValue().getPaidAmount()).isEqualTo(amount);
        if (type.equals("S00")) {
            assertThat(clinic).isEmpty();
        } else {
            assertThat(states()).isEqualTo(Map.of(123, type.equals("S02") ? MSPReconcile.PAIDWITHEXP : MSPReconcile.REFUSED));
            assertThat(archived).containsExactly("123 0000002");
        }
    }

    @Test
    void shouldKeepBothSummaryRecordsExactlyOnce_whenAnS21TotalExceedsNineDigits() throws Exception {
        // §3.2.4 splits $10,000,000.00 into $9,999,999.99 and $0.01 for the same payee.
        List<TeleplanS21> stored = new ArrayList<>();
        when(s21Dao.findByFilenamePaymentPayeeNo(FILE_NAME, PAYMENT, PAYEE)).thenReturn(stored);
        doAnswer(call -> {
            TeleplanS21 row = call.getArgument(0);
            row.setId(stored.size() + 1);
            stored.add(row);
            return null;
        }).when(s21Dao).persist(any(TeleplanS21.class));
        String first = s21Line().replace("000012345", "999999999") + " ";
        String second = s21Line().replace("000012345", "000000001") + " ";
        Files.writeString(documentDir.resolve(FILE_NAME), first + "\r\n" + second + "\r\n",
                StandardCharsets.US_ASCII);
        assertThat(service().importFile(FILE_NAME)).isFalse();
        assertThat(stored).extracting(TeleplanS21::getAmountPaid).containsExactly("999999999", "000000001");
        // Re-reading an upload must be idempotent.
        assertThat(service().importFile(FILE_NAME)).isFalse();
        assertThat(stored).hasSize(2);
    }

    @Test
    void shouldSkipAPreviouslyStoredPayeesDetails_afterANewPayeeInTheSameFile() throws Exception {
        TeleplanS21 existing = new TeleplanS21();
        existing.setId(52);
        when(s21Dao.findByFilenamePaymentPayeeNo(FILE_NAME, PAYMENT, PAYEE)).thenReturn(List.of(existing));
        doAnswer(call -> {
            call.getArgument(0, TeleplanS21.class).setId(51);
            return null;
        }).when(s21Dao).persist(any(TeleplanS21.class));
        String first = s21Line().substring(0, 24) + "54321" + s21Line().substring(29);
        String paid = "S01T99990000002" + PAYMENT + "P" + PAYEE + "12345691234" + " ".repeat(63)
                + "0000123" + "0012345" + "20260422" + " ".repeat(41);
        assertThat(paid).hasSize(166);
        Files.writeString(documentDir.resolve(FILE_NAME), first + " \r\n" + s21Line() + " \r\n" + paid + "\r\n",
                StandardCharsets.US_ASCII);
        assertThat(service().importFile(FILE_NAME)).isFalse();

        verify(s21Dao).persist(any(TeleplanS21.class));
        verify(s00Dao, never()).importDetail(any(TeleplanS00.class));
        verifyNoInteractions(claims);
    }

    @Test
    @DisplayName("should store nothing again for a remittance previously stored")
    void shouldStoreNothingAgain_whenRemittanceIsAlreadyStored() throws Exception {
        Files.writeString(documentDir.resolve(FILE_NAME), s21Line() + "\r\n", StandardCharsets.ISO_8859_1);
        TeleplanS21 stored = new TeleplanS21();
        stored.setId(10);
        when(s21Dao.findByFilenamePaymentPayeeNo(FILE_NAME, PAYMENT, PAYEE)).thenReturn(List.of(stored));
        assertThat(service().importFile(FILE_NAME)).isFalse();

        verify(s21Dao, never()).persist(any());
        verifyNoInteractions(claims);
    }

    private boolean upload(String... lines) throws Exception {
        Files.writeString(documentDir.resolve(FILE_NAME), String.join("\r\n", lines) + "\r\n", StandardCharsets.US_ASCII);
        return service().importFile(FILE_NAME);
    }

    /** Match the DAO's three-column lookup, including the blank payment for standalone C12. */
    private List<TeleplanS21> trackSummaries() {
        List<TeleplanS21> stored = new ArrayList<>();
        when(s21Dao.findByFilenamePaymentPayeeNo(eq(FILE_NAME), any(), any())).thenAnswer(call ->
                stored.stream().filter(t -> t.getPayment().equals(call.getArgument(1))
                        && t.getPayeeNo().equals(call.getArgument(2))).toList());
        doAnswer(call -> {
            TeleplanS21 row = call.getArgument(0);
            row.setId(41 + stored.size());
            stored.add(row);
            return null;
        }).when(s21Dao).persist(any(TeleplanS21.class));
        return stored;
    }

    @Test
    void shouldPassTheReadFailureOn_whenTheStagedFileIsMissing() {
        var importer = service();
        assertThatThrownBy(() -> importer.importFile(FILE_NAME)).isInstanceOf(IOException.class);
        verifyNoInteractions(s21Dao, s00Dao, c12Dao);
    }

    @Test
    void shouldStopWithoutAddingAnotherHeader_whenALegacySplitHasOnlyOneStoredSummary() throws Exception {
        var original = new TeleplanS21();
        original.setId(51);
        when(s21Dao.findByFilenamePaymentPayeeNo(FILE_NAME, PAYMENT, PAYEE)).thenReturn(List.of(original));
        String next = s21Line().replace("000012345", "000000001");

        String first = s21Line();
        assertThatThrownBy(() -> upload(first, next, REFUSAL)).isInstanceOf(TeleplanRemittanceFields.IncompleteSplitException.class);
        verify(s21Dao).findByFilenamePaymentPayeeNo(FILE_NAME, PAYMENT, PAYEE);
        verify(s21Dao, never()).persist(any(TeleplanS21.class));
        verifyNoInteractions(c12Dao);
    }

    @Test
    void shouldStopTheWholeFile_whenAnotherImportOwnsTheFolio() throws Exception {
        trackSummaries();
        org.mockito.Mockito.doThrow(new TeleplanRemittanceLocks.BusyException()).when(c12Dao).applyRefusal(any());
        assertThatThrownBy(() -> upload(REFUSAL, REFUSAL)).isInstanceOf(TeleplanRemittanceLocks.BusyException.class);
        verify(c12Dao).applyRefusal(any());
    }

    @Test
    void shouldStopTheWholeFile_whenAnEarlierUploadContainsThePayment() throws Exception {
        trackSummaries();
        org.mockito.Mockito.doThrow(new TeleplanS00Dao.DuplicateDetailException()).when(s00Dao).importDetail(any());
        String detail = "S02T99990000004" + PAYMENT + "P" + PRACTICE + "20260424"
                + " ".repeat(69) + "0000050" + "0000125" + " ".repeat(96) + "IPL1005213" + " ".repeat(31);
        String first = s21Line();
        assertThatThrownBy(() -> upload(first, detail, REFUSAL)).isInstanceOf(TeleplanS00Dao.DuplicateDetailException.class);
        verifyNoInteractions(c12Dao, claims);
    }

    @Test
    void shouldRejectTheEntireFile_whenAnotherFileContainsTheAdjustment() throws Exception {
        trackSummaries();
        org.mockito.Mockito.doThrow(new TeleplanS23Dao.DuplicateAdjustmentException())
                .when(s23Dao).importAdjustment(any());
        String adjustment = "S23" + PREFIX + "A" + PAYEE_CONTROL + "05123456789012"
                + "MSP DEDUCTION" + " ".repeat(7) + "G0100000500"
                + "00001000000000100000000050000000010000000150}000000200" + " ".repeat(32);
        String first = s21Line();
        assertThatThrownBy(() -> upload(first, adjustment, REFUSAL)).isInstanceOf(TeleplanS23Dao.DuplicateAdjustmentException.class);
        verifyNoInteractions(c12Dao);
    }

    @Test
    void shouldStopForManualReview_whenLegacyRefusalHasNoConfirmedHistory() throws Exception {
        trackSummaries();
        org.mockito.Mockito.doThrow(new TeleplanC12Dao.UnconfirmedRefusalException())
                .when(c12Dao).applyRefusal(any());
        assertThatThrownBy(() -> upload(REFUSAL, REFUSAL)).isInstanceOf(TeleplanC12Dao.UnconfirmedRefusalException.class);
        verify(c12Dao).applyRefusal(any());
    }

    @Test
    void shouldReuseTheCorrespondingSplitHeader_whenRecoveringRefusalsOnReplay() throws Exception {
        var headers = trackSummaries();
        String first = s21Line() + " ";
        String second = first.replace("000012345", "000000001");
        upload(first, second);
        // The lookup orders by payment only. Force equal payments to come back in reverse ID order.
        java.util.Collections.reverse(headers);
        upload(first, REFUSAL, second, REFUSAL.replace("0000127", "0000128"));
        var rows = ArgumentCaptor.forClass(TeleplanC12.class);
        verify(c12Dao, times(2)).applyRefusal(rows.capture());
        assertThat(rows.getAllValues()).extracting(TeleplanC12::getS21Id).containsExactly(41, 42);
        assertThat(headers).hasSize(2);
    }

    private static final String PREFIX = "T99990000000" + PAYMENT;
    private static final String PAYEE_CONTROL = PAYEE + "123456";
    private static final String PRACTICE = PAYEE_CONTROL + "91234";
    private static final String EXPLANATIONS = "HADRFXABCDXYZZ";
    private static final String REFUSAL = "C12T99990000005" + PAYEE + "91234" + EXPLANATIONS + "0000127" + " ".repeat(24);

    @Test
    void shouldApplyPartialHeldAndRejectedClaimsOnlyOnce_whenADetailedFileIsReplayed() throws Exception {
        var summaries = trackSummaries();
        String paid = "S01T99990000002" + PAYMENT + "P" + PRACTICE + "010000111" + " ".repeat(45)
                + "07000150R" + "0000123" + "0012345" + "20260422" + "  L1005213IP" + " ".repeat(29);
        String held = "S04T99990000003" + PAYMENT + "H" + PRACTICE + "20260423"
                + "0000124" + EXPLANATIONS + "L1005213IP" + " ".repeat(87);
        String full = "S02T99990000004" + PAYMENT + "P" + PRACTICE + "20260424"
                + " ".repeat(69) + "0000050" + "0000125" + " ".repeat(96) + "IPL1005213" + " ".repeat(31);
        assertThat(paid).hasSize(166);
        assertThat(held).hasSize(166);
        assertThat(full).hasSize(268);
        String[] file = {s21Line() + " ", paid, held, full, REFUSAL};
        assertThat(upload(file)).isTrue();
        assertThat(upload(file)).isTrue();
        assertThat(summaries).hasSize(1);
        var rows = ArgumentCaptor.forClass(TeleplanS00.class);
        verify(s00Dao, times(3)).importDetail(rows.capture());
        assertThat(rows.getAllValues()).extracting(TeleplanS00::getS00Type).containsExactly("S01", "S04", "S02");
        assertThat(rows.getAllValues()).extracting(TeleplanS00::getS21Id).containsOnly(41);
        TeleplanS00 partial = rows.getAllValues().getFirst();
        assertThat(partial.getPaidAmount()).isEqualTo("0012345");
        assertThat(partial.getAjc1()).isEqualTo("01");
        assertThat(partial.getAja7()).isEqualTo("000150R");
        TeleplanS00 hold = rows.getAllValues().get(1);
        assertThat(hold.getPaidAmount()).isEmpty();
        assertThat(hold.getExp7()).isEqualTo("ZZ");
        assertThat(hold.getMspRcdDate()).as("S04 P16").isEqualTo("20260423");
        var rejection = ArgumentCaptor.forClass(TeleplanC12.class);
        verify(c12Dao, times(2)).applyRefusal(rejection.capture());
        assertThat(rejection.getValue().getS21Id()).isEqualTo(41);
        assertThat(states()).isEqualTo(Map.of(123, MSPReconcile.SETTLED, 124, MSPReconcile.HELD, 125, MSPReconcile.PAIDWITHEXP));
        assertThat(archived).containsExactly("123 0000002", "124 0000003", "125 0000004");
    }

    @Test
    void shouldReadOverEmptyLines_betweenTheRecordsAndAtTheEnd() throws Exception {
        trackSummaries();

        upload(s21Line(), "", REFUSAL, "   ", "");

        verify(s21Dao).persist(any());
        verify(c12Dao).applyRefusal(any());
    }

    /** Such a file is damaged, and none of its records may count. */
    @Test
    void shouldRefuseTheFile_whenALineIsTooShortForARecord() {
        trackSummaries();

        String first = s21Line();
        assertThatThrownBy(() -> upload(first, "S0")).isInstanceOf(IndexOutOfBoundsException.class);
    }

    /** Also a claim that the clinic does not have keeps only its record. */
    @Test
    void shouldLeaveASettledOrUnknownClaim_whateverTheRecordSays() throws Exception {
        trackSummaries();
        String refused = "S03T99990000004" + PAYMENT + "R" + PRACTICE + "20260424"
                + " ".repeat(69) + "0000000" + "0000125" + " ".repeat(96) + "IPL1005213" + " ".repeat(31);
        clinic.put(125, claim(MSPReconcile.SETTLED));
        doReturn(null).when(claims).lockForRemittance(126);

        upload(s21Line(), refused, refused.replace("0000125", "0000126"));

        verify(s00Dao, times(2)).importDetail(any());
        assertThat(states()).isEqualTo(Map.of(125, MSPReconcile.SETTLED));
        assertThat(archived).isEmpty();
    }

    @Test
    void shouldRouteRefusalsByPayee_whenTheLastSummaryWasAlreadyImported() throws Exception {
        var summaries = trackSummaries();
        String other = s21Line().replace(PAYEE, "54321");
        upload(other);
        String[] mixed = {s21Line(), other, REFUSAL};
        assertThat(upload(mixed)).isTrue();
        assertThat(upload(mixed)).isTrue();
        assertThat(summaries).extracting(TeleplanS21::getPayeeNo).containsExactly("54321", PAYEE);
        var rows = ArgumentCaptor.forClass(TeleplanC12.class);
        verify(c12Dao, times(2)).applyRefusal(rows.capture());
        assertThat(rows.getAllValues()).extracting(TeleplanC12::getS21Id).containsExactly(42, 42);
        assertThat(rows.getValue().getPayeeNo()).isEqualTo(PAYEE);
    }

    @Test
    void shouldResumeIncompleteRefusals_whenTheStandaloneHeaderAlreadyExists() throws Exception {
        var summaries = trackSummaries();
        String second = REFUSAL.replace("0000005", "0000006").replace("0000127", "0000128");
        upload(REFUSAL);
        upload(REFUSAL, second);
        assertThat(summaries).hasSize(1);
        var rows = ArgumentCaptor.forClass(TeleplanC12.class);
        verify(c12Dao, times(3)).applyRefusal(rows.capture());
        assertThat(rows.getAllValues()).extracting(TeleplanC12::getOfficeFolioClaimNo)
                .containsExactly("0000127", "0000127", "0000128");
    }

    @Test
    void shouldKeepThePayeeAndSignedAdjustments_whenSummaryRecordsAreReplayed() throws Exception {
        var summaries = trackSummaries();
        String practitioner = "S22" + PREFIX + "Y" + PRACTICE + "TEST NAME" + " ".repeat(16)
                + "000023467000012345" + " ".repeat(83);
        String amounts = "MSP DEDUCTION" + " ".repeat(7) + "G0100000500"
                + "00001000000000100000000050000000010000000150}000000200" + " ".repeat(32);
        String message = "TEST" + " ".repeat(75) + "Z";
        String[] file = {s21Line() + " ", practitioner,
                "S23" + PREFIX + "A" + PAYEE_CONTROL + "05123456789012" + amounts,
                "S24" + PREFIX + "S" + PAYEE_CONTROL + "06999999999999" + amounts,
                "S25" + PREFIX + "B" + PRACTICE + message + " ".repeat(46)};
        assertThat(file).allSatisfy(row -> assertThat(row).hasSize(166));
        assertThat(upload(file)).isFalse();
        assertThat(upload(file)).isFalse();
        assertThat(summaries).hasSize(1);
        var totals = ArgumentCaptor.forClass(TeleplanS22.class);
        verify(s22Dao).persist(totals.capture());
        assertThat(totals.getValue().getS21Id()).isEqualTo(41);
        assertThat(totals.getValue().getPractitionerNo()).isEqualTo("91234");
        assertThat(totals.getValue().getAmountBilled()).isEqualTo("000023467");
        assertThat(totals.getValue().getAmountPaid()).isEqualTo("000012345");
        var adjustments = ArgumentCaptor.forClass(TeleplanS23.class);
        verify(s23Dao, times(2)).importAdjustment(adjustments.capture());
        assertThat(adjustments.getAllValues()).extracting(TeleplanS23::getS23Type).containsExactly("S23", "S24");
        assertThat(adjustments.getAllValues()).extracting(TeleplanS23::getAji)
                .containsExactly("123456789012", "999999999999");
        assertThat(adjustments.getAllValues()).allSatisfy(row -> {
            assertThat(row.getS21Id()).isEqualTo(41);
            assertThat(row.getPayeeNo()).as("S23/S24 P10").isEqualTo(PAYEE);
            assertThat(row.getAdjMade()).isEqualTo("00000150}");
            assertThat(row.getAdjOutstanding()).isEqualTo("000000200");
        });
        var broadcasts = ArgumentCaptor.forClass(TeleplanS25.class);
        verify(s25Dao).persist(broadcasts.capture());
        assertThat(broadcasts.getValue().getMessage()).isEqualTo(message);
        assertThat(broadcasts.getValue().getS21Id()).isEqualTo(41);
        verifyNoInteractions(s00Dao, c12Dao);
        verifyNoInteractions(claims);
    }

    @Test
    void shouldReuseTheRefusalHeader_whenStandaloneC12RecordsAreReadAgain() throws Exception {
        var summaries = trackSummaries();
        assertThat(REFUSAL).hasSize(70);
        assertThat(upload(REFUSAL)).isTrue();
        assertThat(upload(REFUSAL)).isTrue();
        assertThat(summaries).singleElement().satisfies(row -> {
            assertThat(row.getStatus()).isEqualTo('D');
            assertThat(row.getPayment()).isEmpty();
            assertThat(row.getPayeeNo()).isEqualTo(PAYEE);
        });
        var saved = ArgumentCaptor.forClass(TeleplanC12.class);
        verify(c12Dao, times(2)).applyRefusal(saved.capture());
        TeleplanC12 row = saved.getValue();
        assertThat(row.getS21Id()).isEqualTo(41);
        assertThat(row.getOfficeFolioClaimNo()).isEqualTo("0000127");
        assertThat(row.getExp4()).isEqualTo("AB");
        assertThat(row.getExp5()).isEqualTo("CD");
        assertThat(row.getExp6()).isEqualTo("XY");
        assertThat(row.getExp7()).isEqualTo("ZZ");
        assertThat(summaries.getFirst().getLineCode()).isNull();
        verifyNoInteractions(claims);
    }

    @Test
    void shouldAllowRefusalsBeforeAPayeeSummary_whenAFileAlsoContainsControlAndMessageRecords() throws Exception {
        var summaries = trackSummaries();
        assertThat(upload("M01" + " ".repeat(373), REFUSAL, s21Line() + " ", "VRC" + " ".repeat(163)))
                .isTrue();
        assertThat(summaries).extracting(TeleplanS21::getStatus).containsExactly('D', 'N');
        verify(c12Dao).applyRefusal(any(TeleplanC12.class));
        verifyNoInteractions(s00Dao, s22Dao, s23Dao, s25Dao);
    }
}
