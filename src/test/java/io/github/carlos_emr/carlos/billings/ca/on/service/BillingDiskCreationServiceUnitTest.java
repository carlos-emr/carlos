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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingDiskNameDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Behavioral tests for {@link BillingDiskCreationService}. Focuses on the
 * delegation pattern (the service is mostly a facade over
 * {@link BillingOnLookupService} and {@link BillingOnDiskLoader}) and on
 * {@code createBatchHeader} — the disk-creation write path that emits the
 * {@code billing_batch_header} row.
 *
 * <p><b>Known gap (out of scope for this commit):</b> a byte-level golden
 * test for the OHIP fixed-width record format that
 * {@link BillingOnClaimPersister} eventually emits. The method-level
 * coverage here exercises the field assembly; format drift would surface
 * via Playwright/runbook coverage of the disk-creation flow rather than a
 * unit test.</p>
 */
@DisplayName("BillingDiskCreationService")
@Tag("unit")
@Tag("billing")
class BillingDiskCreationServiceUnitTest {

    private BillingOnClaimPersister claimPersister;
    private BillingOnDiskLoader diskLoader;
    private BillingOnLookupService lookupService;
    private BillingDiskCreationService service;

    @BeforeEach
    void setUp() {
        claimPersister = mock(BillingOnClaimPersister.class);
        diskLoader = mock(BillingOnDiskLoader.class);
        lookupService = mock(BillingOnLookupService.class);
        // Default lookup data for tests that do not exercise refreshed OHIP
        // mappings.
        Properties props = new Properties();
        props.setProperty("999998", "012345");
        when(lookupService.getPropProviderOHIP()).thenReturn(props);
        service = newService();
    }

    private BillingDiskCreationService newService() {
        // Reflection here is necessary because the constructor is package-
        // private and not on the public surface even within the package due
        // to a shared inheritance/visibility quirk in the test layout.
        try {
            java.lang.reflect.Constructor<BillingDiskCreationService> ctor =
                    BillingDiskCreationService.class.getDeclaredConstructor(
                            BillingOnClaimPersister.class,
                            BillingOnDiskLoader.class,
                            BillingOnLookupService.class);
            ctor.setAccessible(true);
            return ctor.newInstance(claimPersister, diskLoader, lookupService);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    // ---- delegation methods --------------------------------------------

    @Test
    void shouldDelegateGetCurSoloProvider_toLookupService() {
        List<BillingProviderDto> stubbed = List.of(new BillingProviderDto(), new BillingProviderDto());
        when(lookupService.getCurSoloProvider()).thenReturn(stubbed);

        assertThat(service.getCurSoloProvider()).isEqualTo(stubbed);
        verify(lookupService).getCurSoloProvider();
    }

    @Test
    void shouldDelegateGetCurGrpProvider_toLookupService() {
        List<BillingProviderDto> stubbed = List.of(new BillingProviderDto());
        when(lookupService.getCurGrpProvider()).thenReturn(stubbed);

        assertThat(service.getCurGrpProvider()).isEqualTo(stubbed);
        verify(lookupService).getCurGrpProvider();
    }

    @Test
    void shouldDelegateGetProvider_toLookupService() {
        List<BillingProviderDto> stubbed = List.of(new BillingProviderDto());
        when(lookupService.getProvider("disk-77")).thenReturn(stubbed);

        assertThat(service.getProvider("disk-77")).isEqualTo(stubbed);
        verify(lookupService).getProvider("disk-77");
    }

    @Test
    void shouldDelegateGetProviderObj_toLookupService() {
        BillingProviderDto stubbed = new BillingProviderDto();
        when(lookupService.getProviderObj("999998")).thenReturn(stubbed);

        assertThat(service.getProviderObj("999998")).isSameAs(stubbed);
        verify(lookupService).getProviderObj("999998");
    }

    @Test
    void shouldDelegateGetOhipfilename_toDiskLoader() {
        when(diskLoader.getOhipfilename(42)).thenReturn("HD012345.001");

        assertThat(service.getOhipfilename(42)).isEqualTo("HD012345.001");
    }

    @Test
    void shouldDelegateGetHtmlfilename_toDiskLoader() {
        when(diskLoader.getHtmlfilename(42, "999998")).thenReturn("HD999998_012345.html");

        assertThat(service.getHtmlfilename(42, "999998")).isEqualTo("HD999998_012345.html");
    }

    @Test
    void shouldRefreshGetPropProviderOHIP_onEachCall() {
        // The ctor caches one snapshot but the public getter delegates fresh
        // each call — confirm the two paths.
        Properties fresh = new Properties();
        fresh.setProperty("888888", "088888");
        when(lookupService.getPropProviderOHIP()).thenReturn(fresh);

        Properties got = service.getPropProviderOHIP();

        assertThat(got.getProperty("888888")).isEqualTo("088888");
    }

    @Test
    void shouldResolveSoloDiskProviderOhip_fromLiveLookupSnapshot() {
        Properties startup = new Properties();
        startup.setProperty("999998", "012345");
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(startup);
        service = newService();
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        when(claimPersister.addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class)))
                .thenReturn(33);

        int diskId = service.createNewSoloDiskName("999998", "creator");

        assertThat(diskId).isEqualTo(33);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister).addBillingDiskName(captor.capture());
        assertThat(captor.getValue().getFilenames())
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.DiskFilenameRow::providerOhipNo)
                .containsExactly("054321");
        assertThat(captor.getValue().getOhipfilename()).contains("054321");
    }

    @Test
    void shouldRetrySoloDiskName_whenGeneratedFilenameCollides() {
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestSoloMonthCodeBatchNum("054321"))
                .thenReturn(null, new String[]{monthCode, "1"});
        when(claimPersister.addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                        "billing_on_diskname_ohipfilename_uq"))
                .thenReturn(44);

        int diskId = service.createNewSoloDiskName("999998", "creator");

        assertThat(diskId).isEqualTo(44);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister, org.mockito.Mockito.times(2)).addBillingDiskName(captor.capture());
        assertThat(captor.getAllValues()).extracting(BillingDiskNameDto::getBatchcount)
                .containsExactly("1", "2");
    }

    @Test
    void shouldThrowValidation_whenSoloDiskNameCollisionsExhaustRetries() {
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestSoloMonthCodeBatchNum("054321"))
                .thenReturn(null, new String[]{monthCode, "1"}, new String[]{monthCode, "2"});
        when(claimPersister.addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                        "billing_on_diskname_ohipfilename_uq"));

        assertThatThrownBy(() -> service.createNewSoloDiskName("999998", "creator"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Unable to allocate unique solo billing disk name");
    }

    @Test
    void shouldRetryGroupDiskName_whenGeneratedFilenameCollides() {
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestGrpMonthCodeBatchNum("1234"))
                .thenReturn(null, new String[]{monthCode, "1"});
        when(claimPersister.addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                        "billing_on_filename_htmlfilename_uq"))
                .thenReturn(45);

        int diskId = service.createNewGrpDiskName(
                List.of("999998"),
                List.of("054321"),
                "1234",
                "creator");

        assertThat(diskId).isEqualTo(45);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister, org.mockito.Mockito.times(2)).addBillingDiskName(captor.capture());
        assertThat(captor.getAllValues()).extracting(BillingDiskNameDto::getBatchcount)
                .containsExactly("1", "2");
    }

    @Test
    void shouldSkipSequenceNumbersHeldByEarlierYears_whenAllocatingFirstSoloDiskOfMonth() {
        // MOH claim file names recur every year (H + month letter + number + .NNN,
        // restarting at .001 each month) but billing_on_diskname.ohipfilename is
        // unique. With last year's .001 and .002 for this month letter on record and
        // last month's disk the latest, the first disk of this month proposed .001,
        // collided on every retry and stopped generation; the simulation, which
        // allocates no disk, kept working.
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestSoloMonthCodeBatchNum("054321"))
                .thenReturn(new String[]{previousMonthCode(), "4"});
        java.util.Set<String> onRecord = java.util.Set.of(
                "H" + monthCode + "054321.001", "H" + monthCode + "054321.002");
        stubUniqueOhipFilenames(onRecord, 51);

        int diskId = service.createNewSoloDiskName("999998", "creator");

        assertThat(diskId).isEqualTo(51);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister).addBillingDiskName(captor.capture());
        BillingDiskNameDto disk = captor.getValue();
        assertThat(disk.getBatchcount()).isEqualTo("3");
        assertThat(disk.getOhipfilename()).isEqualTo("H" + monthCode + "054321.003");
        assertThat(disk.getFilenames())
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.DiskFilenameRow::htmlFilename)
                .containsExactly("H" + monthCode + "054321_003.html");
    }

    @Test
    void shouldSkipSequenceNumbersHeldByEarlierYears_whenAllocatingFirstGroupDiskOfMonth() {
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestGrpMonthCodeBatchNum("1234"))
                .thenReturn(new String[]{previousMonthCode(), "2"});
        stubUniqueOhipFilenames(java.util.Set.of("H" + monthCode + "1234.001"), 52);

        int diskId = service.createNewGrpDiskName(
                List.of("999998"), List.of("054321"), "1234", "creator");

        assertThat(diskId).isEqualTo(52);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister).addBillingDiskName(captor.capture());
        BillingDiskNameDto disk = captor.getValue();
        assertThat(disk.getBatchcount()).isEqualTo("2");
        assertThat(disk.getOhipfilename()).isEqualTo("H" + monthCode + "1234.002");
        assertThat(disk.getFilenames())
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.DiskFilenameRow::htmlFilename)
                .containsExactly("H" + monthCode + "1234_054321_002.html");
    }

    @Test
    void shouldSkipSequenceNumber_whenOnlyItsHtmlCompanionNameIsTaken() {
        // billing_on_filename.htmlfilename is unique as well. A number whose claim
        // file name is free but whose HTML name is taken was proposed again on every
        // retry and stopped generation; the companion name now counts as in use.
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestSoloMonthCodeBatchNum("054321"))
                .thenReturn(new String[]{previousMonthCode(), "4"});
        stubUniqueFilenames(java.util.Set.of(), java.util.Set.of("H" + monthCode + "054321_001.html"), 54);

        int diskId = service.createNewSoloDiskName("999998", "creator");

        assertThat(diskId).isEqualTo(54);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister).addBillingDiskName(captor.capture());
        assertThat(captor.getValue().getOhipfilename()).isEqualTo("H" + monthCode + "054321.002");
        assertThat(captor.getValue().getFilenames())
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.DiskFilenameRow::htmlFilename)
                .containsExactly("H" + monthCode + "054321_002.html");
    }

    @Test
    void shouldSkipSequenceNumber_whenAnyGroupMembersHtmlNameIsTaken() {
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestGrpMonthCodeBatchNum("1234"))
                .thenReturn(new String[]{previousMonthCode(), "2"});
        stubUniqueFilenames(java.util.Set.of(), java.util.Set.of("H" + monthCode + "1234_054322_001.html"), 55);

        int diskId = service.createNewGrpDiskName(
                List.of("999998", "999997"), List.of("054321", "054322"), "1234", "creator");

        assertThat(diskId).isEqualTo(55);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister).addBillingDiskName(captor.capture());
        assertThat(captor.getValue().getOhipfilename()).isEqualTo("H" + monthCode + "1234.002");
        assertThat(captor.getValue().getFilenames())
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.DiskFilenameRow::htmlFilename)
                .containsExactly("H" + monthCode + "1234_054321_002.html", "H" + monthCode + "1234_054322_002.html");
    }

    @Test
    void shouldKeepMonthlySequence_whenNoEarlierDiskHoldsTheName() {
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestSoloMonthCodeBatchNum("054321")).thenReturn(null);
        stubUniqueOhipFilenames(java.util.Set.of(), 53);

        service.createNewSoloDiskName("999998", "creator");

        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister).addBillingDiskName(captor.capture());
        assertThat(captor.getValue().getOhipfilename()).isEqualTo("H" + monthCode + "054321.001");
        verify(diskLoader).isOhipFilenameInUse("H" + monthCode + "054321.001");
    }

    @Test
    void shouldNameTheExhaustedFileName_whenEveryMonthlySequenceNumberIsTaken() {
        // A skipped number never comes back, so a month letter's 999 numbers are shared by
        // every year of its history. Running out stopped generation with the internal
        // "fixed-width value [1000] does not fit width=3".
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestSoloMonthCodeBatchNum("054321"))
                .thenReturn(new String[]{previousMonthCode(), "4"});
        when(diskLoader.isOhipFilenameInUse(org.mockito.ArgumentMatchers.anyString())).thenReturn(true);

        assertThatThrownBy(() -> service.createNewSoloDiskName("999998", "creator"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessage("All 999 OHIP claim file names H" + monthCode + "054321.001 to .999 are already on"
                        + " record, so no new claim file can be named in this month.");
        verify(claimPersister, org.mockito.Mockito.never())
                .addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class));
    }

    /** Emulates billing_on_diskname_ohipfilename_uq for the given names already on record. */
    private void stubUniqueOhipFilenames(java.util.Set<String> onRecord, int newDiskId) {
        stubUniqueFilenames(onRecord, java.util.Set.of(), newDiskId);
    }

    /**
     * Emulates both unique indexes a new disk must pass: the claim file name
     * (billing_on_diskname_ohipfilename_uq) and every HTML companion name
     * (billing_on_filename_htmlfilename_uq).
     */
    private void stubUniqueFilenames(java.util.Set<String> ohipOnRecord, java.util.Set<String> htmlOnRecord,
                                     int newDiskId) {
        when(diskLoader.isOhipFilenameInUse(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(invocation -> ohipOnRecord.contains(invocation.<String>getArgument(0)));
        when(diskLoader.isHtmlFilenameInUse(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(invocation -> htmlOnRecord.contains(invocation.<String>getArgument(0)));
        when(claimPersister.addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class)))
                .thenAnswer(invocation -> {
                    BillingDiskNameDto disk = invocation.getArgument(0);
                    if (ohipOnRecord.contains(disk.getOhipfilename())) {
                        throw new org.springframework.dao.DataIntegrityViolationException(
                                "billing_on_diskname_ohipfilename_uq");
                    }
                    if (disk.getFilenames().stream().anyMatch(row -> htmlOnRecord.contains(row.htmlFilename()))) {
                        throw new org.springframework.dao.DataIntegrityViolationException(
                                "billing_on_filename_htmlfilename_uq");
                    }
                    return newDiskId;
                });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"123, 0123", "12a4, 12A4", "' 1234 ', 1234"})
    void shouldNormalizeGroupNumber_forFilenameBatchCounterAndStoredGroup(String groupNo, String normalized) {
        // Issue #4277: the legacy fallback stored "" and named the file H<month>.001
        // while looking the batch counter up by the raw value, so every disk of a
        // malformed group was batch 1 and the second one collided on the unique
        // filename. One normalized key must drive all three.
        String monthCode = currentMonthCode();
        when(diskLoader.getLatestGrpMonthCodeBatchNum(normalized))
                .thenReturn(new String[]{monthCode, "1"});
        when(claimPersister.addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class)))
                .thenReturn(46);

        int diskId = service.createNewGrpDiskName(
                List.of("999998"), List.of("054321"), groupNo, "creator");

        assertThat(diskId).isEqualTo(46);
        ArgumentCaptor<BillingDiskNameDto> captor = ArgumentCaptor.forClass(BillingDiskNameDto.class);
        verify(claimPersister).addBillingDiskName(captor.capture());
        BillingDiskNameDto disk = captor.getValue();
        assertThat(disk.getGroupno()).isEqualTo(normalized);
        assertThat(disk.getBatchcount()).isEqualTo("2");
        assertThat(disk.getOhipfilename()).isEqualTo("H" + monthCode + normalized + ".002");
        assertThat(disk.getFilenames())
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.DiskFilenameRow::htmlFilename)
                .containsExactly("H" + monthCode + normalized + "_054321_002.html");
        verify(diskLoader, org.mockito.Mockito.never()).getLatestGrpMonthCodeBatchNum(groupNo.equals(normalized) ? "-" : groupNo);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0000", "000", "12345", "12A", "１２３４", "12-34"})
    void shouldRejectGroup_whenItCannotBeNormalizedToAnOhipGroupNumber(String groupNo) {
        assertThatThrownBy(() -> service.createNewGrpDiskName(
                List.of("999998"), List.of("054321"), groupNo, "creator"))
                .isInstanceOf(io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException.class)
                .hasMessageContaining("group")
                .extracting(e -> ((io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException) e)
                        .getProviderNumbers())
                .isEqualTo(List.of("999998"));

        org.mockito.Mockito.verifyNoInteractions(claimPersister, diskLoader);
    }

    @Test
    void shouldWriteNormalizedGroup_intoBatchHeader() {
        BillingProviderDto provider = new BillingProviderDto();
        provider.setProviderNo("999998");
        provider.setOhipNo("054321");
        provider.setSpecialtyCode("00");
        provider.setBillingGroupNo("123");
        when(claimPersister.addOneBatchHeaderRecord(org.mockito.ArgumentMatchers.any(BillingBatchHeaderDto.class)))
                .thenReturn(7);

        service.createBatchHeader(provider, "12", "4", "1", "creator");

        ArgumentCaptor<BillingBatchHeaderDto> captor = ArgumentCaptor.forClass(BillingBatchHeaderDto.class);
        verify(claimPersister).addOneBatchHeaderRecord(captor.capture());
        assertThat(captor.getValue().getGroupNum()).isEqualTo("0123");
    }

    @Test
    void shouldPropagateRuntimeException_whenMessageOnlyLooksUnique() {
        Properties refreshed = new Properties();
        refreshed.setProperty("999998", "054321");
        when(lookupService.getPropProviderOHIP()).thenReturn(refreshed);
        when(diskLoader.getLatestSoloMonthCodeBatchNum("054321")).thenReturn(null);
        RuntimeException failure = new RuntimeException("unique network timeout");
        when(claimPersister.addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class)))
                .thenThrow(failure);

        assertThatThrownBy(() -> service.createNewSoloDiskName("999998", "creator"))
                .isSameAs(failure);

        verify(claimPersister).addBillingDiskName(org.mockito.ArgumentMatchers.any(BillingDiskNameDto.class));
    }

    @Test
    void shouldPrepareRegenerationWithoutWriting_untilFinalization() {
        var provider = new BillingProviderDto();
        provider.setBillingGroupNo("1234");
        provider.setOhipNo("012345");
        provider.setSpecialtyCode("00");
        var original = new BillingBatchHeaderDto();
        original.setId("42");
        original.setDiskId("12");
        original.setMohOffice("1");
        original.setBatchId("200302030001");
        original.setComment("prior audit");
        original.setGroupNum("5678");
        original.setBatchDate("2003-02-03");
        when(diskLoader.getBatchHeaderObj(provider, "12")).thenReturn(original);
        var prepared = service.prepareBatchHeader(provider, "12", "4", "2", "999998");
        org.mockito.Mockito.verifyNoInteractions(claimPersister);
        assertThat(original.getMohOffice()).isEqualTo("1");
        assertThat(original.getBatchId()).isEqualTo("200302030001");
        assertThat(prepared.replacement().getMohOffice()).isEqualTo("4");
        assertThat(prepared.replacement().getGroupNum()).isEqualTo("5678");
        assertThat(prepared.replacement().getBatchDate()).isEqualTo("2003-02-03");
        assertThat(prepared.replacement().getBatchId()).isEqualTo("200302030001");
        when(claimPersister.updateBatchHeaderRecord(prepared.replacement())).thenReturn(true);
        service.finalizeBatchHeader(prepared);
        verify(claimPersister).addRepoBatchHeader(original);
        verify(claimPersister).updateBatchHeaderRecord(prepared.replacement());
        assertThat(original.getComment()).isEqualTo("prior audit");
    }

    @Test
    void shouldRejectMissingBatch_beforePreparingRegeneration() {
        var provider = new BillingProviderDto();
        when(diskLoader.getBatchHeaderObj(provider, "12")).thenReturn(new BillingBatchHeaderDto());
        assertThatThrownBy(() -> service.prepareBatchHeader(provider, "12", "4", "1", "999998"))
                .isInstanceOf(BillingValidationException.class);
        org.mockito.Mockito.verifyNoInteractions(claimPersister);
    }

    @Test
    void shouldRejectFailedMetadataWrite_insteadOfReportingSuccess() {
        var dto = new BillingBatchHeaderDto();
        var prepared = new BillingDiskCreationService.PreparedBatchHeader(dto, dto);
        when(claimPersister.updateBatchHeaderRecord(dto)).thenReturn(false);
        assertThatThrownBy(() -> service.finalizeBatchHeader(prepared))
                .isInstanceOf(BillingValidationException.class);
    }

    // ---- createBatchHeader: assembles the BillingBatchHeaderDto ---------

    @Test
    void shouldAssembleBatchHeaderWithExpectedConstants_whenCreateBatchHeader() {
        BillingProviderDto providerData = new BillingProviderDto();
        providerData.setBillingGroupNo("GRP1");
        providerData.setOhipNo("012345");
        providerData.setSpecialtyCode("00");
        when(claimPersister.addOneBatchHeaderRecord(org.mockito.ArgumentMatchers.any(BillingBatchHeaderDto.class)))
                .thenReturn(99);

        int id = service.createBatchHeader(providerData, "42", "G", "1", "999998");

        assertThat(id).isEqualTo(99);

        ArgumentCaptor<BillingBatchHeaderDto> captor =
                ArgumentCaptor.forClass(BillingBatchHeaderDto.class);
        verify(claimPersister).addOneBatchHeaderRecord(captor.capture());
        BillingBatchHeaderDto persisted = captor.getValue();

        assertThat(persisted.getDisk_id()).isEqualTo("42");
        assertThat(persisted.getMoh_office()).isEqualTo("G");
        assertThat(persisted.getProvider_reg_num()).isEqualTo("012345");
        assertThat(persisted.getSpecialty()).isEqualTo("00");
        assertThat(persisted.getCreator()).isEqualTo("999998");
        // Constants from BillingOnConstants — these are the fixed-width
        // record markers OHIP requires; drift here breaks claim submission.
        assertThat(persisted.getTransc_id())
                .isEqualTo(BillingOnConstants.BATCHHEADER_TRANSACTIONIDENTIFIER);
        assertThat(persisted.getRec_id())
                .isEqualTo(BillingOnConstants.BATCHHEADER_REORDIDENTIFICATION);
        assertThat(persisted.getSpec_id())
                .isEqualTo(BillingOnConstants.BATCHHEADER_SPECID);
        assertThat(persisted.getAction())
                .isEqualTo(BillingOnConstants.BILLINGACTION_CREATE);
    }

    @Test
    void shouldRightJustifySeqNum_whenAssemblingBatchId() {
        // batchId = today + zero-padded(seqNum, 4)
        BillingProviderDto providerData = new BillingProviderDto();
        providerData.setBillingGroupNo("");
        providerData.setOhipNo("012345");
        providerData.setSpecialtyCode("00");
        when(claimPersister.addOneBatchHeaderRecord(org.mockito.ArgumentMatchers.any(BillingBatchHeaderDto.class)))
                .thenReturn(1);

        service.createBatchHeader(providerData, "42", "G", "7", "999998");

        ArgumentCaptor<BillingBatchHeaderDto> captor =
                ArgumentCaptor.forClass(BillingBatchHeaderDto.class);
        verify(claimPersister).addOneBatchHeaderRecord(captor.capture());
        // The batch id ends in zero-padded "0007".
        assertThat(captor.getValue().getBatch_id()).endsWith("0007");
        assertThat(captor.getValue().getBatch_id()).hasSize(12); // yyyyMMdd + 4
    }

    @Test
    void shouldThrowValidation_whenBatchSequenceDoesNotFitFixedWidthField() {
        BillingProviderDto providerData = new BillingProviderDto();
        providerData.setBillingGroupNo("");
        providerData.setOhipNo("012345");
        providerData.setSpecialtyCode("00");

        assertThatThrownBy(() -> service.createBatchHeader(providerData, "42", "G", "10000", "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("fixed-width")
                .hasMessageContaining("10000");
    }

    @Test
    void shouldThrowValidation_whenFixedWidthValueIsNull() throws Exception {
        java.lang.reflect.Method method = BillingDiskCreationService.class.getDeclaredMethod(
                "getDefaultRightJust", String.class, int.class, String.class);
        method.setAccessible(true);

        assertThatThrownBy(() -> method.invoke(service, "0", 4, null))
                .isInstanceOf(java.lang.reflect.InvocationTargetException.class)
                .hasCauseInstanceOf(BillingValidationException.class)
                .hasRootCauseMessage("BillingDiskCreationService: fixed-width value is null for width=4");
    }

    @Test
    void shouldReturnEmpty_whenGetCurSoloProviderListIsEmpty() {
        when(lookupService.getCurSoloProvider()).thenReturn(Collections.emptyList());

        assertThat(service.getCurSoloProvider()).isEmpty();
    }

    private static String currentMonthCode() {
        int month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1;
        return BillingOnConstants.propMonthCode.getProperty(String.valueOf(month));
    }

    private static String previousMonthCode() {
        int month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1;
        return BillingOnConstants.propMonthCode.getProperty(String.valueOf(month == 1 ? 12 : month - 1));
    }
}
