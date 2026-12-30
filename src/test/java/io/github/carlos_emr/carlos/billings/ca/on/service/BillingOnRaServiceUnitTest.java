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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingRaDetailDto;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.dao.RaHeaderDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.RaDetail;
import io.github.carlos_emr.carlos.commn.model.RaHeader;
import io.github.carlos_emr.carlos.commn.model.Demographic;

import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Behavioral tests for {@link BillingOnRaService}, the RA (Remittance
 * Advice) processing service. The full surface (576 LOC) has a 200+ LOC
 * fixed-width parser ({@code importRAFile}) and complex {@code getRASummary}
 * iteration where a silent-failure review flagged the
 * partial-result swallow on DAO error. This suite covers the simpler
 * write/query methods and pins the silent-swallow contract on the summary
 * path so a future fix-closed change surfaces here.
 */
@DisplayName("BillingOnRaService")
@Tag("unit")
@Tag("billing")
class BillingOnRaServiceUnitTest extends CarlosUnitTestBase {

    private RaDetailDao raDetailDao;
    private RaHeaderDao raHeaderDao;
    private BillingONCHeader1Dao cheader1Dao;
    private BillingOnRaService service;
    private String previousDocumentDir;
    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        raDetailDao = mock(RaDetailDao.class);
        raHeaderDao = mock(RaHeaderDao.class);
        cheader1Dao = mock(BillingONCHeader1Dao.class);
        service = new BillingOnRaService(raDetailDao, raHeaderDao, cheader1Dao);
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toAbsolutePath().toString());
    }

    @AfterEach
    void tearDown() {
        if (previousDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    // ---- addOneRADtRecord: write to ra_detail --------------------------

    @Test
    void shouldPersistRaDetailWithExpectedFields_whenAddOneRADtRecord() {
        BillingRaDetailDto dto = new BillingRaDetailDto();
        dto.setRaheader_no("99");
        dto.setProviderohip_no("012345");
        dto.setBilling_no("1001");
        dto.setService_code("A001A");
        dto.setService_count("1");
        dto.setHin("9876543225");
        dto.setAmountclaim("33.70");
        dto.setAmountpay("33.70");
        dto.setService_date("20260101");
        dto.setError_code("");
        dto.setBilltype("HCP");
        dto.setClaim_no("CLM-001");

        ArgumentCaptor<RaDetail> captor = ArgumentCaptor.forClass(RaDetail.class);
        doAnswer(invocation -> {
            invocation.getArgument(0, RaDetail.class).setId(501);
            return null;
        }).when(raDetailDao).persist(any(RaDetail.class));

        int id = service.addOneRADtRecord(dto);

        verify(raDetailDao).persist(captor.capture());
        RaDetail r = captor.getValue();
        assertThat(id).isEqualTo(501);
        assertThat(r.getRaHeaderNo()).isEqualTo(99);
        assertThat(r.getProviderOhipNo()).isEqualTo("012345");
        assertThat(r.getBillingNo()).isEqualTo(1001);
        assertThat(r.getServiceCode()).isEqualTo("A001A");
        assertThat(r.getServiceDate()).isEqualTo("20260101");
        assertThat(r.getBillType()).isEqualTo("HCP");
        assertThat(r.getClaimNo()).isEqualTo("CLM-001");
    }

    // ---- getPropBillNoRAHeaderNo: simple aggregate ---------------------

    @Test
    void shouldReturnBillingNoToHeaderMap_whenGetPropBillNoRAHeaderNo() {
        RaDetail r1 = new RaDetail();
        r1.setBillingNo(1001);
        RaDetail r2 = new RaDetail();
        r2.setBillingNo(1002);
        when(raDetailDao.findByRaHeaderNo(99)).thenReturn(List.of(r1, r2));

        Properties props = service.getPropBillNoRAHeaderNo("99");

        assertThat(props.getProperty("1001")).isEqualTo("99");
        assertThat(props.getProperty("1002")).isEqualTo("99");
    }

    @Test
    void shouldReturnEmptyProperties_whenNoRADetailsFound() {
        when(raDetailDao.findByRaHeaderNo(99)).thenReturn(Collections.emptyList());

        Properties props = service.getPropBillNoRAHeaderNo("99");

        assertThat(props).isEmpty();
    }

    // ---- getRAClaimNo4BillingNo ----------------------------------------

    @Test
    void shouldReturnLastClaimNo_whenMultipleDetailsForBillingNo() {
        RaDetail a = new RaDetail();
        a.setClaimNo("CLM-A");
        RaDetail b = new RaDetail();
        b.setClaimNo("CLM-B");
        when(raDetailDao.findByBillingNo(1001)).thenReturn(List.of(a, b));

        // Loops over results and assigns each — the last one wins.
        assertThat(service.getRAClaimNo4BillingNo("1001")).isEqualTo("CLM-B");
    }

    @Test
    void shouldReturnEmptyString_whenNoClaimsForBillingNo() {
        when(raDetailDao.findByBillingNo(1001)).thenReturn(Collections.emptyList());

        assertThat(service.getRAClaimNo4BillingNo("1001")).isEmpty();
    }

    // ---- getRABillingNo4Code: dedupe via Set ---------------------------

    @Test
    void shouldDedupeBillingNos_whenGetRABillingNo4Code() {
        RaDetail a = new RaDetail();
        a.setBillingNo(1001);
        RaDetail b = new RaDetail();
        b.setBillingNo(1001); // dupe
        RaDetail c = new RaDetail();
        c.setBillingNo(1002);
        when(raDetailDao.findByRaHeaderNoAndServiceCodes(99, List.of("A001A")))
                .thenReturn(List.of(a, b, c));

        List<String> ret = service.getRABillingNo4Code("99", List.of("A001A"));

        assertThat(ret).containsExactlyInAnyOrder("1001", "1002");
    }

    @Test
    void shouldPassEachCodeAsItsOwnElement_whenLookingUpBillingNos() {
        when(raDetailDao.findByRaHeaderNoAndServiceCodes(99, List.of("P006A", "P020A")))
                .thenReturn(Collections.emptyList());

        service.getRABillingNo4Code("99", List.of("P006A", "P020A"));

        verify(raDetailDao).findByRaHeaderNoAndServiceCodes(99, List.of("P006A", "P020A"));
    }

    @Test
    void shouldReturnNoBillingNos_whenNoCodesAreGiven() {
        assertThat(service.getRABillingNo4Code("99", List.of())).isEmpty();
        assertThat(service.getRABillingNo4Code("99", null)).isEmpty();

        verify(raDetailDao, never()).findByRaHeaderNoAndServiceCodes(anyInt(), anyList());
    }

    @Test
    void shouldLeaveOutUnlinkedClaims_whenBillingNoIsNotPositive() {
        RaDetail unlinked = new RaDetail();
        unlinked.setBillingNo(-1);
        RaDetail zero = new RaDetail();
        zero.setBillingNo(0);
        RaDetail linked = new RaDetail();
        linked.setBillingNo(12);
        when(raDetailDao.findByRaHeaderNoAndServiceCodes(99, List.of("A001A")))
                .thenReturn(List.of(unlinked, zero, linked));

        assertThat(service.getRABillingNo4Code("99", List.of("A001A"))).containsExactly("12");
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> accountingNumbers() {
        return java.util.stream.Stream.of(
                org.junit.jupiter.params.provider.Arguments.of(null, 0),
                org.junit.jupiter.params.provider.Arguments.of("        ", 0),
                org.junit.jupiter.params.provider.Arguments.of("99999999999", -1),
                org.junit.jupiter.params.provider.Arguments.of("00000123", 123),
                org.junit.jupiter.params.provider.Arguments.of("12-3    ", -1),
                org.junit.jupiter.params.provider.Arguments.of("12 3    ", -1),
                org.junit.jupiter.params.provider.Arguments.of("ABC12345", -1),
                org.junit.jupiter.params.provider.Arguments.of("-       ", -1),
                org.junit.jupiter.params.provider.Arguments.of("-0000123", -1),
                org.junit.jupiter.params.provider.Arguments.of("\uFF11\uFF12\uFF13     ", -1));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("accountingNumbers")
    void shouldMapAccountingNumber_toClaimId(String accountingNumber, int expected) {
        assertThat(BillingOnRaService.claimIdFromAccountingNumber(accountingNumber)).isEqualTo(expected);
    }

    @Test
    void shouldImportTheClaimAsUnlinked_whenTheAccountingNumberIsNotAllDigits() throws Exception {
        stubStatefulRaDaos();
        Path file = tempDir.resolve("unlinked.ra");
        Files.write(file, List.of(h1("20260401", "000001000", "0"), h4("12-3    "), h5()));

        service.importRAFile(file.toString());

        assertThat(persistedDetails).hasSize(1);
        assertThat(persistedDetails.get(0).getBillingNo()).isEqualTo(-1);
    }

    @Test
    void shouldLinkTheClaim_whenTheAccountingNumberIsZeroPadded() throws Exception {
        stubStatefulRaDaos();
        Path file = tempDir.resolve("linked.ra");
        Files.write(file, List.of(h1("20260401", "000001000", "0"), h4("00000123"), h5()));

        service.importRAFile(file.toString());

        assertThat(persistedDetails).hasSize(1);
        assertThat(persistedDetails.get(0).getBillingNo()).isEqualTo(123);
    }

    // ---- updateBillingStatus -------------------------------------------

    @Test
    void shouldFlipStatusAndMerge_whenUpdateBillingStatusOnActiveHeader() {
        BillingONCHeader1 header = mock(BillingONCHeader1.class);
        when(header.isActive()).thenReturn(true);
        when(cheader1Dao.find(42)).thenReturn(header);

        boolean ret = service.updateBillingStatus("42", "S");

        assertThat(ret).isTrue();
        verify(header).setStatusStrict("S");
        verify(cheader1Dao).merge(header);
    }

    @Test
    void shouldNotMutate_whenUpdateBillingStatusOnInactiveHeader() {
        BillingONCHeader1 header = mock(BillingONCHeader1.class);
        when(header.isActive()).thenReturn(false);
        when(cheader1Dao.find(42)).thenReturn(header);

        boolean ret = service.updateBillingStatus("42", "S");

        assertThat(ret).isTrue();
        verify(header, never()).setStatus(any());
        verify(cheader1Dao, never()).merge(any(BillingONCHeader1.class));
    }

    @Test
    void shouldReturnFalse_whenUpdateBillingStatusHeaderNotFound() {
        when(cheader1Dao.find(42)).thenReturn(null);

        boolean ret = service.updateBillingStatus("42", "S");

        assertThat(ret).isFalse();
        verify(cheader1Dao, never()).merge(any(BillingONCHeader1.class));
    }

    @Test
    void shouldResetHeaderTotals_whenImportFileContainsMultipleH1Records() throws Exception {
        List<RaHeader> persistedHeaders = new ArrayList<>();
        final int[] nextId = {1};
        org.mockito.Mockito.doAnswer(invocation -> {
            RaHeader header = invocation.getArgument(0);
            ReflectionTestUtils.setField(header, "id", nextId[0]++);
            persistedHeaders.add(header);
            return null;
        }).when(raHeaderDao).persist(any(RaHeader.class));
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of());
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenAnswer(invocation -> {
            String paymentDate = invocation.getArgument(1);
            return persistedHeaders.stream()
                    .filter(header -> paymentDate.equals(header.getPaymentDate()))
                    .toList();
        });

        Path file = tempDir.resolve("multi-h1.ra");
        Files.write(file, List.of(
                h1("20260401", "000001000", "0"),
                h4("00000001"),
                h5(),
                h1("20260415", "000002000", "0"),
                h4("00000002"),
                h5()));

        service.importRAFile(file.toString());

        ArgumentCaptor<RaHeader> mergeCaptor = ArgumentCaptor.forClass(RaHeader.class);
        verify(raHeaderDao, org.mockito.Mockito.times(2)).merge(mergeCaptor.capture());
        assertThat(mergeCaptor.getAllValues())
                .extracting(RaHeader::getPaymentDate, RaHeader::getRecords, RaHeader::getClaims)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("20260401", "1", "1"),
                        org.assertj.core.groups.Tuple.tuple("20260415", "1", "1"));
    }

    private final List<RaHeader> persistedHeaders = new ArrayList<>();
    private final List<RaDetail> persistedDetails = new ArrayList<>();

    /** Stateful DAO mocks: ids from 1, lookups by filename and payment date, details by header id. */
    private void stubStatefulRaDaos() {
        final int[] nextId = {1};
        doAnswer(invocation -> {
            RaHeader header = invocation.getArgument(0);
            ReflectionTestUtils.setField(header, "id", nextId[0]++);
            persistedHeaders.add(header);
            return null;
        }).when(raHeaderDao).persist(any(RaHeader.class));
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenAnswer(invocation -> {
            String filename = invocation.getArgument(0);
            String paymentDate = invocation.getArgument(1);
            return persistedHeaders.stream().filter(h -> filename.equals(h.getFilename())
                    && paymentDate.equals(h.getPaymentDate())).toList();
        });
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenAnswer(invocation -> {
            String filename = invocation.getArgument(0);
            String paymentDate = invocation.getArgument(1);
            return persistedHeaders.stream().filter(h -> filename.equals(h.getFilename())
                    && paymentDate.equals(h.getPaymentDate())).toList();
        });
        doAnswer(invocation -> {
            persistedDetails.add(invocation.getArgument(0));
            return null;
        }).when(raDetailDao).persist(any(RaDetail.class));
        when(raDetailDao.findByRaHeaderNo(anyInt())).thenAnswer(invocation -> {
            int headerNo = invocation.getArgument(0);
            return persistedDetails.stream().filter(d -> d.getRaHeaderNo() == headerNo).toList();
        });
    }

    @Test
    void shouldSaveDetailsOfEveryGroup_whenTwoH1RecordsShareAPaymentDate() throws Exception {
        stubStatefulRaDaos();
        Path file = tempDir.resolve("same-date.ra");
        Files.write(file, List.of(
                h1("20260401", "000001000", "0"), h4("00000001"), h5(),
                h7("40", "C", "00000100", "+", "FIRST"),
                h1("20260401", "000002000", "0"), h4("00000002"), h5(), h5(),
                h7("40", "C", "00000200", "+", "SECOND")));

        service.importRAFile(file.toString());

        assertThat(persistedHeaders).hasSize(1);
        assertThat(persistedDetails).hasSize(3).allMatch(detail -> detail.getRaHeaderNo() == 1);
        RaHeader header = persistedHeaders.get(0);
        assertThat(header.getRecords()).isEqualTo("2");
        assertThat(header.getClaims()).isEqualTo("3");
        assertThat(header.getContent()).contains("FIRST").contains("SECOND");
    }

    @Test
    void shouldResumeFirstGroup_whenAnotherPaymentDateComesBetween() throws Exception {
        stubStatefulRaDaos();
        Path file = tempDir.resolve("interleaved.ra");
        Files.write(file, List.of(
                h1("20260401", "000001000", "0"), h4("00000001"), h5(),
                h1("20260415", "000002000", "0"), h4("00000002"), h5(),
                h1("20260401", "000003000", "0"), h4("00000003"), h5()));

        service.importRAFile(file.toString());

        assertThat(persistedHeaders)
                .extracting(RaHeader::getPaymentDate, RaHeader::getRecords, RaHeader::getClaims)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("20260401", "2", "2"),
                        org.assertj.core.groups.Tuple.tuple("20260415", "1", "1"));
        assertThat(persistedDetails).extracting(RaDetail::getRaHeaderNo).containsExactly(1, 2, 1);
    }

    @Test
    void shouldSaveNoDetails_whenFileWithRepeatedPaymentDateWasAlreadyImported() throws Exception {
        RaHeader existing = new RaHeader();
        ReflectionTestUtils.setField(existing, "id", 7);
        existing.setPaymentDate("20260401");
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of(existing));
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenReturn(List.of(existing));
        when(raDetailDao.findByRaHeaderNo(7)).thenReturn(List.of(new RaDetail()));
        Path file = tempDir.resolve("reimport.ra");
        Files.write(file, List.of(
                h1("20260401", "000001000", "0"), h4("00000001"), h5(),
                h1("20260401", "000002000", "0"), h4("00000002"), h5()));

        service.importRAFile(file.toString());

        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        verify(raDetailDao, never()).persist(any(RaDetail.class));
    }

    // ---- B4: header reuse and renamed-copy refusal ---------------------

    /** A header already in the database: payee "PAYABLE", one record, one claim, status N. */
    private static RaHeader storedHeader(Integer id, String filename, String paymentDate, String total) {
        RaHeader header = new RaHeader();
        if (id != null) {
            ReflectionTestUtils.setField(header, "id", id);
        }
        header.setFilename(filename);
        header.setPaymentDate(paymentDate);
        header.setPayable("PAYABLE");
        header.setTotalAmount(total);
        header.setRecords("1");
        header.setClaims("1");
        header.setStatus("N");
        header.setContent("<xml_cheque>" + total + "</xml_cheque>");
        return header;
    }

    /**
     * Answers {@code findCurrentByPaymentDate} with the given headers of that date from other
     * files, plus the headers this import has persisted on that date.
     */
    private void stubCurrentByPaymentDate(RaHeader... others) {
        when(raHeaderDao.findCurrentByPaymentDate(any())).thenAnswer(invocation -> {
            String paymentDate = invocation.getArgument(0);
            List<RaHeader> found = new ArrayList<>();
            for (RaHeader other : others) {
                if (paymentDate.equals(other.getPaymentDate())) {
                    found.add(other);
                }
            }
            persistedHeaders.stream().filter(h -> paymentDate.equals(h.getPaymentDate())).forEach(found::add);
            return found;
        });
    }

    @Test
    void shouldWriteNoDetails_whenAnEarlierHeaderOfTheFileHoldsTheDetails() throws Exception {
        RaHeader withDetails = storedHeader(7, "reimport.ra", "20260401", "10.00");
        RaHeader empty = storedHeader(8, "reimport.ra", "20260401", "10.00");
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of(withDetails, empty));
        when(raDetailDao.findByRaHeaderNo(7)).thenReturn(List.of(new RaDetail()));
        when(raDetailDao.findByRaHeaderNo(8)).thenReturn(List.of());
        Path file = tempDir.resolve("reimport.ra");
        Files.write(file, List.of(h1("20260401", "000001000", "0"), h4("00000001"), h5()));

        service.importRAFile(file.toString());

        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        verify(raDetailDao, never()).persist(any(RaDetail.class));
    }

    @Test
    void shouldReuseTheEmptyHeader_whenTheSameZeroClaimFileIsImportedAgain() throws Exception {
        RaHeader empty = storedHeader(7, "zero.ra", "20260401", "10.00");
        empty.setPayable(null);
        empty.setRecords("0");
        empty.setClaims("0");
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of(empty));
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenReturn(List.of(empty));
        when(raDetailDao.findByRaHeaderNo(7)).thenReturn(List.of());
        Path file = tempDir.resolve("zero.ra");
        Files.write(file, List.of(h1("20260401", "000001000", "0"), h7("40", "C", "00001000", "+", "PAYMENT")));

        service.importRAFile(file.toString());

        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        ArgumentCaptor<RaHeader> merged = ArgumentCaptor.forClass(RaHeader.class);
        verify(raHeaderDao, org.mockito.Mockito.times(1)).merge(merged.capture());
        assertThat(merged.getValue()).isSameAs(empty);
        assertThat(empty.getPayable().trim()).isEqualTo("PAYABLE");
        assertThat(merged.getValue().getRecords()).isEqualTo("0");
        assertThat(merged.getValue().getClaims()).isEqualTo("0");
        assertThat(merged.getValue().getContent()).contains("PAYMENT");
    }

    @Test
    void shouldWriteDetailsUnderTheLowestEmptyHeader_whenSeveralEmptyHeadersMatch() throws Exception {
        RaHeader nine = storedHeader(9, "two-empty.ra", "20260401", "10.00");
        RaHeader seven = storedHeader(7, "two-empty.ra", "20260401", "10.00");
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of(nine, seven));
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenReturn(List.of(nine, seven));
        when(raDetailDao.findByRaHeaderNo(anyInt())).thenReturn(List.of());
        Path file = tempDir.resolve("two-empty.ra");
        Files.write(file, List.of(h1("20260401", "000001000", "0"), h4("00000001"), h5()));

        service.importRAFile(file.toString());

        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        verify(raHeaderDao).merge(seven);
        verify(raHeaderDao, never()).merge(nine);
        ArgumentCaptor<RaDetail> detail = ArgumentCaptor.forClass(RaDetail.class);
        verify(raDetailDao).persist(detail.capture());
        assertThat(detail.getValue().getRaHeaderNo()).isEqualTo(7);
    }

    @Test
    void shouldWriteDetailsUnderTheLowestEmptyHeader_whenItIsListedFirst() throws Exception {
        RaHeader seven = storedHeader(7, "two-empty.ra", "20260401", "10.00");
        RaHeader nine = storedHeader(9, "two-empty.ra", "20260401", "10.00");
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of(seven, nine));
        when(raDetailDao.findByRaHeaderNo(anyInt())).thenReturn(List.of());
        Path file = tempDir.resolve("two-empty.ra");
        Files.write(file, List.of(h1("20260401", "000001000", "0"), h4("00000001"), h5()));

        service.importRAFile(file.toString());

        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        ArgumentCaptor<RaDetail> detail = ArgumentCaptor.forClass(RaDetail.class);
        verify(raDetailDao).persist(detail.capture());
        assertThat(detail.getValue().getRaHeaderNo()).isEqualTo(7);
    }

    @Test
    void shouldRefuseTheFile_whenAnotherFileAlreadyHoldsTheSameRemittanceAdvice() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate(storedHeader(1000, "PA0001.001", "20261115", "123.45"));
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(h1("20261115", "000012345", "0"), h4("00000001"), h5()));

        Files.copy(file, tempDir.resolve("PA0001.001"));
        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class, refused -> {
                    assertThat(refused.getStoredFilename()).isEqualTo("PA0001.001");
                    assertThat(refused.getPaymentDate()).isEqualTo("20261115");
                    assertThat(refused.getTotal()).isEqualTo("123.45");
                    assertThat(refused.getMessage())
                            .isEqualTo("Remittance advice already imported from another file")
                            .doesNotContain("PA0001");
                });
    }

    @Test
    void shouldRefuseARenamedReplay_whenAReportRefreshChangedTheStoredCounts() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate();
        List<String> lastGroup = List.of(h1("20261115", "000012345", "0"), h4("00000002"), h5());
        Path first = tempDir.resolve("PA0001.001");
        List<String> groups = new ArrayList<>(List.of(h1("20261101", "000011111", "0"), h4("00000001"), h5()));
        groups.addAll(lastGroup);
        Files.write(first, groups);
        service.importRAFile(first.toString());
        RaHeader lastHeader = persistedHeaders.stream()
                .filter(header -> "20261115".equals(header.getPaymentDate())).findFirst().orElseThrow();
        lastHeader.setRecords("2");
        lastHeader.setClaims("2");

        Path replay = tempDir.resolve("PA0001.001-2");
        Files.write(replay, lastGroup);

        assertThatThrownBy(() -> service.importRAFile(replay.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class,
                        refusal -> {
                            assertThat(refusal.getStoredFilename()).isEqualTo("PA0001.001");
                            assertThat(refusal.isConfirmedCopy()).isTrue();
                        });
    }

    @Test
    void shouldRefuseARenamedZeroClaimReplay_whenTheLegacyFileIsArchived() throws Exception {
        stubStatefulRaDaos();
        RaHeader legacy = storedHeader(1000, "PA0001.001", "20261115", "123.45");
        legacy.setRecords("0");
        legacy.setClaims("0");
        legacy.setContent(legacy.getContent() + "<xml_source_sha256>truncated</xml_source_sha256>");
        assertThat(BillingOnRaService.sourceHashFragment(legacy.getContent())).isEmpty();
        stubCurrentByPaymentDate(legacy);
        Path replay = tempDir.resolve("PA0001.001-2");
        Files.write(replay, List.of(h1("20261115", "000012345", "0"), h7("40", "C", "00001000", "+", "PAYMENT")));

        assertThatThrownBy(() -> service.importRAFile(replay.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class,
                        refusal -> {
                            assertThat(refusal.getStoredFilename()).isEqualTo("PA0001.001");
                            assertThat(refusal.isConfirmedCopy()).isFalse();
                        });
    }

    @Test
    void shouldImportDistinctAdvice_whenItsStoredDatePayeeAmountsAndCountsMatch() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate();
        Path first = tempDir.resolve("PA0001.001");
        Files.write(first, List.of(h1("20261115", "000012345", "0"), h4("00000001"), h5()));
        service.importRAFile(first.toString());
        Path different = tempDir.resolve("PA0001.002");
        Files.write(different, List.of(h1("20261115", "000012345", "0"), h4("00000002"), h5()));

        assertThat(service.importRAFile(different.toString())).isTrue();

        assertThat(persistedHeaders).hasSize(2);
        assertThat(persistedDetails).extracting(RaDetail::getBillingNo).containsExactly(1, 2);
    }

    @Test
    void shouldImportDistinctAdvice_whenTheTransactionMessageBytesDiffer() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate();
        String header = h1("20261115", "000012345", "0");
        Path first = tempDir.resolve("PA0001.001");
        Path distinct = tempDir.resolve("PA0001.002");
        Files.write(first, List.of(header, h7("40", "C", "00001000", "+", "FAKE CAF\u00e9")),
                StandardCharsets.ISO_8859_1);
        Files.write(distinct, List.of(header, h7("40", "C", "00001000", "+", "FAKE CAF\u00ea")),
                StandardCharsets.ISO_8859_1);

        assertThat(service.importRAFile(first.toString())).isTrue();
        assertThat(service.importRAFile(distinct.toString())).isTrue();
        assertThat(persistedHeaders).hasSize(2)
                .extracting(h -> BillingOnRaService.sourceHashFragment(h.getContent())).doesNotHaveDuplicates();

        Path copy = Files.copy(distinct, tempDir.resolve("PA0001.002-2"));
        assertThatThrownBy(() -> service.importRAFile(copy.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class, refusal -> {
                    assertThat(refusal.getStoredFilename()).isEqualTo("PA0001.002");
                    assertThat(refusal.isConfirmedCopy()).isTrue();
                });
    }

    @Test
    void shouldRefuseARenamedReplay_whenOnlyLineEndingsAndBlankLinesChange() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate();
        String header = h1("20261115", "000012345", "0");
        String transaction = h7("40", "C", "00001000", "+", "FAKE PAYMENT");
        Path first = tempDir.resolve("PA0001.001");
        Files.writeString(first, header + "\n" + transaction + "\n", StandardCharsets.US_ASCII);
        assertThat(service.importRAFile(first.toString())).isTrue();
        String originalAsciiHash = DigestUtils.sha256Hex(header + "\n" + transaction + "\n");
        assertThat(persistedHeaders).singleElement().satisfies(h ->
                assertThat(BillingOnRaService.sourceHashFragment(h.getContent()))
                        .isEqualTo("<xml_source_sha256>" + originalAsciiHash + "</xml_source_sha256>"));

        Path copy = tempDir.resolve("PA0001.001-2");
        Files.writeString(copy, header + "\r\n\r\n \t \r\n" + transaction, StandardCharsets.US_ASCII);
        assertThatThrownBy(() -> service.importRAFile(copy.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class,
                        refusal -> assertThat(refusal.isConfirmedCopy()).isTrue());
    }

    @Test
    void shouldReportTheConfirmedSource_whenEarlierLegacyHeadersAlsoMatch() throws Exception {
        stubStatefulRaDaos();
        Path original = tempDir.resolve("PA0001.003");
        Files.write(original, List.of(h1("20261115", "000012345", "0"), h4("00000001"), h5()));
        assertThat(service.importRAFile(original.toString())).isTrue();
        stubCurrentByPaymentDate(storedHeader(1000, "PA0001.001", "20261115", "123.45"),
                storedHeader(1001, "PA0001.002", "20261115", "123.45"));

        Path copy = Files.copy(original, tempDir.resolve("PA0001.004"));

        assertThatThrownBy(() -> service.importRAFile(copy.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class, refusal -> {
                    assertThat(refusal.getStoredFilename()).isEqualTo("PA0001.003");
                    assertThat(refusal.isConfirmedCopy()).isTrue();
                });
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2026111 | RA file contains an incomplete payment date.",
            "/0261115 | RA file contains an invalid payment date.",
            "A0261115 | RA file contains an invalid payment date."
    })
    void shouldRefuseTheSourceWithoutTakingLocks_whenItsPaymentDateIsMalformed(String paymentDate, String reason)
            throws Exception {
        Path file = tempDir.resolve("PA0001.001");
        Files.writeString(file, h1("20261115", "000012345", "0").substring(0, 21) + paymentDate);

        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOf(BillingValidationException.class).hasMessage(reason);

        verify(raHeaderDao, never()).lockImportPaymentDates(any());
        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        verify(raDetailDao, never()).persist(any(RaDetail.class));
    }

    @Test
    void shouldRefuseTheSource_whenThereIsNoCompleteRecordToLock() throws Exception {
        Path file = tempDir.resolve("PA0001.001");
        Files.writeString(file, "H");

        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOf(BillingValidationException.class).hasMessageContaining("record too short to identify");

        verify(raHeaderDao, never()).lockImportPaymentDates(any());
        verify(raHeaderDao, never()).persist(any(RaHeader.class));
    }

    @Test
    void shouldRefuseTheSource_whenItsPaymentDateChangesAfterPreflight() throws Exception {
        Path file = tempDir.resolve("PA0001.001");
        Files.write(file, List.of(h1("20261115", "000012345", "0"), h4("00000001"), h5()));
        doAnswer(invocation -> {
            Files.write(file, List.of(h1("20261116", "000012345", "0"), h4("00000001"), h5()));
            return null;
        }).when(raHeaderDao).lockImportPaymentDates(Set.of("20261115"));

        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOf(BillingValidationException.class).hasMessage("RA payment dates changed during import.");

        verify(raHeaderDao).lockImportPaymentDates(Set.of("20261115"));
        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        verify(raDetailDao, never()).persist(any(RaDetail.class));
    }

    @Test
    void shouldRefuseTheWholeFile_whenOnlyOneOfItsPaymentDatesWasImportedFromAnotherFile() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate(storedHeader(1000, "PA0001.001", "20261115", "123.45"));
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(
                h1("20261101", "000099999", "0"), h4("00000001"), h5(),
                h1("20261115", "000012345", "0"), h4("00000002"), h5()));

        Files.copy(file, tempDir.resolve("PA0001.001"));
        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class, refused -> {
                    assertThat(refused.getStoredFilename()).isEqualTo("PA0001.001");
                    assertThat(refused.getPaymentDate()).isEqualTo("20261115");
                    assertThat(refused.getTotal()).isEqualTo("123.45");
                });
    }

    @Test
    void shouldCompareTheWholeGroup_whenAPaymentDateRepeatsInTheFile() throws Exception {
        stubStatefulRaDaos();
        RaHeader stored = storedHeader(1000, "PA0001.001", "20261115", "123.45");
        stored.setRecords("2");
        stored.setClaims("2");
        stubCurrentByPaymentDate(stored);
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(
                h1("20261115", "000012345", "0"), h4("00000001"), h5(),
                h1("20261120", "000050000", "0"), h4("00000002"), h5(),
                h1("20261115", "000012345", "0"), h4("00000003"), h5()));

        Files.copy(file, tempDir.resolve("PA0001.001"));
        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class, refused -> {
                    assertThat(refused.getPaymentDate()).isEqualTo("20261115");
                    assertThat(refused.getTotal()).isEqualTo("123.45");
                });
    }

    /**
     * Two H4 claims, the second with two H5 items: the importer counts each H4 as a record and
     * each H5 as a claim, so the header stores records "2" and claims "3".
     */
    private Path twoClaimsThreeItemsFile() throws Exception {
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(h1("20261115", "000012345", "0"),
                h4("00000001"), h5(),
                h4("00000002"), h5(), h5()));
        return file;
    }

    @Test
    void shouldRefuseTheFile_whenRecordsAndClaimsEachMatchTheirOwnField() throws Exception {
        stubStatefulRaDaos();
        RaHeader stored = storedHeader(1000, "PA0001.001", "20261115", "123.45");
        stored.setRecords("2");
        stored.setClaims("3");
        stubCurrentByPaymentDate(stored);
        Path file = twoClaimsThreeItemsFile();

        Files.copy(file, tempDir.resolve("PA0001.001"));
        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOf(RaAlreadyImportedException.class);
        assertThat(persistedHeaders).singleElement().satisfies(header -> {
            assertThat(header.getRecords()).isEqualTo("2");
            assertThat(header.getClaims()).isEqualTo("3");
        });
    }

    @Test
    void shouldImportNormally_whenTheStoredRecordsAndClaimsAreSwapped() throws Exception {
        stubStatefulRaDaos();
        RaHeader stored = storedHeader(1000, "PA0001.001", "20261115", "123.45");
        stored.setRecords("3");
        stored.setClaims("2");
        stubCurrentByPaymentDate(stored);
        Path file = twoClaimsThreeItemsFile();

        assertThat(service.importRAFile(file.toString())).isTrue();

        assertThat(persistedHeaders).hasSize(1);
        assertThat(persistedDetails).hasSize(3);
    }

    @Test
    void shouldRefuseTheFile_whenTheStoredTotalIsWrittenWithAThousandsSeparator() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate(storedHeader(1000, "PA0001.001", "20261115", "1,234.50"));
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(h1("20261115", "000123450", "0"), h4("00000001"), h5()));

        Files.copy(file, tempDir.resolve("PA0001.001"));
        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class,
                        refused -> assertThat(refused.getTotal()).isEqualTo("1234.50"));
    }

    @Test
    void shouldImportNormally_whenOnlyThePaymentDateMatches() throws Exception {
        stubStatefulRaDaos();
        stubCurrentByPaymentDate(storedHeader(1000, "PA0001.001", "20261115", "999.99"));
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(h1("20261115", "000012345", "0"), h4("00000001"), h5()));

        assertThat(service.importRAFile(file.toString())).isTrue();

        assertThat(persistedHeaders).hasSize(1);
        assertThat(persistedDetails).hasSize(1);
    }

    @Test
    void shouldImportNormally_whenAnOlderHeaderHasNoUsableSignature() throws Exception {
        stubStatefulRaDaos();
        // Headers OSCAR 19 left behind, each matching the file except in one field.
        RaHeader nullTotal = storedHeader(1001, "OLD1", "20261115", null);
        RaHeader unreadableTotal = storedHeader(1002, "OLD2", "20261115", "N/A");
        RaHeader nullPayable = storedHeader(1003, "OLD3", "20261115", "123.45");
        nullPayable.setPayable(null);
        RaHeader nullContentAndRecords = storedHeader(1004, "OLD4", "20261115", "123.45");
        nullContentAndRecords.setContent(null);
        nullContentAndRecords.setRecords(null);
        RaHeader otherRecords = storedHeader(1005, "OLD5", "20261115", "123.45");
        otherRecords.setRecords("2");
        RaHeader nullClaims = storedHeader(1006, "OLD6", "20261115", "123.45");
        nullClaims.setClaims(null);
        RaHeader otherClaims = storedHeader(1007, "OLD7", "20261115", "123.45");
        otherClaims.setClaims("2");
        RaHeader otherPayee = storedHeader(1008, "OLD8", "20261115", "123.45");
        otherPayee.setPayable("OTHER PAYEE");
        stubCurrentByPaymentDate(nullTotal, unreadableTotal, nullPayable, nullContentAndRecords,
                otherRecords, nullClaims, otherClaims, otherPayee);
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(h1("20261115", "000012345", "0"), h4("00000001"), h5()));

        assertThat(service.importRAFile(file.toString())).isTrue();

        assertThat(persistedHeaders).hasSize(1);
        assertThat(persistedDetails).hasSize(1);
    }

    @Test
    void shouldNotCompareTheFile_whenItWasAlreadyImportedUnderItsOwnName() throws Exception {
        // A re-import of a file whose header holds details writes nothing, so it is not a copy.
        RaHeader own = storedHeader(7, "PA0001.001", "20261115", "123.45");
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of(own));
        when(raDetailDao.findByRaHeaderNo(7)).thenReturn(List.of(new RaDetail()));
        stubCurrentByPaymentDate(storedHeader(1000, "PA0001.002", "20261115", "123.45"));
        Path file = tempDir.resolve("PA0001.001");
        Files.write(file, List.of(h1("20261115", "000012345", "0"), h4("00000001"), h5()));

        assertThat(service.importRAFile(file.toString())).isTrue();

        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        verify(raDetailDao, never()).persist(any(RaDetail.class));
    }

    @Test
    void shouldStoreTheLatestTotalAndRunningCounts_whenAPaymentDateRepeatsWithoutAMatch() throws Exception {
        stubStatefulRaDaos();
        // Signature on 20261115 is 1 record/1 claim after the first group and 2/2 after the
        // third: a stored header holding the first group's counts must not match.
        stubCurrentByPaymentDate(storedHeader(1000, "PA0001.001", "20261115", "123.45"));
        Path file = tempDir.resolve("PA0001.001-2");
        Files.write(file, List.of(
                h1("20261115", "000012345", "0"), h4("00000001"), h5(),
                h1("20261120", "000050000", "0"), h4("00000002"), h5(),
                h1("20261115", "000012345", "0"), h4("00000003"), h5()));

        assertThat(service.importRAFile(file.toString())).isTrue();

        assertThat(persistedHeaders).extracting(RaHeader::getPaymentDate, RaHeader::getRecords)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("20261115", "2"),
                        org.assertj.core.groups.Tuple.tuple("20261120", "1"));
    }

    @Test
    void shouldStoreLeadingNegativeRaAmounts_whenImportFileUsesSeparateSignFields() throws Exception {
        List<RaHeader> persistedHeaders = new ArrayList<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            RaHeader header = invocation.getArgument(0);
            ReflectionTestUtils.setField(header, "id", 99);
            persistedHeaders.add(header);
            return null;
        }).when(raHeaderDao).persist(any(RaHeader.class));
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of());
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenAnswer(invocation -> persistedHeaders);

        Path file = tempDir.resolve("negative-ra.ra");
        Files.write(file, List.of(
                h1("20260401", "000001234", "-"),
                h6("-", "-", "-", "-"),
                h7("20", "C", "00123450", "-", "negative transaction")));

        service.importRAFile(file.toString());

        ArgumentCaptor<RaHeader> mergeCaptor = ArgumentCaptor.forClass(RaHeader.class);
        verify(raHeaderDao).merge(mergeCaptor.capture());
        RaHeader header = mergeCaptor.getValue();
        assertThat(header.getTotalAmount()).isEqualTo("-12.34");
        assertThat(header.getContent())
                .contains("<xml_cheque>-12.34</xml_cheque>")
                .contains("<td>-0000001.11</td>")
                .contains("<td width='13%'>-001234.50</td>");
    }

    @Test
    void shouldEscapeRaTransactionMessage_whenImportingDescriptionFile() throws Exception {
        List<RaHeader> persistedHeaders = new ArrayList<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            RaHeader header = invocation.getArgument(0);
            ReflectionTestUtils.setField(header, "id", 99);
            persistedHeaders.add(header);
            return null;
        }).when(raHeaderDao).persist(any(RaHeader.class));
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of());
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenAnswer(invocation -> persistedHeaders);

        Path file = tempDir.resolve("escaped-ra.ra");
        Files.write(file, List.of(
                h1("20260401", "000001234", "+"),
                h7("20", "C", "00123450", "+", "<script>alert(1)</script>")));

        service.importRAFile(file.toString());

        ArgumentCaptor<RaHeader> mergeCaptor = ArgumentCaptor.forClass(RaHeader.class);
        verify(raHeaderDao).merge(mergeCaptor.capture());
        assertThat(mergeCaptor.getValue().getContent())
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>alert(1)</script>");
    }

    @Test
    void shouldRejectPathOutsideDocumentDir_whenImportRaFileCalledDirectly() throws Exception {
        Path outside = Files.createTempFile("outside-ra", ".txt");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.importRAFile(outside.toString()))
                .isInstanceOf(SecurityException.class);

        verify(raHeaderDao, never()).persist(any(RaHeader.class));
        verify(raDetailDao, never()).persist(any(RaDetail.class));
    }

    @Test
    void shouldRejectImport_whenDocumentDirMissing() {
        CarlosProperties.getInstance().remove("DOCUMENT_DIR");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.importRAFile(tempDir.resolve("missing.ra").toString()))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("DOCUMENT_DIR");
    }

    // ---- getRASummary: pin the silent-swallow contract -----------------

    @Test
    void shouldMatchPatientHealthNumber_whenStoredRemittanceIncludesItsVersion() {
        BillingONCHeader1 claim = new BillingONCHeader1();
        claim.setHin("1234567890");
        claim.setDemographicName("FAKE PATIENT");
        claim.setVisitType("00");
        claim.setBillingDate(new java.util.Date());
        Demographic patient = new Demographic();
        patient.setProviderNo("999998");
        when(cheader1Dao.findBillingsAndDemographicsById(1))
                .thenReturn(Collections.singletonList(new Object[]{claim, patient}));
        for (String storedHin : List.of("1234567890  ", "1234567890  ZZ")) {
            RaDetail row = new RaDetail();
            row.setBillingNo(1);
            row.setHin(storedHin);
            row.setServiceCode("A001A");
            row.setServiceDate("20260101");
            row.setServiceCount("01");
            row.setErrorCode("");
            row.setAmountClaim("35.00");
            row.setAmountPay("35.00");
            row.setClaimNo("CLAIM1");
            when(raDetailDao.findByRaHeaderNoAndProviderOhipNo(99, "012345"))
                    .thenReturn(List.of(row));
            List<Properties> summary = service.getRASummary("99", "012345");
            assertThat(summary).hasSize(1);
            assertThat(summary.get(0).getProperty("demo_hin")).isEqualTo("1234567890");
            assertThat(summary.get(0).getProperty("demo_name")).isEqualTo("FAKE PATIENT");
        }
    }

    @Test
    void shouldAppendLoadFailureMarker_whenGetRASummaryHitsDaoError() {
        // Round-6 P1-8 contract change: when the outer catch fires, the
        // service appends a marker Properties row with LOAD_FAILURE_MARKER=true
        // so the downstream consumer (BillingRaReportService.getRASummary)
        // can detect the partial load and bump xml_partial_count, which
        // ultimately blocks OnRaSummaryTotalsService.mergeTotals from
        // overwriting RaHeader.content with the partial total.
        when(raDetailDao.findByRaHeaderNoAndProviderOhipNo(anyInt(), org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new RuntimeException("simulated DAO failure"));

        List<Properties> result = service.getRASummary("99", "012345");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getProperty(BillingOnRaService.LOAD_FAILURE_MARKER))
                .isEqualTo("true");
    }

    @Test
    void shouldReturnEmptyList_whenGetRASummaryHasNoDetails() {
        when(raDetailDao.findByRaHeaderNoAndProviderOhipNo(99, "012345"))
                .thenReturn(Collections.emptyList());

        List<Properties> result = service.getRASummary("99", "012345");

        assertThat(result).isEmpty();
    }

    @Test
    void shouldPropagateSecurityException_whenGetRASummaryRejectsAccess() {
        when(raDetailDao.findByRaHeaderNoAndProviderOhipNo(anyInt(), org.mockito.ArgumentMatchers.anyString()))
                .thenThrow(new SecurityException("access denied"));

        assertThatThrownBy(() -> service.getRASummary("99", "012345"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("access denied");
    }

    // ---- getRAErrorReport: same partial-load contract as getRASummary --

    @Test
    void shouldAttributeEachErrorIndependently_whenImportedDetailsShareAnAccount() throws Exception {
        stubStatefulRaDaos();
        Path file = tempDir.resolve("errors.ra");
        String matching = h4("00000001").replace("123456789012", "1234567890  ");
        String conflicting = matching.replace("1234567890", "9234567890");
        String wrongDate = h5().replace("20260401", "20260402");
        Files.write(file, List.of(h1("20260401", "000004000", "0"),
                matching, wrongDate, h5(), conflicting, h5(), h5()));
        service.importRAFile(file.toString());

        BillingONCHeader1 claim = errorReportClaim("1234567890");
        claim.setVer("ZZ");
        assertThat(errorReport(claim, persistedDetails))
                .extracting(row -> row.getProperty("demoLast"))
                .containsExactly("", "FAKE PATIENT", "", "");
        assertThat(errorReport(claim, persistedDetails.reversed()))
                .extracting(row -> row.getProperty("demoLast"))
                .containsExactly("", "", "FAKE PATIENT", "");
    }

    @ParameterizedTest
    @CsvSource({
            "HCP, ' 1234567890 ', '1234567890  ', FAKE PATIENT",
            "HCP, 1234567890, '  1234567890AB', FAKE PATIENT",
            "HCP, 1234567890, 123456789, ''",
            "HCP, 1234567890, , ''",
            "HCP, , 1234567890, ''",
            "HCP, '', '', ''",
            "HCP, '   ', '            ZZ', ''",
            "RMB, AB1234567890, 'AB1234567890  ', FAKE PATIENT",
            "RMB, AB1234567890, 'AB1234567891  ', ''",
            "RMB, AB1234567890, AB12345678, ''"
    })
    void shouldRequireTheFullNonblankHealthNumber_whenDisplayingAnError(
            String program, String invoiceHin, String storedHin, String expectedName) {
        BillingONCHeader1 claim = errorReportClaim(invoiceHin);
        claim.setPayProgram(program);
        claim.setProvince("RMB".equals(program) ? "BC" : "ON");
        RaDetail row = errorDetail(storedHin);
        row.setBillType(program);

        assertThat(errorReport(claim, List.of(row))).singleElement().satisfies(error -> {
            assertThat(error.getProperty("demoLast")).isEqualTo(expectedName);
            assertThat(error.getProperty("explain")).isEqualTo("A3");
            assertThat(error.getProperty("servicedate")).isEqualTo("2026-04-01");
        });
    }

    @ParameterizedTest
    @CsvSource({
            "HCP, ON, RMB, ''",
            "RMB, BC, HCP, ''",
            "RMB, BC, WCB, ''",
            "HCP, ON, ' rmb ', ''",
            "HCP, BC, RMB, FAKE PATIENT",
            "HCP, ' on ', HCP, FAKE PATIENT",
            "HCP, , HCP, FAKE PATIENT",
            "HCP, ON, , FAKE PATIENT"
    })
    void shouldRespectReciprocalBilling_whenTheSameNumberCouldBelongToDifferentJurisdictions(
            String program, String province, String raProgram, String expectedName) {
        BillingONCHeader1 claim = errorReportClaim("1234567890");
        claim.setPayProgram(program);
        claim.setProvince(province);
        RaDetail row = errorDetail("1234567890");
        row.setBillType(raProgram);

        assertThat(errorReport(claim, List.of(row))).extracting(p -> p.getProperty("demoLast"))
                .containsExactly(expectedName);
    }

    @Test
    void shouldKeepErrorsAnonymous_whenServiceDatesAreMissing() {
        RaDetail row = errorDetail("1234567890");
        row.setServiceDate(null);
        BillingONCHeader1 claim = new BillingONCHeader1();
        claim.setHin("1234567890");
        claim.setDemographicName("FAKE PATIENT");

        assertThat(errorReport(claim, List.of(row))).singleElement().satisfies(error -> {
            assertThat(error.getProperty("demoLast")).isEmpty();
            assertThat(error.getProperty("explain")).isEqualTo("A3");
        });
    }

    @Test
    void shouldKeepErrorsVisibleWithoutAName_whenInvoiceOrNameIsMissing() {
        RaDetail row = errorDetail("1234567890");
        BillingONCHeader1 claim = errorReportClaim("1234567890");
        claim.setDemographicName(null);
        assertThat(errorReport(null, List.of(row))).extracting(p -> p.getProperty("demoLast")).containsExactly("");
        assertThat(errorReport(claim, List.of(row))).extracting(p -> p.getProperty("demoLast")).containsExactly("");
    }

    private List<Properties> errorReport(BillingONCHeader1 claim, List<RaDetail> details) {
        Integer billingNo = 1;
        when(cheader1Dao.find(billingNo)).thenReturn(claim);
        when(raDetailDao.findDistinctIdOhipWithError(1, "123456", List.of("I2"))).thenReturn(List.of(billingNo));
        when(raDetailDao.findByHeaderAndBillingNos(1, billingNo)).thenReturn(details);
        return service.getRAErrorReport("1", "123456", new String[]{"I2"});
    }

    private static BillingONCHeader1 errorReportClaim(String hin) {
        BillingONCHeader1 claim = new BillingONCHeader1();
        claim.setBillingDate(java.sql.Date.valueOf("2026-04-01"));
        claim.setHin(hin);
        claim.setDemographicName("FAKE PATIENT");
        return claim;
    }

    private static RaDetail errorDetail(String hin) {
        RaDetail row = new RaDetail();
        row.setBillingNo(1);
        row.setHin(hin);
        row.setServiceDate("20260401");
        row.setServiceCode("A001A");
        row.setServiceCount("01");
        row.setErrorCode("A3");
        row.setAmountClaim("10.00");
        row.setAmountPay("0.00");
        return row;
    }

    @Test
    void shouldAppendLoadFailureMarker_whenGetRAErrorReportHitsDaoError() {
        // Mirror of the getRASummary marker test. The consumer
        // OnRaErrorViewModelAssembler skips this row and raises a partial
        // flag on the viewmodel so the JSP renders an "incomplete" banner.
        when(raDetailDao.findDistinctIdOhipWithError(anyInt(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<List<String>>any()))
                .thenThrow(new RuntimeException("simulated DAO failure"));

        List<Properties> result = service.getRAErrorReport("99", "012345", new String[0]);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getProperty(BillingOnRaService.LOAD_FAILURE_MARKER))
                .isEqualTo("true");
    }

    @Test
    void shouldPropagateSecurityException_whenGetRAErrorReportRejectsAccess() {
        when(raDetailDao.findDistinctIdOhipWithError(anyInt(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<List<String>>any()))
                .thenThrow(new SecurityException("access denied"));

        assertThatThrownBy(() -> service.getRAErrorReport("99", "012345", new String[0]))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("access denied");
    }

    private static String h1(String paymentDate, String total, String status) {
        char[] line = fixedLine();
        line[0] = 'H';
        line[2] = '1';
        put(line, 21, paymentDate);
        put(line, 29, "PAYABLE");
        put(line, 59, total);
        put(line, 68, status);
        return new String(line);
    }

    private static String h4(String account) {
        char[] line = fixedLine();
        line[0] = 'H';
        line[2] = '4';
        put(line, 3, "CLAIM000001");
        put(line, 15, "123456");
        put(line, 23, account);
        put(line, 52, "123456789012");
        put(line, 64, "AB");
        put(line, 66, "HCP");
        return new String(line);
    }

    private static String h5() {
        char[] line = fixedLine();
        line[0] = 'H';
        line[2] = '5';
        put(line, 3, "CLAIM000001");
        put(line, 15, "20260401");
        put(line, 23, "01");
        put(line, 25, "A001A");
        put(line, 31, "001000");
        put(line, 37, "001000");
        put(line, 43, "+");
        put(line, 44, "00");
        return new String(line);
    }

    private static String h6(String claimsSign, String advanceSign,
                             String reductionSign, String deductionSign) {
        char[] line = fixedLine();
        line[0] = 'H';
        line[2] = '6';
        put(line, 3, "000000111" + claimsSign);
        put(line, 13, "000000222" + advanceSign);
        put(line, 23, "000000333" + reductionSign);
        put(line, 33, "000000444" + deductionSign);
        return new String(line);
    }

    private static String h7(String transactionCode, String chequeIndicator,
                             String amount, String sign, String message) {
        char[] line = fixedLine();
        line[0] = 'H';
        line[2] = '7';
        put(line, 3, transactionCode);
        put(line, 5, chequeIndicator);
        put(line, 6, "20260401");
        put(line, 14, amount);
        put(line, 22, sign);
        put(line, 23, message);
        return new String(line);
    }

    private static char[] fixedLine() {
        char[] line = new char[80];
        Arrays.fill(line, ' ');
        return line;
    }

    private static void put(char[] line, int start, String value) {
        for (int i = 0; i < value.length(); i++) {
            line[start + i] = value.charAt(i);
        }
    }

    @Test
    void shouldImportDetails_whenFileEndsWithBlankLineAndSubmittedAmountIsCents() throws Exception {
        List<RaHeader> persistedHeaders = new ArrayList<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            RaHeader header = invocation.getArgument(0);
            ReflectionTestUtils.setField(header, "id", 5);
            persistedHeaders.add(header);
            return null;
        }).when(raHeaderDao).persist(any(RaHeader.class));
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of());
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenAnswer(invocation -> persistedHeaders);
        char[] line = fixedLine();
        line[0] = 'H';
        line[2] = '5';
        put(line, 3, "CLAIM000001");
        put(line, 15, "20260401");
        put(line, 23, "01");
        put(line, 25, "A001A");
        put(line, 31, "000050");
        put(line, 37, "000050");
        String fiftyCents = new String(line);

        Path file = tempDir.resolve("blank-tail.ra");
        Files.write(file, List.of(h1("20260401", "000000050", "+"), h4("00000001"), fiftyCents, ""));

        service.importRAFile(file.toString());

        ArgumentCaptor<RaDetail> captor = ArgumentCaptor.forClass(RaDetail.class);
        verify(raDetailDao).persist(captor.capture());
        assertThat(captor.getValue().getAmountClaim()).isEqualTo("0.50");
    }

    @Test
    void shouldAbortImport_whenFileContainsTruncatedRecord() throws Exception {
        // A non-blank line too short to identify is a corrupt file: the import must
        // fail (and roll back), not skip the line and report a partial success.
        List<RaHeader> persistedHeaders = new ArrayList<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            RaHeader header = invocation.getArgument(0);
            ReflectionTestUtils.setField(header, "id", 7);
            persistedHeaders.add(header);
            return null;
        }).when(raHeaderDao).persist(any(RaHeader.class));
        when(raHeaderDao.findCurrentByFilenamePaymentDate(any(), any())).thenReturn(List.of());
        when(raHeaderDao.findByFilenamePaymentDate(any(), any())).thenAnswer(invocation -> persistedHeaders);
        Path file = tempDir.resolve("truncated.ra");
        Files.write(file, List.of(h1("20260401", "000000050", "+"), "H0", h4("00000001")));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException.class)
                .hasMessageContaining("too short");
        // The header row is persisted before the corrupt line is reached (rollback is
        // the transaction's job, not exercised here); no detail row may be written.
        verify(raDetailDao, never()).persist(any(RaDetail.class));
    }
}
