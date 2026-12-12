/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAOImpl;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAOImpl;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAOImpl;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

/** Real pinned-schema/parser values prove bounded native projection decisions independently of synthetic mock descriptors. */
@Isolated("Temporal projection cases exercise the actual default clinical timezone")
class CdsCoreProjectionUnitTest extends CarlosUnitTestBase {
    @TempDir Path temporary;
    private final AtomicInteger sequence = new AtomicInteger();
    private CdsFieldParser fields;
    private CdsNativePreparationService preparation;
    private CdsProviderResolver providers;
    private CdsDemographicPersister demographics;
    private CdsHistoryPersister histories;
    private CdsAppointmentPersister appointments;
    private CdsImportCommand command;
    /** The fixture's PersonStatusCode; a test may set another before parsing. */
    private String personStatus =
            "<PersonStatusCode><PersonStatusAsEnum>A</PersonStatusAsEnum></PersonStatusCode>";
    private CdsPatientIdentityResolver identity;
    private DemographicDao demographicDao;
    private DemographicCustDao customDao;
    private DemographicExtDao extensionsDao;
    private AdmissionDao admissionsDao;
    private CaseManagementNoteDAO notesDao;
    private CaseManagementIssueDAO patientIssuesDao;
    private IssueDAO issuesDao;
    private OscarAppointmentDao appointmentsDao;

    @BeforeEach
    void prepare() throws Exception {
        fields = new CdsFieldParser();
        preparation = mock(CdsNativePreparationService.class);
        providers = mock(CdsProviderResolver.class);
        identity = mock(CdsPatientIdentityResolver.class);
        demographicDao = mock(DemographicDao.class);
        customDao = mock(DemographicCustDao.class);
        extensionsDao = mock(DemographicExtDao.class);
        admissionsDao = mock(AdmissionDao.class);
        notesDao = mock(CaseManagementNoteDAO.class);
        patientIssuesDao = mock(CaseManagementIssueDAO.class);
        issuesDao = mock(IssueDAO.class);
        appointmentsDao = mock(OscarAppointmentDao.class);
        when(providers.resolve(any(), any(), any(), any(), anyBoolean()))
                .thenReturn(
                        new CdsProviderMatchDto(
                                null, CdsProviderMatchDto.Outcome.SOURCE_IDENTITY_ABSENT));
        when(identity.source(any(), any()))
                .thenReturn(
                        new CdsPatientIdentityDto(
                                "owned",
                                "Import",
                                "Fixture",
                                LocalDate.of(1971, 3, 4),
                                null,
                                null,
                                "F",
                                "AC"));
        Properties properties = new Properties();
        properties.setProperty("cds.import.clinicalZone", "America/Toronto");
        var configuration = new CdsImportConfigurationService(properties);
        var normalization = new CdsClinicalNormalizationService(fields);
        demographics =
                new CdsDemographicPersister(
                        fields,
                        identity,
                        providers,
                        preparation,
                        new CdsDemographicDetailsService(fields, providers),
                        new CdsDemographicRelationsService(
                                fields,
                                mock(ProfessionalContactDao.class),
                                mock(DemographicContactDao.class),
                                mock(PharmacyInfoDao.class),
                                mock(DemographicPharmacyDao.class)),
                        demographicDao,
                        customDao,
                        extensionsDao,
                        admissionsDao);
        histories =
                new CdsHistoryPersister(
                        fields,
                        normalization,
                        configuration,
                        providers,
                        preparation,
                        notesDao,
                        patientIssuesDao,
                        issuesDao,
                        mock(
                                io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAO
                                        .class));
        appointments =
                new CdsAppointmentPersister(
                        fields,
                        normalization,
                        configuration,
                        providers,
                        preparation,
                        appointmentsDao,
                        demographicDao);
        command =
                new CdsImportCommand(
                        temporary,
                        "owned-submission",
                        "999998",
                        null,
                        null,
                        "clinic",
                        "pcon-2024-02",
                        false,
                        false,
                        true,
                        0,
                        null,
                        false);
    }

    @Test
    void shouldRestoreCarlosStatusCodes_fromTheLabelsACarlosExportWrites() throws Exception {
        // Review D8: the exporter writes Moved/Fired by meaning; a clinic-defined status passes.
        var resolver = new CdsPatientIdentityResolver(fields);
        for (var status :
                Map.of("Moved", "MO", "Fired", "FI", "Transferred & pending", "Transferred & pending")
                        .entrySet()) {
            personStatus =
                    "<PersonStatusCode><PersonStatusAsPlainText>"
                            + status.getKey().replace("&", "&amp;")
                            + "</PersonStatusAsPlainText></PersonStatusCode>";
            assertThat(resolver.source(parse("", ""), command).status())
                    .isEqualTo(status.getValue());
        }
    }

    @Test
    void shouldProjectOrderedLegalGivenParts_includingDuplicatesAndAllSiblingOrders()
            throws Exception {
        var source =
                parseWithNames(
                        otherName("Anne", "GIV", false)
                                + otherName("Family", "FAMC", true)
                                + otherName("Anne", "GIV", true)
                                + otherName("Éloïse", "GIV", false),
                        "<cdsd:OtherNames namePurpose='AL'>"
                                + otherName("Alias", "GIV", false)
                                + "</cdsd:OtherNames>");
        demographics.prepare("run", 1, "unit", source, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.scalars())
                .containsEntry(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR, "Anne Anne Éloïse");
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_MIDDLE_NAMES_JOINED_IN_SOURCE_ORDER");
        assertThat(sourceMiddlePart(source, 2)).isEqualTo("Family");
    }

    @Test
    void shouldUseOnlyThePinnedTokenWhitespaceNormalization_forMiddleNames() throws Exception {
        var source = parseWithNames(otherName("  Anne\t  Marie\n", "GIV", true), "");
        demographics.prepare("run", 1, "unit", source, command);
        assertThat(captured(CdsDemographicNativeDto.class).scalars())
                .containsEntry(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR, "Anne Marie");
    }

    @Test
    void shouldFitExactly100MiddleNameCodePoints_includingInsertedSeparatorsAndUnicode()
            throws Exception {
        String first = "𐐀".repeat(50), second = "É".repeat(49);
        var source =
                parseWithNames(otherName(first, "GIV", false) + otherName(second, "GIV", true), "");
        demographics.prepare("run", 1, "unit", source, command);
        assertThat(captured(CdsDemographicNativeDto.class).scalars())
                .containsEntry(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR, first + " " + second);
    }

    @Test
    void shouldKeepAllMiddleNamePartsInSource_whenJoinedNativeCapacityIsExceeded()
            throws Exception {
        String first = "A".repeat(50), second = "B".repeat(50);
        var source =
                parseWithNames(otherName(first, "GIV", false) + otherName(second, "GIV", true), "");
        demographics.prepare("run", 1, "unit", source, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.scalars()).doesNotContainKey(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR);
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_MIDDLE_NAMES_SOURCE_ONLY")
                .doesNotContain("CDS_MIDDLE_NAMES_JOINED_IN_SOURCE_ORDER");
        assertThat(sourceMiddlePart(source, 2)).isEqualTo(second);
    }

    @Test
    void shouldNotProjectAPartialMiddleName_whenAnyGivenPartIsEmpty() throws Exception {
        var source =
                parseWithNames(
                        otherName("Anne", "GIV", false) + otherName(" \t ", "GIV", true), "");
        demographics.prepare("run", 1, "unit", source, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.scalars()).doesNotContainKey(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR);
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_MIDDLE_NAMES_SOURCE_ONLY");
    }

    @Test
    void shouldLeaveAbsentOrFamilyOnlyMiddleNamesUnset_withoutGuessingFromAliases()
            throws Exception {
        var source =
                parseWithNames(
                        otherName("Family", "FAMC", true),
                        "<cdsd:OtherNames namePurpose='AL'>"
                                + otherName("Alias", "GIV", false)
                                + "</cdsd:OtherNames>");
        demographics.prepare("run", 1, "unit", source, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.scalars()).doesNotContainKey(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR);
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .doesNotContain("CDS_MIDDLE_NAMES_SOURCE_ONLY");
    }

    @Test
    void shouldRetainAllSourcePartsAfterEarlyMiddleNameOverflow_withoutGrowingNativeProjection()
            throws Exception {
        var source = parseWithNames(otherName("Name", "GIV", false).repeat(300), "");
        demographics.prepare("run", 1, "unit", source, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.scalars()).doesNotContainKey(CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR);
        assertThat(sourceMiddlePart(source, 300)).isEqualTo("Name");
        assertThat(dto.diagnostics())
                .filteredOn(n -> "CDS_MIDDLE_NAMES_SOURCE_ONLY".equals(n.code()))
                .hasSize(1);
    }

    @Test
    void shouldRejectSchemaIncompleteMiddleNames_beforeNativePreparation() {
        for (String missing :
                List.of("<cdsd:Part>Anne</cdsd:Part>", "<cdsd:PartType>GIV</cdsd:PartType>")) {
            assertThatThrownBy(
                            () ->
                                    parseWithNames(
                                            "<cdsd:OtherName>" + missing + "</cdsd:OtherName>", ""))
                    .isInstanceOf(
                            io.github.carlos_emr.carlos.demographic.cdsimport.support
                                    .CdsInputException.class);
        }
        verifyNoInteractions(preparation);
    }

    @Test
    void shouldRejectOversizedPreparedMiddleNames_beforeAnyNativeWrite() {
        assertThatThrownBy(
                        () ->
                                new CdsDemographicNativeDto(
                                        "source",
                                        "Import",
                                        "Fixture",
                                        "1971-03-04",
                                        null,
                                        null,
                                        "F",
                                        "AC",
                                        java.util.Map.of(
                                                CdsDemographicNativeDto.MIDDLE_NAMES_SCALAR,
                                                "x".repeat(101)),
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("DEMOGRAPHIC_PREPARED_TEXT_INVALID");
    }

    @Test
    void shouldMapEachUniqueAddressType_andKeepCanonicalProvinceWithoutSelectingFirstOccurrence()
            throws Exception {
        var record =
                parse(
                        "",
                        address("R", "Residential", "Ottawa") + address("M", "Mailing", "Toronto"));
        demographics.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.mailing().address()).isEqualTo("Mailing");
        assertThat(dto.mailing().city()).isEqualTo("Toronto");
        assertThat(dto.residential().address()).isEqualTo("Residential");
        assertThat(dto.residential().province()).isEqualTo("ON");
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_CANADIAN_PROVINCE_NORMALIZED");
    }

    @Test
    void shouldPreserveUnknownAndNonCanadianSubdivisionCodes_withoutGuessingCanadianAliases()
            throws Exception {
        for (String subdivision : List.of("CA-XX", "US-NY", "ON")) {
            clearInvocations(preparation);
            var record =
                    parse("", address("M", "Mailing", "Toronto").replace("CA-ON", subdivision));
            demographics.prepare("run", 1, "unit", record, command);
            var dto = captured(CdsDemographicNativeDto.class);
            assertThat(dto.mailing().province()).isEqualTo(subdivision);
            assertThat(dto.diagnostics())
                    .extracting(CdsClinicalDiagnosticDto::code)
                    .doesNotContain("CDS_CANADIAN_PROVINCE_NORMALIZED");
        }
    }

    @Test
    void shouldRetainAmbiguousRepeatedAddressesInSourceView_insteadOfChoosingArbitraryFirst()
            throws Exception {
        var record = parse("", address("M", "First", "Toronto") + address("M", "Second", "Ottawa"));
        demographics.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.mailing()).isNull();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_REPEATED_NATIVE_VALUE_AMBIGUOUS");
    }

    @Test
    void shouldRepresentFullSmallFormattedAddress_andWarnWithoutReadingUnboundedFormattedValue()
            throws Exception {
        String large =
                "<Address addressType='M'><cdsd:Formatted>"
                        + "x".repeat(300000)
                        + "</cdsd:Formatted></Address>";
        var record = parse("", large);
        demographics.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.mailing().address()).isNull();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_NATIVE_SCALAR_SOURCE_ONLY");
        assertThat(fields.firstText(record, "Address/Formatted", 300001)).hasSize(300000);
    }

    @Test
    void shouldAssessRepeatedAddressAmbiguityAgainstAcceptedLogicalCorrections_notRawLexicalHashes()
            throws Exception {
        var raw = parse("", address("M", "First", "Toronto") + address("M", "Second", "Toronto"));
        List<CdsFieldDto> found = new ArrayList<>();
        fields.forEachField(
                raw,
                f -> {
                    if (f.path().equals("Address[2]/Structured[1]/Line1[1]")) found.add(f);
                });
        var corrected = corrected(raw, found.get(0), "First");
        demographics.prepare("run", 1, "unit", corrected, command);
        assertThat(captured(CdsDemographicNativeDto.class).mailing().address()).isEqualTo("First");
        assertThat(fields.readText(raw, found.get(0), 50)).isEqualTo("Second");
    }

    @Test
    void shouldKeepIdenticalRepeatedAddressMeaning_andRecordNormalization() throws Exception {
        String address = address("M", "Same", "Toronto");
        demographics.prepare("run", 1, "unit", parse("", address + address), command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.mailing().address()).isEqualTo("Same");
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_REPEATED_IDENTICAL_NATIVE_VALUE");
    }

    @Test
    void shouldSeparateValidExtensions_andRetainUnusableNumbersInThePhoneComment()
            throws Exception {
        // A text field can be schema valid yet contain more digits than a telephone number.
        String phones =
                "<PhoneNumber"
                        + " phoneNumberType='R'><cdsd:phoneNumber>613-555-0101</cdsd:phoneNumber><cdsd:extension>12</cdsd:extension></PhoneNumber><PhoneNumber"
                        + " phoneNumberType='W'><cdsd:phoneNumber>613-555-0102</cdsd:phoneNumber></PhoneNumber><PhoneNumber"
                        + " phoneNumberType='C'><cdsd:phoneNumber>1234567890123456789012345</cdsd:phoneNumber></PhoneNumber>";
        demographics.prepare("run", 1, "unit", parse("", phones), command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.home().number()).isEqualTo("+16135550101");
        assertThat(dto.home().extension()).isEqualTo("12");
        assertThat(dto.work().number()).isEqualTo("+16135550102");
        assertThat(dto.cell()).isNull();
        assertThat(dto.properties()).contains(new CdsDemographicNativeDto.Property(
                "phoneComment", "Cell phone as received: 1234567890123456789012345", false));
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .doesNotContain("CDS_PHONE_NUMBER_SOURCE_ONLY");
    }

    @Test
    void shouldKeepAnOverlongNumberSourceOnly_whenItExceedsTheNativeColumn() {
        // A schema-valid document cannot reach this guard (phoneNumber is at most 25 characters),
        // so it is pinned directly: one character past the column is never stored.
        var notices = new java.util.ArrayList<CdsClinicalDiagnosticDto>();
        String fits = "1".repeat(Demographic.PHONE_MAX_LENGTH);
        assertThat(CdsDemographicPersister.nativePhoneNumber(fits, notices::add)).isEqualTo(fits);
        assertThat(CdsDemographicPersister.nativePhoneNumber(null, notices::add)).isNull();
        assertThat(notices).isEmpty();
        assertThat(CdsDemographicPersister.nativePhoneNumber(fits + "2", notices::add)).isNull();
        assertThat(notices)
                .extracting(CdsClinicalDiagnosticDto::code, CdsClinicalDiagnosticDto::field)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("CDS_PHONE_NUMBER_SOURCE_ONLY", "PhoneNumber"));
    }

    @Test
    void shouldCarryExactProviderResolution_withoutUsingImportActorAsAuthor() throws Exception {
        when(providers.resolve(any(), any(), any(), any(), anyBoolean()))
                .thenReturn(
                        new CdsProviderMatchDto("77", CdsProviderMatchDto.Outcome.MATCHED_NAME));
        var record = parse("", "");
        demographics.prepare("run", 1, "unit", record, command);
        assertThat(captured(CdsDemographicNativeDto.class).primaryProvider()).isEqualTo("77");
    }

    @Test
    void shouldPreserveNameWhitespaceBeforeExactProviderLookup_inEveryCoreCategory()
            throws Exception {
        String name =
                "<Name><cdsd:FirstName>Anna  Marie</cdsd:FirstName><cdsd:LastName>Doctor"
                        + " </cdsd:LastName></Name>";
        demographics.prepare(
                "run",
                1,
                "unit",
                parse("", "<PrimaryPhysician>" + name + "</PrimaryPhysician>"),
                command);
        histories.prepare(
                "run",
                1,
                "unit",
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>Note</MyClinicalNotesContent><ParticipatingProviders>"
                                + name
                                + "<DateTimeNoteCreated><cdsd:FullDateTime>2026-03-04T10:00:00</cdsd:FullDateTime></DateTimeNoteCreated></ParticipatingProviders>"),
                command);
        appointments.prepare(
                "run",
                1,
                "unit",
                appointment(
                        "10:00:00",
                        "30",
                        "<cdsd:FullDate>2026-03-04</cdsd:FullDate>",
                        "<Provider>" + name + "</Provider>"),
                command);
        verify(providers, times(3)).resolve(null, null, "Anna  Marie", "Doctor ", true);
    }

    @Test
    void shouldNormalizeBothLocalFormats_whenCdsSuppliesAnAreaCode() throws Exception {
        String phones =
                "<PhoneNumber phoneNumberType='R'><cdsd:areaCode>604</cdsd:areaCode>"
                        + "<cdsd:number>5550123</cdsd:number><cdsd:extension>0022</cdsd:extension></PhoneNumber>"
                        + "<PhoneNumber phoneNumberType='W'><cdsd:areaCode>604</cdsd:areaCode>"
                        + "<cdsd:number>0123</cdsd:number><cdsd:exchange>555</cdsd:exchange></PhoneNumber>";
        demographics.prepare("run", 1, "unit", parse("", phones), command);

        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.home().number()).isEqualTo("+16045550123");
        assertThat(dto.home().extension()).isEqualTo("0022");
        assertThat(dto.work().number()).isEqualTo(dto.home().number());
        assertThat(dto.work().extension()).isNullOrEmpty();
    }

    @Test
    void shouldCombineOnlyUnambiguousCompleteTelephoneComponents_withoutDuplicatedExchange()
            throws Exception {
        assertThat(
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsPhoneComponents
                                .combine("613", "555", "0142"))
                .isEqualTo("613-555-0142");
        assertThat(
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsPhoneComponents
                                .combine("613", "555", "5550142"))
                .isEqualTo("613-555-0142");
        assertThat(
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsPhoneComponents
                                .combine("613", "999", "5550142"))
                .isNull();
        assertThat(
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsPhoneComponents
                                .combine("613", null, "0142"))
                .isNull();
        var record =
                parse(
                        "",
                        "<PhoneNumber"
                                + " phoneNumberType='R'><cdsd:areaCode>613</cdsd:areaCode><cdsd:number>5550142</cdsd:number><cdsd:exchange>555</cdsd:exchange></PhoneNumber>");
        demographics.prepare("run", 1, "unit", record, command);
        // An explicit exchange requires a four-digit local number for a new import.
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.home()).isNull();
        assertThat(dto.properties()).contains(new CdsDemographicNativeDto.Property(
                "phoneComment", "Home phone as received: 613-555-5550142", false));
    }

    @Test
    void shouldNeverAssemblePhone_fromOverflowedOrMissingConstituent() throws Exception {
        var record =
                parse(
                        "",
                        "<PhoneNumber phoneNumberType='R'><cdsd:areaCode>"
                                + "1".repeat(CdsPhoneProjection.MAX_COMPONENT + 1)
                                + "</cdsd:areaCode><cdsd:number>5550142</cdsd:number></PhoneNumber>");
        demographics.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsDemographicNativeDto.class);
        assertThat(dto.home()).isNull();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_NATIVE_SCALAR_SOURCE_ONLY");
    }

    @Test
    void shouldPreserveFullClinicalNoteBeyondOld64kLimit_withoutClipping() throws Exception {
        String text = "N".repeat(100000);
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>" + text + "</MyClinicalNotesContent>");
        histories.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsHistoryNativeDto.class);
        assertThat(dto.content()).isEqualTo(text);
    }

    @Test
    void shouldStoreWholeNote_whenNoteExceeds256KiB() throws Exception {
        // Past the 256 KiB (and 384 KiB) the retired cds.import.native.maxNoteBytes allowed: the
        // whole note is prepared, accented and astral characters included.
        String text = "Synthetic encounter detail é 😀\n".repeat(16_000);
        assertThat(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length)
                .isGreaterThan(393_216);
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>" + text + "</MyClinicalNotesContent>");
        histories.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsHistoryNativeDto.class);
        assertThat(dto.content()).isEqualTo(text);
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .doesNotContain("CDS_NOTE_COMPLETE_TEXT_SOURCE_VIEW");
    }

    @Test
    void shouldUseVisibleSourceMarker_whenThePreparedNoteDoesNotFitItsColumn() throws Exception {
        // A note whose prepared record is larger than its column admits: the documented
        // placeholder is prepared instead, and the source field keeps the whole text.
        String text = "N".repeat(400000);
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>" + text + "</MyClinicalNotesContent>");
        var stored = new ArrayList<Object>();
        org.mockito.Mockito.doAnswer(
                        call -> {
                            stored.add(call.getArgument(5));
                            if (stored.size() == 1)
                                throw new io.github.carlos_emr.carlos.demographic.cdsimport.support
                                        .CdsImportException("NATIVE_PREPARATION_CAPACITY_EXCEEDED");
                            return null;
                        })
                .when(preparation)
                .store(anyString(), anyLong(), anyString(), anyString(), any(), any());
        histories.prepare("run", 1, "unit", record, command);
        assertThat(stored).hasSize(2);
        assertThat(((CdsHistoryNativeDto) stored.get(0)).content()).isEqualTo(text);
        var dto = (CdsHistoryNativeDto) stored.get(1);
        assertThat(dto.content())
                .contains("Read the complete original", "No narrative excerpt")
                .hasSizeLessThan(1000);
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_NOTE_COMPLETE_TEXT_SOURCE_VIEW");
        assertThat(fields.firstText(record, "MyClinicalNotesContent", 400001)).isEqualTo(text);
    }

    @Test
    void shouldApplyAuditedLogicalNoteCorrection_withoutMistakingLargeOriginalForEffectiveLength()
            throws Exception {
        var raw =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>"
                                + "N".repeat(400000)
                                + "</MyClinicalNotesContent>");
        List<CdsFieldDto> descriptors = new ArrayList<>();
        fields.forEachField(
                raw,
                field -> {
                    if (CdsFieldParser.unindexed(field.path()).equals("MyClinicalNotesContent"))
                        descriptors.add(field);
                });
        var field = descriptors.get(0);
        String replacement = "Complete corrected source note";
        var corrected = corrected(raw, field, replacement);
        histories.prepare("run", 1, "unit", corrected, command);
        assertThat(captured(CdsHistoryNativeDto.class).content()).isEqualTo(replacement);
        verify(preparation)
                .store(
                        eq("run"),
                        eq(1L),
                        eq("unit"),
                        eq(corrected.effectiveSha256()),
                        eq(command),
                        any());
        assertThat(fields.readText(raw, field, 400001)).hasSize(400000);
        assertThat(corrected.effectiveSha256()).isNotEqualTo(raw.sha256());
    }

    @Test
    void shouldLeavePartialNoteTimestampUnknown_andKeepPrecisionNotice() throws Exception {
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>Complete source"
                                + " note</MyClinicalNotesContent><EventDateTime><cdsd:YearOnly>2020</cdsd:YearOnly></EventDateTime>");
        histories.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsHistoryNativeDto.class);
        assertThat(dto.observationMillis()).isNull();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_PARTIAL_DATE_RETAINED");
    }

    @Test
    void shouldAnchorDateOnlyNote_inTheConfiguredClinicalZone() throws Exception {
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>Day-only source"
                                + " note</MyClinicalNotesContent><EventDateTime><cdsd:FullDate>2026-02-03</cdsd:FullDate></EventDateTime>");
        histories.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsHistoryNativeDto.class);
        assertThat(dto.observationMillis())
                .isEqualTo(java.time.Instant.parse("2026-02-03T05:00:00Z").toEpochMilli());
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_NOTE_DATE_ONLY_SOURCE_VIEW");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "FamilyHistory,StartDate", "PastHealth,OnsetOrEventDate", "PastHealth,ProcedureDate",
        "ProblemList,OnsetDate", "RiskFactors,StartDate", "AlertsAndSpecialNeeds,DateActive"
    })
    void shouldAnchorKnownCppDates_inTheConfiguredClinicalZone(String category, String dateField)
            throws Exception {
        var record =
                section(
                        category,
                        "<"
                                + dateField
                                + "><cdsd:FullDate>2026-02-03</cdsd:FullDate></"
                                + dateField
                                + ">");
        histories.prepare("run", 1, "unit", record, command);
        assertThat(captured(CdsHistoryNativeDto.class).observationMillis())
                .isEqualTo(java.time.Instant.parse("2026-02-03T05:00:00Z").toEpochMilli());
    }

    @Test
    void shouldRetainPartialAppointmentAsTypedSource_withExplicitCalendarOmission()
            throws Exception {
        var record = appointment("10:00:00", "30", "<cdsd:YearMonth>2026-03</cdsd:YearMonth>", "");
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.representable()).isFalse();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_PARTIAL_DATE_SOURCE_ONLY");
    }

    @Test
    void shouldNeverWrapCrossMidnight_intoWrongDayCalendarSlot() throws Exception {
        var record = appointment("23:45:00", "30", "<cdsd:FullDate>2026-03-04</cdsd:FullDate>", "");
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.representable()).isFalse();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_CROSS_MIDNIGHT_SOURCE_ONLY");
    }

    @Test
    void shouldNotInventMissingDuration_orCollapseMultidayDuration() throws Exception {
        var record = appointment("10:00:00", null, "<cdsd:FullDate>2026-03-04</cdsd:FullDate>", "");
        appointments.prepare("run", 1, "unit", record, command);
        assertThat(captured(CdsAppointmentNativeDto.class).representable()).isFalse();
        clearInvocations(preparation);
        record =
                appointment(
                        "10:00:00",
                        "9999999999999999999999999999999999999999999999999",
                        "<cdsd:FullDate>2026-03-04</cdsd:FullDate>",
                        "");
        appointments.prepare("run", 1, "unit", record, command);
        assertThat(captured(CdsAppointmentNativeDto.class).representable()).isFalse();
    }

    @Test
    void shouldPreserveFull250CharacterAppointmentStatus_and32kUnicodeNotes() throws Exception {
        String status = "S".repeat(250), notes = "é".repeat(32768);
        var record =
                appointment(
                        "10:00:00",
                        "30",
                        "<cdsd:FullDate>2026-03-04</cdsd:FullDate>",
                        "<AppointmentStatus>" + status + "</AppointmentStatus>",
                        "<AppointmentNotes>" + notes + "</AppointmentNotes>");
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.representable()).isTrue();
        assertThat(dto.status()).isEqualTo(status);
        assertThat(dto.notes()).isEqualTo(notes);
    }

    @Test
    void shouldNotInventLocalTiming_forDSTGapOrAmbiguousOffsetFold() throws Exception {
        var record = appointment("02:15:00", "30", "<cdsd:FullDate>2026-03-08</cdsd:FullDate>", "");
        appointments.prepare("run", 1, "unit", record, command);
        assertThat(captured(CdsAppointmentNativeDto.class).representable()).isFalse();
        clearInvocations(preparation);
        record = appointment("01:30:00", "120", "<cdsd:FullDate>2026-03-08</cdsd:FullDate>", "");
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.representable()).isFalse();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_DST_DURATION_SOURCE_ONLY");
    }

    /** An Appointments element preceded by the CARLOS source record that names it. */
    private CdsRecordDto appointmentWithSource(
            String time,
            String duration,
            String notes,
            long position,
            Map<String, String> stored,
            String completeNotes)
            throws Exception {
        var row = new java.util.TreeMap<String, String>();
        for (String column :
                List.of(
                        "appointment_date",
                        "start_time",
                        "end_time",
                        "style",
                        "billing",
                        "location",
                        "resources",
                        "urgency",
                        "type",
                        "bookingSource",
                        "status")) row.put(column, null);
        row.putAll(stored);
        var document = new java.util.LinkedHashMap<String, Object>();
        document.put("version", 1);
        document.put("appointment", position);
        document.put("fields", row);
        document.put(
                "complete",
                completeNotes == null ? Map.of() : Map.of("AppointmentNotes", completeNotes));
        document.put("statusDefinitions", List.of());
        document.put("publicProvider", null);
        parse(appointmentXml(time, duration, notes) + sourceRecord(document), "");
        return firstParsed("Appointments");
    }

    private static String sourceRecord(Object document) throws Exception {
        String json =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .writeValueAsString(document)
                        .replace(" ", "\\u0020")
                        .replace("&", "&amp;")
                        .replace("<", "&lt;");
        return "<NewCategory><CategoryName>CARLOS.NativeAppointment.v1</CategoryName>"
                + "<CategoryDescription>source</CategoryDescription><ResidualInfo>"
                + "<cdsd:DataElement><cdsd:Name>CARLOS.Appointment.Source.v1</cdsd:Name>"
                + "<cdsd:DataType>string</cdsd:DataType><cdsd:Content>"
                + json
                + "</cdsd:Content></cdsd:DataElement></ResidualInfo></NewCategory>";
    }

    private static String appointmentXml(String time, String duration, String notes) {
        return "<Appointments><AppointmentTime>"
                + time
                + "</AppointmentTime>"
                + (duration == null ? "" : "<Duration>" + duration + "</Duration>")
                + "<AppointmentDate><cdsd:FullDate>2026-03-04</cdsd:FullDate></AppointmentDate>"
                + (notes == null ? "" : "<AppointmentNotes>" + notes + "</AppointmentNotes>")
                + "</Appointments>";
    }

    @Test
    void shouldRestoreAnOvernightSlotAndSchedulerContext_fromAProvenSourceRecord()
            throws Exception {
        // The sender stored 23:30 to 00:29 (60 minutes, ending tomorrow): without its source
        // record this is a source-only appointment; with it, the exact stored slot is native.
        var stored = new java.util.HashMap<String, String>();
        stored.put("appointment_date", "2026-03-04");
        stored.put("start_time", "23:30:00");
        stored.put("end_time", "00:29:00");
        stored.put("location", "Main Clinic");
        stored.put("type", "Follow-up visit");
        stored.put("resources", "Room 2");
        stored.put("urgency", "critical");
        stored.put("style", "1");
        stored.put("billing", "B");
        stored.put("bookingSource", "OSCAR");
        var record = appointmentWithSource("23:30:00-05:00", "60", null, 1, stored, null);
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.representable()).isTrue();
        assertThat(dto.date()).isEqualTo("2026-03-04");
        assertThat(dto.start()).isEqualTo("23:30");
        assertThat(dto.end()).isEqualTo("00:29");
        assertThat(dto.source().nativeEnd()).isTrue();
        assertThat(dto.source().location()).isEqualTo("Main Clinic");
        assertThat(dto.source().type()).isEqualTo("Follow-up visit");
        assertThat(dto.source().resources()).isEqualTo("Room 2");
        assertThat(dto.source().urgency()).isEqualTo("critical");
        assertThat(dto.source().style()).isEqualTo("1");
        assertThat(dto.source().billing()).isEqualTo("B");
        assertThat(dto.source().bookingSource()).isEqualTo("OSCAR");
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_SOURCE_RECORD_APPLIED")
                .doesNotContain("CDS_APPOINTMENT_CROSS_MIDNIGHT_SOURCE_ONLY");
    }

    @Test
    void shouldRestoreASlotWithNoStatedLength_fromAProvenSourceRecord() throws Exception {
        // The add form's duration 0 stores an end one minute before the start; the element has
        // no Duration. The stored end is restored exactly.
        var stored =
                Map.of(
                        "appointment_date", "2026-03-04",
                        "start_time", "10:00:00",
                        "end_time", "09:59:00");
        var record = appointmentWithSource("10:00:00", null, null, 1, stored, null);
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.representable()).isTrue();
        assertThat(dto.end()).isEqualTo("09:59");
        assertThat(dto.source().nativeEnd()).isTrue();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .doesNotContain("CDS_APPOINTMENT_DURATION_SOURCE_ONLY");
    }

    @Test
    void shouldReportAndIgnoreASourceRecord_thatDoesNotProveItsElement() throws Exception {
        // Another date, another start, a stored end that does not give the element's Duration,
        // and a record naming another position: nothing is guessed from any of them.
        for (var stored :
                List.of(
                        Map.of(
                                "appointment_date", "2026-03-05",
                                "start_time", "10:00:00",
                                "end_time", "10:29:00",
                                "location", "Elsewhere"),
                        Map.of(
                                "appointment_date", "2026-03-04",
                                "start_time", "10:15:00",
                                "end_time", "10:44:00",
                                "location", "Elsewhere"),
                        Map.of(
                                "appointment_date", "2026-03-04",
                                "start_time", "10:00:00",
                                "end_time", "11:29:00",
                                "location", "Elsewhere"))) {
            clearInvocations(preparation);
            var record = appointmentWithSource("10:00:00", "30", null, 1, stored, null);
            appointments.prepare("run", 1, "unit", record, command);
            var dto = captured(CdsAppointmentNativeDto.class);
            assertThat(dto.representable()).isTrue();
            assertThat(dto.end()).isEqualTo("10:30");
            assertThat(dto.source()).isNull();
            assertThat(dto.diagnostics())
                    .extracting(CdsClinicalDiagnosticDto::code)
                    .contains("CDS_APPOINTMENT_SOURCE_RECORD_NOT_APPLIED");
        }
        clearInvocations(preparation);
        var other =
                appointmentWithSource(
                        "10:00:00",
                        "30",
                        null,
                        2,
                        Map.of(
                                "appointment_date", "2026-03-04",
                                "start_time", "10:00:00",
                                "end_time", "10:29:00",
                                "location", "Elsewhere"),
                        null);
        appointments.prepare("run", 1, "unit", other, command);
        var unnamed = captured(CdsAppointmentNativeDto.class);
        assertThat(unnamed.source()).isNull();
        assertThat(unnamed.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .doesNotContain(
                        "CDS_APPOINTMENT_SOURCE_RECORD_NOT_APPLIED",
                        "CDS_APPOINTMENT_SOURCE_RECORD_APPLIED");
        // A record that is not a version 1 document is reported, never repaired.
        clearInvocations(preparation);
        parse(
                appointmentXml("10:00:00", "30", null)
                        + sourceRecord(Map.of("version", 2, "appointment", 1)),
                "");
        appointments.prepare("run", 1, "unit", firstParsed("Appointments"), command);
        assertThat(captured(CdsAppointmentNativeDto.class).diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_SOURCE_RECORD_NOT_APPLIED");
    }

    @Test
    void shouldRestoreCompleteNotes_onlyWhenTheElementIsExactlyTheirSharedCut() throws Exception {
        var stored =
                Map.of(
                        "appointment_date", "2026-03-04",
                        "start_time", "10:00:00",
                        "end_time", "10:29:00");
        String complete = "n".repeat(32500);
        String element =
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsAppointmentSourceContract
                        .notesElement(complete);
        assertThat(element).hasSize(32000);
        var record = appointmentWithSource("10:00:00", "30", element, 1, stored, complete);
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.notes()).isEqualTo(complete);
        assertThat(dto.source().completeNotes()).isTrue();
        // Notes that are not the cut of the claimed complete text keep the element's text.
        clearInvocations(preparation);
        record = appointmentWithSource("10:00:00", "30", "Other notes", 1, stored, complete);
        appointments.prepare("run", 1, "unit", record, command);
        dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.notes()).isEqualTo("Other notes");
        assertThat(dto.source().completeNotes()).isFalse();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_SOURCE_NOTES_NOT_RESTORED");
    }

    @Test
    void shouldUseTheLastSourceRecordNamingAnElement_notAnOlderRetainedCopy() throws Exception {
        // A re-export carries the earlier sender's record before the current one.
        var older = new java.util.LinkedHashMap<String, Object>();
        older.put("version", 1);
        older.put("appointment", 1);
        var olderRow = new java.util.TreeMap<String, String>();
        for (String column :
                List.of(
                        "appointment_date",
                        "start_time",
                        "end_time",
                        "style",
                        "billing",
                        "location",
                        "resources",
                        "urgency",
                        "type",
                        "bookingSource")) olderRow.put(column, null);
        olderRow.putAll(
                Map.of(
                        "appointment_date", "2026-03-04",
                        "start_time", "10:00:00",
                        "end_time", "10:29:00",
                        "location", "Old site"));
        older.put("fields", olderRow);
        older.put("complete", Map.of());
        var current = new java.util.LinkedHashMap<String, Object>(older);
        var currentRow = new java.util.TreeMap<>(olderRow);
        currentRow.put("location", "New site");
        current.put("fields", currentRow);
        parse(
                appointmentXml("10:00:00", "30", null)
                        + sourceRecord(older)
                        + sourceRecord(current),
                "");
        appointments.prepare("run", 1, "unit", firstParsed("Appointments"), command);
        assertThat(captured(CdsAppointmentNativeDto.class).source().location())
                .isEqualTo("New site");
    }

    @Test
    void shouldRequireConfiguredClinicZone_beforeClaimingUnambiguousCalendarTiming()
            throws Exception {
        var unconfigured =
                new CdsAppointmentPersister(
                        fields,
                        new CdsClinicalNormalizationService(fields),
                        new CdsImportConfigurationService(new Properties()),
                        providers,
                        preparation,
                        appointmentsDao,
                        demographicDao);
        unconfigured.prepare(
                "run",
                1,
                "unit",
                appointment("10:00:00", "30", "<cdsd:FullDate>2026-03-04</cdsd:FullDate>", ""),
                command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.representable()).isFalse();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_TIME_ZONE_SOURCE_ONLY");
    }

    @Test
    void shouldRetainLongAppointmentPurposeAsCompleteSource_withVisibleNativeMarker()
            throws Exception {
        String purpose = "P".repeat(250);
        var record =
                appointment(
                        "10:00:00",
                        "30",
                        "<cdsd:FullDate>2026-03-04</cdsd:FullDate>",
                        "<AppointmentPurpose>" + purpose + "</AppointmentPurpose>");
        appointments.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsAppointmentNativeDto.class);
        assertThat(dto.purpose())
                .contains("complete appointment purpose")
                .hasSizeLessThanOrEqualTo(80);
        assertThat(fields.firstText(record, "AppointmentPurpose", 250)).isEqualTo(purpose);
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_APPOINTMENT_PURPOSE_SOURCE_VIEW");
    }

    @Test
    void shouldWriteTheRestoredEndAndSchedulerContext_fromThePreparedSource() throws Exception {
        var dto =
                new CdsAppointmentNativeDto(
                        "2026-03-04",
                        "23:30",
                        "00:29",
                        "Source full status",
                        "Full purpose",
                        "Notes",
                        "77",
                        true,
                        List.of(),
                        new CdsAppointmentSourceDto(
                                true, false, "1", "B", "Main Clinic", "Room 2", "critical",
                                "Follow-up visit", "OSCAR"));
        var record = appointment("23:30:00", "60", "<cdsd:FullDate>2026-03-04</cdsd:FullDate>", "");
        when(preparation.load(
                        "run", 1, "unit", record.sha256(), command, CdsAppointmentNativeDto.class))
                .thenReturn(dto);
        doAnswer(
                        call -> {
                            ((Appointment) call.getArgument(0)).setId(9);
                            return null;
                        })
                .when(appointmentsDao)
                .persist(any(Appointment.class));
        when(demographicDao.getDemographicById(42))
                .thenReturn(new io.github.carlos_emr.carlos.commn.model.Demographic());
        appointments.write("run", 1, "unit", 42, record, command, n -> {});
        var captor = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentsDao).persist(captor.capture());
        var written = captor.getValue();
        assertThat(written.getStartTime()).isEqualTo(java.sql.Time.valueOf("23:30:00"));
        assertThat(written.getEndTime()).isEqualTo(java.sql.Time.valueOf("00:29:00"));
        assertThat(written.getLocation()).isEqualTo("Main Clinic");
        assertThat(written.getResources()).isEqualTo("Room 2");
        assertThat(written.getUrgency()).isEqualTo("critical");
        assertThat(written.getType()).isEqualTo("Follow-up visit");
        assertThat(written.getStyle()).isEqualTo("1");
        assertThat(written.getBilling()).isEqualTo("B");
        assertThat(written.getBookingSource()).isEqualTo(Appointment.BookingSource.OSCAR);
        // The status stays the sender's status text; no code is restored.
        assertThat(written.getStatus()).isEmpty();
        assertThat(written.getImportedStatus()).isEqualTo("Source full status");
    }

    @Test
    void shouldReadAPreparationSealedBeforeTheSourceRecord_asNothingRestored() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var earlier =
                (com.fasterxml.jackson.databind.node.ObjectNode)
                        mapper.readTree(
                                "{\"date\":\"2026-03-04\",\"start\":\"10:00\",\"end\":\"10:30\","
                                        + "\"status\":null,\"purpose\":null,\"notes\":null,"
                                        + "\"providerNo\":null,\"representable\":true,"
                                        + "\"diagnostics\":[]}");
        var defaulted =
                io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparedAppointmentDefaults
                        .apply(earlier);
        assertThat(defaulted.get("source").isNull()).isTrue();
        assertThat(earlier.has("source")).isFalse();
        assertThat(mapper.treeToValue(defaulted, CdsAppointmentNativeDto.class).source()).isNull();
        earlier.put("source", "text");
        assertThatThrownBy(
                        () ->
                                io.github.carlos_emr.carlos.demographic.cds.contract
                                        .CdsPreparedAppointmentDefaults.apply(earlier))
                .hasMessage("CDS_PREPARED_APPOINTMENT_DEFAULTS_INVALID");
    }

    @Test
    void shouldLoadOnlyBoundedPreparedDTOInsideCalendarWrite_withoutAnyRawSourceScan()
            throws Exception {
        var dto =
                new CdsAppointmentNativeDto(
                        "2026-03-04",
                        "10:00",
                        "10:30",
                        "Source full status",
                        "Full purpose",
                        "Notes",
                        "77",
                        true,
                        List.of());
        var record = appointment("10:00:00", "30", "<cdsd:FullDate>2026-03-04</cdsd:FullDate>", "");
        Files.delete(record.fieldsFile());
        Files.delete(record.valuesFile());
        when(preparation.load(
                        "run", 1, "unit", record.sha256(), command, CdsAppointmentNativeDto.class))
                .thenReturn(dto);
        doAnswer(
                        call -> {
                            ((Appointment) call.getArgument(0)).setId(9);
                            return null;
                        })
                .when(appointmentsDao)
                .persist(any(Appointment.class));
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setLastName("Fixture");
        patient.setFirstName("Import");
        when(demographicDao.getDemographicById(42)).thenReturn(patient);
        assertThat(appointments.write("run", 1, "unit", 42, record, command, n -> {}))
                .isEqualTo(java.util.Map.of("appointment", "9"));
        var captor = ArgumentCaptor.forClass(Appointment.class);
        var writes = inOrder(appointmentsDao);
        writes.verify(appointmentsDao).persist(captor.capture());
        writes.verify(appointmentsDao).flush();
        assertThat(captor.getValue().getProviderNo()).isEqualTo("77");
        assertThat(captor.getValue().getImportedStatus()).isEqualTo(dto.status());
        assertThat(captor.getValue().getName()).isEqualTo("Fixture,Import");

        // Consecutive appointments reuse the bounded patient-name lookup.
        appointments.write("run", 1, "unit", 42, record, command, n -> {});
        verify(demographicDao, times(1)).getDemographicById(42);

        // A retry epoch and another import must observe the current demographic.
        patient.setFirstName("Updated");
        when(preparation.load(
                        "run", 2, "unit", record.sha256(), command, CdsAppointmentNativeDto.class))
                .thenReturn(dto);
        appointments.write("run", 2, "unit", 42, record, command, n -> {});
        when(preparation.load(
                        "other",
                        2,
                        "unit",
                        record.sha256(),
                        command,
                        CdsAppointmentNativeDto.class))
                .thenReturn(dto);
        appointments.write("other", 2, "unit", 42, record, command, n -> {});
        verify(demographicDao, times(3)).getDemographicById(42);

        // Another patient cannot inherit the cached name, including a missing patient.
        appointments.write("other", 2, "unit", 43, record, command, n -> {});
        appointments.write("other", 2, "unit", 43, record, command, n -> {});
        verify(demographicDao, times(1)).getDemographicById(43);
        appointments.write("other", 2, "unit", 42, record, command, n -> {});
        verify(demographicDao, times(3)).getDemographicById(42);
        var all = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentsDao, times(7)).persist(all.capture());
        assertThat(all.getAllValues())
                .extracting(Appointment::getName)
                .containsExactly(
                        "Fixture,Import",
                        "Fixture,Import",
                        "Fixture,Updated",
                        "Fixture,Updated",
                        "",
                        "",
                        "Fixture,Updated");
    }

    @Test
    void
            shouldWritePreparedDemographicAndNativePhoneExtensions_withoutActorSubstitutionOrSourceRescan()
                    throws Exception {
        var dto =
                new CdsDemographicNativeDto(
                        "owned",
                        "Import",
                        "Fixture",
                        "1971-03-04",
                        null,
                        null,
                        "F",
                        "AC",
                        java.util.Map.of(),
                        new CdsDemographicNativeDto.Address("Mailing", "Toronto", "ON", "K1A0B1"),
                        null,
                        new CdsDemographicNativeDto.Phone("613-555-0101", "12"),
                        new CdsDemographicNativeDto.Phone("613-555-0102", "23"),
                        new CdsDemographicNativeDto.Phone("613-555-0103", null),
                        "77",
                        List.of());
        var record = parse("", "");
        Files.delete(record.fieldsFile());
        Files.delete(record.valuesFile());
        when(preparation.load(
                        "run", 1, "unit", record.sha256(), command, CdsDemographicNativeDto.class))
                .thenReturn(dto);
        when(identity.resolve(any(), eq(command)))
                .thenReturn(
                        new CdsIdentityDecisionDto(CdsIdentityDecisionDto.Outcome.NO_MATCH, null));
        AtomicInteger ids = new AtomicInteger(10);
        doAnswer(
                        call -> {
                            ((Demographic) call.getArgument(0)).setDemographicNo(42);
                            return null;
                        })
                .when(demographicDao)
                .persistImportedDemographic(any());
        doAnswer(
                        call -> {
                            ((DemographicExt) call.getArgument(0)).setId(ids.incrementAndGet());
                            return null;
                        })
                .when(extensionsDao)
                .persist(any());
        assertThat(demographics.write("run", 1, "unit", record, command, n -> {}))
                .hasSize(4)
                .containsEntry("demographic", "42");
        var patients = ArgumentCaptor.forClass(Demographic.class);
        verify(demographicDao).persistImportedDemographic(patients.capture());
        verifyNoMoreInteractions(demographicDao);
        assertThat(patients.getValue().getProviderNo()).isEqualTo("77");
        assertThat(patients.getValue().getPhone()).isEqualTo("613-555-0101");
        assertThat(patients.getValue().getMonthOfBirth()).isEqualTo("03");
        assertThat(patients.getValue().getDateOfBirth()).isEqualTo("04");
        assertThat(ReflectionTestUtils.getField(patients.getValue(), "prefName")).isEqualTo("");
        var extensions = ArgumentCaptor.forClass(DemographicExt.class);
        verify(extensionsDao, times(3)).persist(extensions.capture());
        verify(extensionsDao, times(3)).flush();
        assertThat(extensions.getAllValues())
                .extracting(DemographicExt::getKey)
                .containsExactly("hPhoneExt", "wPhoneExt", "demo_cell");
        doNothing().when(extensionsDao).persist(any());
        assertThatThrownBy(() -> demographics.write("run", 1, "unit", record, command, n -> {}))
                .isInstanceOf(CdsImportException.class)
                .hasMessage("DEMOGRAPHIC_EXTENSION_NATIVE_ID_MISSING");
    }

    @Test
    void
            shouldFloorNativeObservationSecondsAndRetainSourcePrecision_whenFractionCouldRoundAcrossMidnight()
                    throws Exception {
        for (String value :
                new String[] {
                    "1999-12-31T23:59:59.999999999Z",
                    "1969-12-31T23:59:59.999999999Z",
                    "1969-12-31T18:59:59.999999999"
                }) {
            clearInvocations(preparation);
            var record =
                    section(
                            "ClinicalNotes",
                            "<MyClinicalNotesContent>Source note</MyClinicalNotesContent>"
                                    + "<EventDateTime><cdsd:FullDateTime>"
                                    + value
                                    + "</cdsd:FullDateTime></EventDateTime>");
            histories.prepare("run", 1, "unit", record, command);
            var dto = captured(CdsHistoryNativeDto.class);
            long expected =
                    value.startsWith("1999")
                            ? java.time.Instant.parse("1999-12-31T23:59:59Z").toEpochMilli()
                            : -1000L;
            assertThat(dto.observationMillis()).isEqualTo(expected);
            assertThat(dto.diagnostics())
                    .extracting(CdsClinicalDiagnosticDto::code)
                    .contains("CDS_NOTE_SUBSECOND_PRECISION_RETAINED_IN_SOURCE");
            assertThat(fields.firstToken(record, "EventDateTime/FullDateTime", 128))
                    .isEqualTo(value);
        }
    }

    @Test
    void shouldPreserveEverySourceCreationValueAndWarnOnce_whenParticipantsHaveDifferentPrecisions()
            throws Exception {
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>Source note</MyClinicalNotesContent>"
                                + "<ParticipatingProviders><Name><cdsd:FirstName>First</cdsd:FirstName><cdsd:LastName>Source</cdsd:LastName></Name>"
                                + "<DateTimeNoteCreated><cdsd:FullDateTime>1990-03-04T10:20:30.125-05:00</cdsd:FullDateTime></DateTimeNoteCreated></ParticipatingProviders>"
                                + "<ParticipatingProviders><Name><cdsd:FirstName>Second</cdsd:FirstName><cdsd:LastName>Source</cdsd:LastName></Name>"
                                + "<DateTimeNoteCreated><cdsd:YearOnly>1989</cdsd:YearOnly></DateTimeNoteCreated></ParticipatingProviders>");
        histories.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsHistoryNativeDto.class);
        assertThat(dto.createdMillis()).isNull();
        assertThat(dto.diagnostics())
                .filteredOn(d -> d.code().equals("CDS_NOTE_CREATED_TIME_RETAINED_IN_SOURCE"))
                .hasSize(1);
        assertThat(
                        fields.firstToken(
                                record,
                                "ParticipatingProviders/DateTimeNoteCreated/FullDateTime",
                                128))
                .isEqualTo("1990-03-04T10:20:30.125-05:00");
        assertThat(
                        fields.firstToken(
                                record, "ParticipatingProviders/DateTimeNoteCreated/YearOnly", 128))
                .isEqualTo("1989");
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_MULTIPLE_NOTE_PARTICIPANTS_SOURCE_ONLY");
    }

    @Test
    void shouldWarnForExactSourceCreation_whenItsClockCannotBeTheNativeRevisionFormula()
            throws Exception {
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>Source note</MyClinicalNotesContent>"
                                + "<ParticipatingProviders><Name><cdsd:FirstName>First</cdsd:FirstName><cdsd:LastName>Source</cdsd:LastName></Name>"
                                + "<DateTimeNoteCreated><cdsd:FullDateTime>1990-03-04T10:20:30.125-05:00</cdsd:FullDateTime></DateTimeNoteCreated></ParticipatingProviders>");
        histories.prepare("run", 1, "unit", record, command);
        var dto = captured(CdsHistoryNativeDto.class);
        assertThat(dto.createdMillis()).isNotNull();
        assertThat(dto.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_NOTE_CREATED_TIME_RETAINED_IN_SOURCE");
        assertThat(
                        fields.firstToken(
                                record,
                                "ParticipatingProviders/DateTimeNoteCreated/FullDateTime",
                                128))
                .isEqualTo("1990-03-04T10:20:30.125-05:00");
    }

    @Test
    void shouldWriteImportedNoteWithoutInventedSignatureOrCreatedTime_fromPreparedProjectionOnly()
            throws Exception {
        var dto =
                new CdsHistoryNativeDto(
                        "Complete source note",
                        null,
                        null,
                        636561630125L,
                        "77",
                        null,
                        null,
                        List.of());
        var record =
                section(
                        "ClinicalNotes",
                        "<MyClinicalNotesContent>Complete source note</MyClinicalNotesContent>");
        Files.delete(record.fieldsFile());
        Files.delete(record.valuesFile());
        when(preparation.load(
                        "run", 1, "unit", record.sha256(), command, CdsHistoryNativeDto.class))
                .thenReturn(dto);
        doAnswer(
                        call -> {
                            ((CaseManagementNote) call.getArgument(0)).setId(9L);
                            return null;
                        })
                .when(notesDao)
                .saveNote(any(CaseManagementNote.class));
        assertThat(histories.write("run", 1, "unit", 42, record, command, n -> {}))
                .containsEntry("casemgmt_note", "9");
        var note = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(notesDao).saveNote(note.capture());
        verifyNoInteractions(patientIssuesDao, issuesDao);
        assertThat(note.getValue().getProviderNo()).isEqualTo("77");
        assertThat(note.getValue().getSigning_provider_no()).isEmpty();
        assertThat(note.getValue().isSigned()).isFalse();
        assertThat(note.getValue().getCreate_date()).isNull();
        assertThat(note.getValue().getUpdate_date()).isCloseTo(new java.util.Date(), 5000);
        assertThat(note.getValue().getObservation_date()).isNull();
        assertThat(note.getValue().getUuid()).isNotBlank();
    }

    @Nested
    class NativeDaoComposition {
        @Test
        void shouldBoundCatalogueCandidatesBeforeLoadingRows_withoutCollapsingAmbiguity() {
            EntityManager em = mock(EntityManager.class);
            @SuppressWarnings("unchecked")
            TypedQuery<Issue> query = mock(TypedQuery.class, RETURNS_SELF);
            when(em.createQuery(anyString(), eq(Issue.class))).thenReturn(query);
            var first = new Issue();
            first.setId(1L);
            var second = new Issue();
            second.setId(2L);
            when(query.getResultList()).thenReturn(List.of(first, second));
            var dao = new IssueDAOImpl();
            ReflectionTestUtils.setField(dao, "entityManager", em);

            assertThat(dao.findCandidatesByCode("SocHistory")).containsExactly(first, second);

            var reads = inOrder(em, query);
            reads.verify(em)
                    .createQuery(
                            "select i from Issue i where i.code=:code order by i.id", Issue.class);
            reads.verify(query).setParameter("code", "SocHistory");
            reads.verify(query).setMaxResults(2);
            reads.verify(query).getResultList();
            verifyNoMoreInteractions(em, query);
        }

        @Test
        void shouldBoundPatientIssueCandidates_withBothPatientAndCatalogueCriteria() {
            EntityManager em = mock(EntityManager.class);
            @SuppressWarnings("unchecked")
            TypedQuery<CaseManagementIssue> query = mock(TypedQuery.class, RETURNS_SELF);
            when(em.createQuery(anyString(), eq(CaseManagementIssue.class))).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of());
            var dao = new CaseManagementIssueDAOImpl();
            ReflectionTestUtils.setField(dao, "entityManager", em);

            assertThat(dao.findCandidatesByDemographicAndIssue(42, 71L)).isEmpty();

            var reads = inOrder(em, query);
            reads.verify(em)
                    .createQuery(
                            "select i from CaseManagementIssue i where"
                                    + " i.demographic_no=:patient and i.issue_id=:issue order by i.id",
                            CaseManagementIssue.class);
            reads.verify(query).setParameter("patient", 42);
            reads.verify(query).setParameter("issue", 71L);
            reads.verify(query).setMaxResults(2);
            reads.verify(query).getResultList();
            verifyNoMoreInteractions(em, query);
        }

        @Test
        void shouldCreateOnlyTheMissingPatientIssue_andLinkItsExactGeneratedIdentity()
                throws Exception {
            var record = preparedHistory("SocHistory");
            var catalogue = new Issue();
            catalogue.setId(71L);
            when(issuesDao.findCandidatesByCode("SocHistory")).thenReturn(List.of(catalogue));
            when(patientIssuesDao.findCandidatesByDemographicAndIssue(42, 71L))
                    .thenReturn(List.of());
            doAnswer(
                            call -> {
                                ((CaseManagementIssue) call.getArgument(0)).setId(72L);
                                return null;
                            })
                    .when(patientIssuesDao)
                    .saveIssue(any());
            doAnswer(
                            call -> {
                                ((CaseManagementNote) call.getArgument(0)).setId(73L);
                                return null;
                            })
                    .when(notesDao)
                    .saveNote(any());

            assertThat(histories.write("run", 1, "unit", 42, record, command, n -> {}))
                    .containsExactlyInAnyOrderEntriesOf(
                            java.util.Map.of(
                                    "casemgmt_issue",
                                    "72",
                                    "casemgmt_note",
                                    "73",
                                    // The note's issue link, so the receipt names that row.
                                    "casemgmt_issue_notes",
                                    "73_72"));

            var issue = ArgumentCaptor.forClass(CaseManagementIssue.class);
            var note = ArgumentCaptor.forClass(CaseManagementNote.class);
            var writes = inOrder(patientIssuesDao, notesDao);
            writes.verify(patientIssuesDao).findCandidatesByDemographicAndIssue(42, 71L);
            writes.verify(patientIssuesDao).saveIssue(issue.capture());
            writes.verify(notesDao).saveNote(note.capture());
            assertThat(issue.getValue().getDemographic_no()).isEqualTo(42);
            assertThat(issue.getValue().getIssue_id()).isEqualTo(71L);
            assertThat(issue.getValue().getType()).isEqualTo("general");
            assertThat(note.getValue().getIssues()).containsExactly(issue.getValue());
            assertThat(note.getValue().getObservation_date())
                    .isEqualTo(new java.util.Date(1700000000000L));
        }

        @Test
        void shouldReuseAnExistingPatientIssue_withoutResavingOrChangingItsOperationalDate()
                throws Exception {
            var record = preparedHistory("SocHistory");
            var catalogue = new Issue();
            catalogue.setId(71L);
            var existing = new CaseManagementIssue();
            existing.setId(72L);
            var originalDate = new java.util.Date(123456789L);
            existing.setUpdate_date(originalDate);
            when(issuesDao.findCandidatesByCode("SocHistory")).thenReturn(List.of(catalogue));
            when(patientIssuesDao.findCandidatesByDemographicAndIssue(42, 71L))
                    .thenReturn(List.of(existing));
            doAnswer(
                            call -> {
                                ((CaseManagementNote) call.getArgument(0)).setId(73L);
                                return null;
                            })
                    .when(notesDao)
                    .saveNote(any());

            histories.write("run", 1, "unit", 42, record, command, n -> {});

            verify(patientIssuesDao, never()).saveIssue(any());
            assertThat(existing.getUpdate_date()).isSameAs(originalDate);
            var note = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(notesDao).saveNote(note.capture());
            assertThat(note.getValue().getIssues()).containsExactly(existing);
        }

        @Test
        void shouldRejectAmbiguousCatalogue_beforeAnyNativeWrite() throws Exception {
            var record = preparedHistory("SocHistory");
            when(issuesDao.findCandidatesByCode("SocHistory"))
                    .thenReturn(List.of(new Issue(), new Issue()));

            assertThatThrownBy(
                            () -> histories.write("run", 1, "unit", 42, record, command, n -> {}))
                    .isInstanceOf(CdsImportException.class)
                    .hasMessage("HISTORY_CATEGORY_MAPPING_REQUIRES_REVIEW");
            verifyNoInteractions(patientIssuesDao, notesDao);
        }

        @Test
        void shouldRejectAmbiguousPatientIssue_beforeAnyNativeWrite() throws Exception {
            var record = preparedHistory("SocHistory");
            var catalogue = new Issue();
            catalogue.setId(71L);
            when(issuesDao.findCandidatesByCode("SocHistory")).thenReturn(List.of(catalogue));
            when(patientIssuesDao.findCandidatesByDemographicAndIssue(42, 71L))
                    .thenReturn(List.of(new CaseManagementIssue(), new CaseManagementIssue()));

            assertThatThrownBy(
                            () -> histories.write("run", 1, "unit", 42, record, command, n -> {}))
                    .isInstanceOf(CdsImportException.class)
                    .hasMessage("HISTORY_NATIVE_ISSUE_AMBIGUOUS");
            verify(patientIssuesDao, never()).saveIssue(any());
            verifyNoInteractions(notesDao);
        }

        @Test
        void shouldRefuseMissingPatientIssueIdentity_beforeWritingTheNote() throws Exception {
            var record = preparedHistory("SocHistory");
            var catalogue = new Issue();
            catalogue.setId(71L);
            when(issuesDao.findCandidatesByCode("SocHistory")).thenReturn(List.of(catalogue));
            when(patientIssuesDao.findCandidatesByDemographicAndIssue(42, 71L))
                    .thenReturn(List.of());

            assertThatThrownBy(
                            () -> histories.write("run", 1, "unit", 42, record, command, n -> {}))
                    .isInstanceOf(CdsImportException.class)
                    .hasMessage("HISTORY_NATIVE_ISSUE_ID_MISSING");
            verifyNoInteractions(notesDao);
        }

        @Test
        void shouldRefuseMissingNoteIdentity_afterDaoSave() throws Exception {
            var record = preparedHistory(null);
            assertThatThrownBy(
                            () -> histories.write("run", 1, "unit", 42, record, command, n -> {}))
                    .isInstanceOf(CdsImportException.class)
                    .hasMessage("HISTORY_NATIVE_NOTE_ID_MISSING");
        }

        @Test
        void shouldPreserveProvidedNoteUuidAndDates_usingTheExistingDaoFlush() {
            var dao = new CaseManagementNoteDAOImpl();
            EntityManager em = mock(EntityManager.class);
            ReflectionTestUtils.setField(dao, "entityManager", em);
            var note = new CaseManagementNote();
            var update = new java.util.Date(123456789L);
            var observation = new java.util.Date(1700000000000L);
            note.setUuid("source-owned-uuid");
            note.setUpdate_date(update);
            note.setObservation_date(observation);

            dao.saveNote(note);

            var writes = inOrder(em);
            writes.verify(em).persist(note);
            writes.verify(em).flush();
            verifyNoMoreInteractions(em);
            assertThat(note.getUuid()).isEqualTo("source-owned-uuid");
            assertThat(note.getUpdate_date()).isSameAs(update);
            assertThat(note.getObservation_date()).isSameAs(observation);
        }

        @Test
        void shouldPropagateExistingNoteDaoFlushFailure_withoutReturningSuccessfulReceipt()
                throws Exception {
            var dao = new CaseManagementNoteDAOImpl();
            EntityManager em = mock(EntityManager.class);
            ReflectionTestUtils.setField(dao, "entityManager", em);
            var failure = new jakarta.persistence.PersistenceException("fixture flush refusal");
            doThrow(failure).when(em).flush();
            var configuration = new CdsImportConfigurationService(new Properties());
            var writer =
                    new CdsHistoryPersister(
                            fields,
                            new CdsClinicalNormalizationService(fields),
                            configuration,
                            providers,
                            preparation,
                            dao,
                            patientIssuesDao,
                            issuesDao,
                            mock(
                                    io.github.carlos_emr.carlos.casemgmt.dao
                                            .CaseManagementNoteExtDAO.class));
            var record = preparedHistory(null);

            assertThatThrownBy(() -> writer.write("run", 1, "unit", 42, record, command, n -> {}))
                    .isSameAs(failure);
            verify(em).persist(any(CaseManagementNote.class));
            verify(em).flush();
        }

        @Test
        void shouldRefuseMissingAppointmentIdentity_afterTheExistingDaoFlush() throws Exception {
            var record =
                    appointment("10:00:00", "30", "<cdsd:FullDate>2026-03-04</cdsd:FullDate>", "");
            when(preparation.load(
                            "run",
                            1,
                            "unit",
                            record.effectiveSha256(),
                            command,
                            CdsAppointmentNativeDto.class))
                    .thenReturn(
                            new CdsAppointmentNativeDto(
                                    "2026-03-04",
                                    "10:00",
                                    "10:30",
                                    null,
                                    null,
                                    null,
                                    null,
                                    true,
                                    List.of()));

            assertThatThrownBy(
                            () ->
                                    appointments.write(
                                            "run", 1, "unit", 42, record, command, n -> {}))
                    .isInstanceOf(CdsImportException.class)
                    .hasMessage("APPOINTMENT_NATIVE_ID_MISSING");
            var writes = inOrder(appointmentsDao);
            writes.verify(appointmentsDao).persist(any(Appointment.class));
            writes.verify(appointmentsDao).flush();
        }

        private CdsRecordDto preparedHistory(String issue) throws Exception {
            var record =
                    section(
                            "ClinicalNotes",
                            "<MyClinicalNotesContent>Complete source note</MyClinicalNotesContent>");
            when(preparation.load(
                            "run",
                            1,
                            "unit",
                            record.effectiveSha256(),
                            command,
                            CdsHistoryNativeDto.class))
                    .thenReturn(
                            new CdsHistoryNativeDto(
                                    "Complete source note",
                                    issue,
                                    1700000000000L,
                                    null,
                                    "77",
                                    null,
                                    null,
                                    List.of()));
            Files.delete(record.fieldsFile());
            Files.delete(record.valuesFile());
            return record;
        }
    }

    @Test
    void shouldPrepareDiscreteLanguageStatusExpiryAndFullPatientNote_withoutEncodingOrClipping()
            throws Exception {
        var source =
                parse(
                        "",
                        "<PreferredSpokenLanguage>eng</PreferredSpokenLanguage><NoteAboutPatient>Literal"
                                + " &lt;/unotes&gt; &amp; café 🩺</NoteAboutPatient>",
                        "<HealthCard><cdsd:Number>1234567890</cdsd:Number><cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode><cdsd:Expirydate>2028-01-31</cdsd:Expirydate></HealthCard>",
                        "<PersonStatusDate>2023-04-05</PersonStatusDate>");
        demographics.prepare("run", 1, "unit", source, command);
        var details = captured(CdsDemographicNativeDto.class).details();
        assertThat(details.spokenLanguage()).isEqualTo("English");
        assertThat(details.statusDate()).isEqualTo("2023-04-05");
        assertThat(details.healthCardExpiry()).isEqualTo("2028-01-31");
        assertThat(details.patientNote()).isEqualTo("Literal </unotes> & café 🩺");
        assertThat(details.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_SPOKEN_LANGUAGE_NORMALIZED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ıta", "ßa", "ſlo", "ZZZ"})
    void shouldKeepUnrecognizedLanguageCodesInCompleteSource_withoutUnicodeCasePromotion(
            String language) throws Exception {
        var source =
                parse("", "<PreferredSpokenLanguage>" + language + "</PreferredSpokenLanguage>");
        Path xml = temporary.resolve("source-" + sequence.get() + ".xml");
        byte[] originalXml = Files.readAllBytes(xml),
                originalValues = Files.readAllBytes(source.valuesFile());
        demographics.prepare("run", 1, "unit", source, command);
        var details = captured(CdsDemographicNativeDto.class).details();
        assertThat(details.spokenLanguage()).isNull();
        assertThat(details.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly("CDS_SPOKEN_LANGUAGE_SOURCE_ONLY");
        assertThat(fields.firstText(source, "PreferredSpokenLanguage", 25)).isEqualTo(language);
        assertThat(Files.readAllBytes(xml)).isEqualTo(originalXml);
        assertThat(Files.readAllBytes(source.valuesFile())).isEqualTo(originalValues);
        assertThat(Files.readString(xml))
                .contains("<PreferredSpokenLanguage>" + language + "</PreferredSpokenLanguage>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"eng", "ENG", "eNg"})
    void shouldKeepAsciiLanguageLookupCaseInsensitive_withoutChangingSource(String language)
            throws Exception {
        var source =
                parse("", "<PreferredSpokenLanguage>" + language + "</PreferredSpokenLanguage>");
        demographics.prepare("run", 1, "unit", source, command);
        var details = captured(CdsDemographicNativeDto.class).details();
        assertThat(details.spokenLanguage()).isEqualTo("English");
        assertThat(details.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .containsExactly("CDS_SPOKEN_LANGUAGE_NORMALIZED");
        assertThat(fields.firstText(source, "PreferredSpokenLanguage", 25)).isEqualTo(language);
    }

    @Test
    void
            shouldRetainUnknownLanguageAndOversizedPatientNoteInCompleteSource_withExplicitNativeNotice()
                    throws Exception {
        String narrative = "🩺".repeat(16380);
        var source =
                parse(
                        "",
                        "<PreferredSpokenLanguage>ZZZ</PreferredSpokenLanguage>"
                                + "<NoteAboutPatient>"
                                + narrative
                                + "</NoteAboutPatient>");
        demographics.prepare("run", 1, "unit", source, command);
        var details = captured(CdsDemographicNativeDto.class).details();
        assertThat(details.spokenLanguage()).isNull();
        assertThat(details.patientNote()).contains("complete original").doesNotContain("🩺");
        assertThat(fields.firstText(source, "NoteAboutPatient", 40000)).isEqualTo(narrative);
        assertThat(details.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains(
                        "CDS_SPOKEN_LANGUAGE_SOURCE_ONLY",
                        "CDS_PATIENT_NOTE_COMPLETE_TEXT_SOURCE_VIEW");
    }

    @Test
    void shouldChooseUnambiguousLatestRosterTransition_notFirstOrArbitraryHistoricalChartSnapshot()
            throws Exception {
        var source =
                parse(
                        "",
                        "<Enrolment>"
                                + enrollment("1", "2000-01-01", null)
                                + enrollment("0", "2000-01-01", "2001-02-03")
                                + enrollment("1", "2005-06-07", null)
                                + "</Enrolment>");
        demographics.prepare("run", 1, "unit", source, command);
        var details = captured(CdsDemographicNativeDto.class).details();
        assertThat(details.enrollmentHistoryCount()).isEqualTo(3);
        assertThat(details.roster().status()).isEqualTo("RO");
        assertThat(details.roster().date()).isEqualTo("2005-06-07");
        assertThat(details.roster().terminationDate()).isNull();
        assertThat(details.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_ENROLMENT_HISTORY_STRUCTURED_SOURCE_ONLY");
    }

    @Test
    void shouldMapAnEndedEnrolmentToNativeTerminatedState_withExactDates() throws Exception {
        demographics.prepare(
                "run",
                1,
                "unit",
                parse(
                        "",
                        "<Enrolment>"
                                + enrollment("0", "2000-01-01", "2001-02-03")
                                + "</Enrolment>"),
                command);
        var roster = captured(CdsDemographicNativeDto.class).details().roster();
        assertThat(roster.status()).isEqualTo("TE");
        assertThat(roster.date()).isEqualTo("2000-01-01");
        assertThat(roster.terminationDate()).isEqualTo("2001-02-03");
    }

    @Test
    void shouldRefuseToSelectAnAmbiguousLatestRoster_butAllowALaterUnambiguousTransition()
            throws Exception {
        String conflict =
                enrollment("1", "2000-01-01", null) + enrollment("0", "1999-01-01", "2000-01-01");
        demographics.prepare(
                "run", 1, "unit", parse("", "<Enrolment>" + conflict + "</Enrolment>"), command);
        var details = captured(CdsDemographicNativeDto.class).details();
        assertThat(details.roster()).isNull();
        assertThat(details.diagnostics())
                .extracting(CdsClinicalDiagnosticDto::code)
                .contains("CDS_ENROLMENT_CURRENT_REQUIRES_REVIEW");
        clearInvocations(preparation);
        demographics.prepare(
                "run",
                1,
                "unit",
                parse(
                        "",
                        "<Enrolment>"
                                + conflict
                                + enrollment("1", "2002-02-03", null)
                                + "</Enrolment>"),
                command);
        assertThat(captured(CdsDemographicNativeDto.class).details().roster().date())
                .isEqualTo("2002-02-03");
    }

    @Test
    void
            shouldRejectIncompleteOrConflictingRosterDatesDuringPreflight_insteadOfGuessingCurrentFacts()
                    throws Exception {
        for (String content :
                List.of(
                        "<Enrolment/>",
                        "<Enrolment>" + enrollment("0", "2000-01-01", null) + "</Enrolment>",
                        "<Enrolment>"
                                + enrollment("1", "2000-01-01", "2001-01-01")
                                + "</Enrolment>")) {
            var source = parse("", content);
            assertThatThrownBy(() -> demographics.prepare("run", 1, "unit", source, command))
                    .isInstanceOf(
                            io.github.carlos_emr.carlos.commn.model.CdsClinicalException.class);
        }
        verifyNoInteractions(preparation);
    }

    @Test
    void shouldPreserveLiteralPatientNoteFraming_withLegacyRawText() {
        String text = "Literal </unotes> & <tag> café 🩺";
        assertThat(
                        io.github.carlos_emr.carlos.commn.model.DemographicCust.patientNotesText(
                                io.github.carlos_emr.carlos.commn.model.DemographicCust
                                        .wrapPatientNotes(text)))
                .isEqualTo(text);
        assertThat(
                        io.github.carlos_emr.carlos.commn.model.DemographicCust.patientNotesText(
                                "legacy raw <text>"))
                .isEqualTo("legacy raw <text>");
        assertThat(io.github.carlos_emr.carlos.commn.model.DemographicCust.patientNotesText(null))
                .isEmpty();
    }

    private static String enrollment(String status, String start, String end) {
        return "<EnrolmentHistory><EnrollmentStatus>"
                + status
                + "</EnrollmentStatus>"
                + (start == null ? "" : "<EnrollmentDate>" + start + "</EnrollmentDate>")
                + (end == null
                        ? ""
                        : "<EnrollmentTerminationDate>" + end + "</EnrollmentTerminationDate>")
                + "</EnrolmentHistory>";
    }

    private CdsRecordDto corrected(CdsRecordDto raw, CdsFieldDto field, String replacement)
            throws Exception {
        Path value = raw.fieldsFile().getParent().resolve("replacement.utf8");
        Files.writeString(value, replacement);
        String replacementDigest =
                io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsPaths.hex(
                        java.security.MessageDigest.getInstance("SHA-256")
                                .digest(Files.readAllBytes(value)));
        var entry =
                java.util.Map.<String, Object>of(
                        "sourceXPath",
                        raw.sourceXPath() + "/" + field.path(),
                        "namespace",
                        field.namespace(),
                        "kind",
                        field.kind(),
                        "schemaType",
                        field.schemaType(),
                        "whitespace",
                        field.whitespace(),
                        "originalSha256",
                        field.sha256(),
                        "originalLength",
                        field.length(),
                        "replacementFile",
                        "replacement.utf8",
                        "replacementSha256",
                        replacementDigest,
                        "replacementBytes",
                        Files.size(value));
        byte[] document =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .writeValueAsBytes(
                                java.util.Map.of(
                                        "version",
                                        1,
                                        "acceptedXmlSha256",
                                        "d".repeat(64),
                                        "corrections",
                                        List.of(entry)));
        Path manifest = raw.fieldsFile().getParent().resolve("review.json");
        Files.write(manifest, document);
        return raw.withCorrections(
                new CdsCorrectionSetDto(
                        manifest,
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsPaths.hex(
                                java.security.MessageDigest.getInstance("SHA-256")
                                        .digest(document)),
                        "d".repeat(64)));
    }

    @Test
    void shouldKeepUnrepresentableExactNoteTimingInSourceCategory_withoutInventedInstant()
            throws Exception {
        java.util.TimeZone previous = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Toronto"));
            String lexical = "1500-01-01T00:00:00Z";
            var record =
                    section(
                            "ClinicalNotes",
                            "<MyClinicalNotesContent>Complete source note</MyClinicalNotesContent>"
                                    + "<EventDateTime><cdsd:FullDateTime>"
                                    + lexical
                                    + "</cdsd:FullDateTime></EventDateTime>");
            histories.prepare("run", 1, "unit", record, command);
            var dto = captured(CdsHistoryNativeDto.class);
            assertThat(dto.observationMillis()).isNull();
            assertThat(dto.content()).isEqualTo("Complete source note");
            assertThat(dto.diagnostics())
                    .extracting(CdsClinicalDiagnosticDto::code)
                    .contains("CDS_NOTE_NATIVE_TIMESTAMP_SOURCE_ONLY");
            assertThat(fields.firstToken(record, "EventDateTime/FullDateTime", 128))
                    .isEqualTo(lexical);
        } finally {
            java.util.TimeZone.setDefault(previous);
        }
    }

    @Test
    void shouldRetainTypedSourceForCutoverGapAppointment_withoutWrongNativeCalendarDay()
            throws Exception {
        java.util.TimeZone previous = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Toronto"));
            var record =
                    appointment(
                            "10:00:00",
                            "30",
                            "<cdsd:FullDate>1582-10-10</cdsd:FullDate>",
                            "<AppointmentNotes>Complete notes</AppointmentNotes>");
            appointments.prepare("run", 1, "unit", record, command);
            var dto = captured(CdsAppointmentNativeDto.class);
            assertThat(dto.representable()).isFalse();
            assertThat(dto.diagnostics())
                    .extracting(CdsClinicalDiagnosticDto::code)
                    .contains("CDS_APPOINTMENT_NATIVE_CALENDAR_SOURCE_ONLY");
            assertThat(fields.firstToken(record, "AppointmentDate/FullDate", 64))
                    .isEqualTo("1582-10-10");
        } finally {
            java.util.TimeZone.setDefault(previous);
        }
    }

    @Test
    void shouldRequirePreflightReviewForUnrepresentableDemographicDates_beforePreparingAnyWrite()
            throws Exception {
        var record = parse("", "", "", "<PersonStatusDate>1582-10-10</PersonStatusDate>");
        var error =
                catchThrowableOfType(
                        () -> demographics.validate(record, command),
                        io.github.carlos_emr.carlos.commn.model.CdsClinicalException.class);
        assertThat(error.code()).isEqualTo("CDS_NATIVE_DATE_REQUIRES_REVIEW");
        assertThat(error.field()).isEqualTo("PersonStatusDate");
        verifyNoInteractions(preparation);
        assertThat(fields.firstToken(record, "PersonStatusDate", 64)).isEqualTo("1582-10-10");
    }

    private <T> T captured(Class<T> type) throws Exception {
        var capture = ArgumentCaptor.forClass(Object.class);
        verify(preparation)
                .store(eq("run"), eq(1L), eq("unit"), anyString(), eq(command), capture.capture());
        return type.cast(capture.getValue());
    }

    private CdsRecordDto appointment(String time, String duration, String date, String notes)
            throws Exception {
        return appointment(time, duration, date, "", notes);
    }

    private CdsRecordDto appointment(
            String time, String duration, String date, String status, String notes)
            throws Exception {
        return section(
                "Appointments",
                "<AppointmentTime>"
                        + time
                        + "</AppointmentTime>"
                        + (duration == null ? "" : "<Duration>" + duration + "</Duration>")
                        + status
                        + "<AppointmentDate>"
                        + date
                        + "</AppointmentDate>"
                        + notes);
    }

    private CdsRecordDto section(String section, String contents) throws Exception {
        return parse("<" + section + ">" + contents + "</" + section + ">", "");
    }

    private CdsRecordDto parse(String extra, String demographicExtra) throws Exception {
        return parse(extra, demographicExtra, "", "");
    }

    private CdsRecordDto parse(
            String extra, String demographicExtra, String healthCard, String statusDate)
            throws Exception {
        return parse(extra, demographicExtra, healthCard, statusDate, "", "");
    }

    private CdsRecordDto parseWithNames(String legalOtherNames, String aliases) throws Exception {
        return parse("", "", "", "", legalOtherNames, aliases);
    }

    private String sourceMiddlePart(CdsRecordDto source, int occurrence) throws Exception {
        var value = new java.util.concurrent.atomic.AtomicReference<String>();
        fields.forEachField(
                source,
                field -> {
                    if (!field.path()
                            .equals("Names[1]/LegalName[1]/OtherName[" + occurrence + "]/Part[1]"))
                        return;
                    try {
                        value.set(fields.readLogicalText(source, field, 50));
                    } catch (java.io.IOException failure) {
                        throw new java.io.UncheckedIOException(failure);
                    }
                });
        return value.get();
    }

    private static String otherName(String part, String type, boolean typeFirst) {
        String value = "<cdsd:Part>" + part + "</cdsd:Part>";
        String kind = "<cdsd:PartType>" + type + "</cdsd:PartType>";
        return "<cdsd:OtherName>" + (typeFirst ? kind + value : value + kind) + "</cdsd:OtherName>";
    }

    private CdsRecordDto parse(
            String extra,
            String demographicExtra,
            String healthCard,
            String statusDate,
            String legalOtherNames,
            String aliases)
            throws Exception {
        int number = sequence.incrementAndGet();
        Path source = temporary.resolve("source-" + number + ".xml");
        String demographic =
                "<Demographics><Names><cdsd:LegalName"
                        + " namePurpose='L'><cdsd:FirstName><cdsd:Part>Import</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName><cdsd:LastName><cdsd:Part>Fixture</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>"
                        + legalOtherNames
                        + "</cdsd:LegalName>"
                        + aliases
                        + "</Names><DateOfBirth>1971-03-04</DateOfBirth>"
                        + healthCard
                        + "<Gender>F</Gender><UniqueVendorIdSequence>owned</UniqueVendorIdSequence>"
                        + demographicExtra
                        + personStatus
                        + statusDate
                        + "</Demographics>";
        Files.writeString(
                source,
                "<OmdCds xmlns='cds' xmlns:cdsd='cds_dt'><PatientRecord>"
                        + demographic
                        + extra
                        + "</PatientRecord></OmdCds>");
        List<CdsRecordDto> records = new ArrayList<>();
        new CdsXmlParser()
                .parse(
                        source,
                        temporary.resolve("spool-" + number),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        parsed = records;
        return records.get(records.size() - 1);
    }

    /** Every record of the patient file most recently parsed. */
    private List<CdsRecordDto> parsed = List.of();

    private CdsRecordDto firstParsed(String section) {
        return parsed.stream().filter(r -> r.section().equals(section)).findFirst().orElseThrow();
    }

    private static String address(String kind, String street, String city) {
        return "<Address addressType='"
                + kind
                + "'><cdsd:Structured><cdsd:Line1>"
                + street
                + "</cdsd:Line1><cdsd:City>"
                + city
                + "</cdsd:City><cdsd:CountrySubdivisionCode>CA-ON</cdsd:CountrySubdivisionCode></cdsd:Structured></Address>";
    }
}
