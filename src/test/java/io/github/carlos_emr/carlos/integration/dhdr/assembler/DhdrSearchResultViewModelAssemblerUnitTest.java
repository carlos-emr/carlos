/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAmount;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDispenseEvent;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDispenseEvent.DispenseStatus;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDispenseEvent.DrugIdentifierType;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDosage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDosage.DoseLimit;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEventDate;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrFrequency;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPharmacy;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPrescriber;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult.Truncation;
import io.github.carlos_emr.carlos.integration.dhdr.dto.EmrMedicationRecord;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrEmrMedicationLoader;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrPatientIdentityLoader;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventPatient;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventRow;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.EmrMedicationRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * What the DHDR page shows for a search answer: the notice each outcome gives (with the wording
 * the conformance specification mandates where it mandates one), the identity comparison, the
 * drug and pharmacy-service lists, their filters and the CARLOS prescriptions beside them.
 * Every patient, prescriber and pharmacy here is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrSearchResultViewModelAssemblerUnitTest {

    private static final int DEMO = 123;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Instant AT = Instant.parse("2026-12-08T15:30:00Z");
    private static final ResourceBundle EN = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);
    private static final String PHYSICIANS =
            "https://ehealthontario.ca/fhir/NamingSystem/ca-on-license-physician";

    private static final DhdrPatientIdentity CHART = new DhdrPatientIdentity(List.of("FAKE-Ada"), "FAKE-Tester",
            "9999999999", "female", LocalDate.of(1980, 2, 29));

    private final DhdrPatientIdentityLoader identityLoader = mock(DhdrPatientIdentityLoader.class);
    private final DhdrEmrMedicationLoader medicationLoader = mock(DhdrEmrMedicationLoader.class);
    private final DhdrSearchResultViewModelAssembler assembler =
            new DhdrSearchResultViewModelAssembler(identityLoader, medicationLoader);

    private static DhdrSearchResult result(DhdrSearchOutcome outcome, List<DhdrDispenseEvent> events,
                                           List<DhdrOutcomeIssue> issues, Truncation truncation,
                                           boolean connectUnasked, Long transactionId) {
        return new DhdrSearchResult(outcome, DhdrSearchPeriod.daysBack(120), TODAY.minusDays(120), null, events,
                null, issues, truncation, List.of(DhdrPatientIdentity.Item.HEALTH_CARD_NUMBER),
                List.of("ENDPOINT_VALUE"), List.of("DAYS_INVALID"), null, null, connectUnasked, 418, "REF-1",
                transactionId, "FAKE Clinic", AT, "token-1");
    }

    private static DhdrSearchResult result(DhdrSearchOutcome outcome) {
        return result(outcome, List.of(), List.of(), Truncation.NONE, false, 77L);
    }

    private DhdrSearchResultViewModel assemble(DhdrSearchResult result) {
        return assembler.assemble(result, DEMO, EN, ZoneOffset.UTC, TODAY);
    }

    private static DhdrEventDate day(LocalDate date) {
        return new DhdrEventDate(date, date.toString(), date.toEpochDay());
    }

    private static DhdrDispenseEvent drug(String name, String prescriberLast, LocalDate dispensed) {
        return DhdrDispenseEvent.builder()
                .genericName(name)
                .dispensed(dispensed == null ? null : day(dispensed))
                .prescriber(prescriberLast == null ? null
                        : new DhdrPrescriber("Test", prescriberLast, null, null, null))
                .patient(CHART)
                .build();
    }

    private static DhdrDispenseEvent withStatus(String name, DispenseStatus status, boolean service) {
        return DhdrDispenseEvent.builder().genericName(name).pharmacyService(service).status(status)
                .patient(CHART).build();
    }

    private static DhdrDispenseEvent service() {
        return DhdrDispenseEvent.builder()
                .pharmacyService(true)
                .category("service")
                .serviceType("FAKE-Review")
                .serviceDescription("FAKE medication review")
                .dispensed(day(LocalDate.of(2026, 10, 2)))
                .patient(CHART)
                .build();
    }

    @Test
    @DisplayName("should list drugs and pharmacy services apart, with no notice, for results")
    void shouldSplitEvents_forResults() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        when(medicationLoader.load(DEMO)).thenReturn(List.of());

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS,
                List.of(drug("FAKE-amoxicillin", "FAKE-Doctor", LocalDate.of(2026, 11, 1)), service()),
                List.of(), Truncation.NONE, false, 77L));

        assertThat(view.outcome()).isEqualTo("RESULTS");
        assertThat(view.status()).isEqualTo("SUCCESS");
        assertThat(view.notices()).isEmpty();
        assertThat(view.drugEvents()).extracting(DhdrEventRow::genericName).containsExactly("FAKE-amoxicillin");
        assertThat(view.serviceEvents()).extracting(DhdrEventRow::serviceType).containsExactly("FAKE-Review");
        assertThat(view.serviceEvents().get(0).category()).isEmpty();
        assertThat(view.serviceEvents().get(0).genericSort()).isEqualTo("fake medication review");
        assertThat(view.drugTotal()).isEqualTo(1);
        assertThat(view.serviceTotal()).isEqualTo(1);
        assertThat(view.printToken()).isEqualTo("token-1");
        assertThat(view.searchRef()).isEmpty();
        assertThat(view.organisationName()).isEqualTo("FAKE Clinic");
        assertThat(view.searchedAt()).isEqualTo("2026-12-08 15:30");
        assertThat(view.periodMode()).isEqualTo("DAYS_BACK");
        assertThat(view.periodDays()).isEqualTo(120);
        assertThat(view.periodFrom()).isEqualTo("2026-08-10");
        assertThat(view.periodTo()).isEqualTo("2026-12-08");
        assertThat(view.periodText()).isEqualTo("Last 120 days (2026-08-10 to 2026-12-08)");
        verify(identityLoader).load(DEMO);
        verify(medicationLoader).load(DEMO);
    }

    @Test
    @DisplayName("should mark reversed and uncompleted events, leave them out of the totals and say so")
    void shouldMarkAndNotCount_forReversedDispense() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        LocalDate day = LocalDate.of(2026, 11, 1);
        List<DhdrDispenseEvent> events = List.of(
                withStatus("FAKE-reversed", DispenseStatus.REVERSED, false),
                withStatus("FAKE-completed", DispenseStatus.COMPLETED, false),
                withStatus("FAKE-stopped", DispenseStatus.NOT_COMPLETED, false),
                drug("FAKE-no-status", null, day),
                withStatus("FAKE-service", DispenseStatus.REVERSED, true));

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS, events, List.of(),
                Truncation.NONE, false, 77L));

        assertThat(view.drugEvents()).extracting(DhdrEventRow::genericName).containsExactly(
                "FAKE-reversed", "FAKE-completed", "FAKE-stopped", "FAKE-no-status");
        assertThat(view.drugEvents()).extracting(DhdrEventRow::status).containsExactly(
                "Reversed (entered in error)", "", "Not completed", "Status not given");
        assertThat(view.drugEvents()).extracting(DhdrEventRow::notCompleted)
                .containsExactly(true, false, true, false);
        assertThat(view.serviceEvents()).singleElement().extracting(DhdrEventRow::notCompleted).isEqualTo(true);
        assertThat(view.drugTotal()).isEqualTo(2);
        assertThat(view.serviceTotal()).isZero();
        assertThat(view.notices()).singleElement().satisfies(notice -> {
            assertThat(notice.kind()).isEqualTo("NOT_COMPLETED");
            assertThat(notice.level()).isEqualTo(DhdrNotice.WARNING);
            assertThat(notice.text()).startsWith("Reversed or not completed: 3.");
        });
    }

    @Test
    @DisplayName("should word the marks of an event that did not take place in every language CARLOS ships")
    void shouldWordStatusMarks_inEveryLanguage() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
            for (String key : List.of("label.status.REVERSED", "label.status.NOT_COMPLETED", "label.status.NOT_GIVEN",
                    "label.notCounted", "col.status", "msg.notCompleted", "print.notCounted")) {
                assertThat(bundle.containsKey("dhdr.history." + key)).as("%s in %s", key, locale).isTrue();
            }
        }
    }

    @ParameterizedTest
    @EnumSource(DhdrSearchOutcome.class)
    @DisplayName("should word every outcome's notice from the bundle, never with a bare key")
    void shouldWordEveryNotice_forEachOutcome(DhdrSearchOutcome outcome) {
        when(identityLoader.load(anyInt())).thenReturn(Optional.empty());

        DhdrSearchResultViewModel view = assemble(result(outcome));

        if (outcome == DhdrSearchOutcome.RESULTS) {
            assertThat(view.notices()).isEmpty();
            return;
        }
        assertThat(view.notices()).hasSize(1);
        DhdrNotice notice = view.notices().get(0);
        assertThat(notice.kind()).isEqualTo(outcome.name());
        assertThat(notice.level()).isIn(DhdrNotice.DANGER, DhdrNotice.WARNING, DhdrNotice.INFO);
        assertThat(notice.text()).isNotBlank().doesNotContain("dhdr.history.").doesNotContain("{0}");
        assertThat(notice.items()).allSatisfy(item -> assertThat(item).doesNotContain("dhdr.history."));
        assertThat(notice.at()).isEqualTo("2026-12-08 15:30");
    }

    @ParameterizedTest
    @EnumSource(value = Truncation.class, names = "NONE", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("should word why a list is partial in every language CARLOS ships, never with a bare key")
    void shouldWordPartialReason_forEachTruncation(Truncation truncation) {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
            assertThat(bundle.containsKey("dhdr.history.msg.partial." + truncation.name()))
                    .as("%s in %s", truncation, locale).isTrue();
        }

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS, List.of(), List.of(),
                truncation, false, 77L));

        DhdrNotice partial = view.notices().stream().filter(notice -> "PARTIAL".equals(notice.kind()))
                .findFirst().orElseThrow();
        assertThat(partial.items()).singleElement().asString().isNotBlank().doesNotContain("dhdr.history.");
    }

    @Test
    @DisplayName("should add that recent events may be missing when DHDR was not asked for them first")
    void shouldWarnRecentMayBeMissing_whenPartialAndUnordered() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            assertThat(ResourceBundle.getBundle("oscarResources", locale)
                    .containsKey("dhdr.history.msg.partial.unordered")).as("%s", locale).isTrue();
        }
        DhdrSearchResult ordered = result(DhdrSearchOutcome.RESULTS, List.of(), List.of(),
                Truncation.EVENT_LIMIT, false, 77L);
        DhdrSearchResult unordered = new DhdrSearchResult(ordered.outcome(), ordered.period(), ordered.from(),
                ordered.to(), ordered.events(), ordered.dhdrPatient(), ordered.issues(),
                ordered.truncation(), ordered.missingPatientItems(), ordered.missingSetup(),
                ordered.invalidFields(), ordered.pageFailure(), ordered.reasonCode(), ordered.connectUnasked(),
                ordered.httpStatus(), ordered.supportRef(), ordered.transactionId(), ordered.organisationName(),
                ordered.completedAt(), ordered.printToken(), false, 0);

        DhdrNotice partial = assemble(unordered).notices().stream()
                .filter(notice -> "PARTIAL".equals(notice.kind())).findFirst().orElseThrow();

        assertThat(partial.items()).hasSize(2);
        assertThat(partial.items().get(1)).contains("most recent").doesNotContain("dhdr.history.");
        assertThat(unordered.withPrintToken("token-2").newestFirst()).isFalse();
        assertThat(assemble(ordered).notices()).filteredOn(notice -> "PARTIAL".equals(notice.kind()))
                .singleElement().extracting(DhdrNotice::items).asList().hasSize(1);
    }

    @Test
    @DisplayName("should show a consent block as an ordinary issue when the search ended with another outcome")
    void shouldShowConsentBlockAsIssue_whenOutcomeIsNotConsentBlocked() {
        DhdrOutcomeIssue block = new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.CONSENT_BLOCK, "error",
                "suppressed", "ERR_CONSENT", "FAKE consent text from DHDR");

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.NOT_AVAILABLE, List.of(),
                List.of(block), Truncation.NONE, false, 77L));

        assertThat(view.notices()).extracting(DhdrNotice::kind).containsExactly("NOT_AVAILABLE", "ISSUE");
        assertThat(view.notices().get(1).text()).isEqualTo("FAKE consent text from DHDR");
        assertThat(view.consentBlocked()).isFalse();
    }

    @Test
    @DisplayName("should use the mandated wording when DHDR holds no records")
    void shouldUseMandatedWording_forNoRecords() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());

        DhdrNotice notice = assemble(result(DhdrSearchOutcome.NO_RECORDS)).notices().get(0);

        assertThat(notice.text()).isEqualTo(DhdrMessages.NO_RECORDS);
        assertThat(notice.level()).isEqualTo(DhdrNotice.INFO);
        assertThat(notice.actions()).isEmpty();
    }

    @Test
    @DisplayName("should give the mandated consent wording, its code and a search reference once, when blocked")
    void shouldCarryConsentBlock_inOneNotice() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        DhdrOutcomeIssue block = new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.CONSENT_BLOCK, "warning",
                "suppressed", "ERR_CONSENT", "FAKE text from DHDR");

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.CONSENT_BLOCKED, List.of(),
                List.of(block), Truncation.NONE, false, 77L));

        assertThat(view.notices()).hasSize(1);
        assertThat(view.notices().get(0).text()).isEqualTo(DhdrMessages.CONSENT_BLOCKED);
        assertThat(view.notices().get(0).code()).isEqualTo("ERR_CONSENT");
        assertThat(view.notices().get(0).supportRef()).isEqualTo("REF-1");
        assertThat(view.consentBlocked()).isTrue();
        assertThat(view.searchRef()).isEqualTo("77");
        verify(identityLoader).load(DEMO);
        verify(medicationLoader, never()).load(anyInt());
    }

    @Test
    @DisplayName("should show the events sent with a consent block as partial, beside the CARLOS medicines")
    void shouldShowUnblockedEvents_withConsentBlock() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.of(CHART));
        DhdrOutcomeIssue block = new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.CONSENT_BLOCK, "warning",
                "suppressed", "CONSENT_EXISTS", "FAKE text from DHDR");
        DhdrSearchResult result = result(DhdrSearchOutcome.CONSENT_BLOCKED,
                List.of(drug("FAKE-shown", null, TODAY), withStatus("FAKE-reversed", DispenseStatus.REVERSED, false)),
                List.of(block), Truncation.NONE, false, 77L);

        DhdrSearchResultViewModel view = assemble(result);

        verify(medicationLoader).load(DEMO);
        assertThat(view.notices()).extracting(DhdrNotice::kind)
                .containsExactly("CONSENT_BLOCKED", "BLOCKED_PARTIAL", "NOT_COMPLETED");
        assertThat(view.notices().get(0).text()).isEqualTo(DhdrMessages.CONSENT_BLOCKED);
        assertThat(view.notices().get(1).text()).isEqualTo("Partial results: some records are blocked by the patient "
                + "and are not shown. Events shown: 2.");
        assertThat(view.notices().get(1).level()).isEqualTo(DhdrNotice.WARNING);
        assertThat(view.drugEvents()).hasSize(2);
        assertThat(view.consentBlocked()).isTrue();
        for (Locale locale : List.of(Locale.FRENCH, Locale.of("es"), Locale.of("pl"), Locale.of("pt", "BR"))) {
            assertThat(assembler.assemble(result, DEMO, ResourceBundle.getBundle("oscarResources", locale),
                    ZoneOffset.UTC, TODAY).notices().get(1).text()).as("%s", locale)
                    .contains("2").doesNotContain("{0}", "dhdr.history.", "Partial results");
        }
    }

    @Test
    @DisplayName("should keep the CARLOS identity but read no CARLOS medicines when the search was not answered")
    void shouldLoadOnlyIdentity_whenSearchFailed() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.of(new DhdrPatientIdentity(List.of("FAKEJANE"),
                "FAKESMITH", "0000000000", "F", LocalDate.of(1980, 1, 2))));

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.NOT_RESPONDING));

        verify(identityLoader).load(DEMO);
        verifyNoInteractions(medicationLoader);
        assertThat(view.identity().items()).extracting(DhdrIdentityComparison.Item::state)
                .containsOnly(DhdrIdentityComparison.State.NOT_SEARCHED);
        assertThat(view.identity().items()).extracting(DhdrIdentityComparison.Item::emr)
                .contains("FAKEJANE", "FAKESMITH");
        assertThat(view.emrMedications()).isEmpty();
        assertThat(view.notices().get(0).level()).isEqualTo(DhdrNotice.DANGER);
        assertThat(view.notices().get(0).actions()).containsExactly(DhdrSearchResultViewModelAssembler.TRY_AGAIN);
        assertThat(view.notices().get(0).supportRef()).isEqualTo("REF-1");
        assertThat(view.searchRef()).isEmpty();
    }

    @Test
    @DisplayName("should put the HTTP status in the unexpected-status notice")
    void shouldShowStatus_forUnexpectedStatus() {
        assertThat(assemble(result(DhdrSearchOutcome.UNEXPECTED_STATUS)).notices().get(0).text()).contains("(418)");
    }

    @Test
    @DisplayName("should send the user to the health card number, not to the settings, when the patient is unknown")
    void shouldAskToCheckCardNumber_whenPatientNotFound() {
        DhdrNotice notice = assemble(result(DhdrSearchOutcome.PATIENT_NOT_FOUND)).notices().get(0);

        assertThat(notice.text()).contains("could not find this patient").contains("health card number")
                .doesNotContain("settings");
        assertThat(notice.level()).isEqualTo(DhdrNotice.WARNING);
        assertThat(notice.supportRef()).isEqualTo("REF-1");
        assertThat(notice.actions()).containsExactly(DhdrSearchResultViewModelAssembler.TRY_AGAIN);
        for (Locale locale : List.of(Locale.FRENCH, Locale.of("es"), Locale.of("pl"), Locale.of("pt", "BR"))) {
            assertThat(ResourceBundle.getBundle("oscarResources", locale)
                    .getString("dhdr.history.msg.PATIENT_NOT_FOUND")).as("%s", locale).isNotEqualTo(notice.text());
        }
    }

    @Test
    @DisplayName("should offer to connect, and to connect unasked only on a reconnect outcome")
    void shouldOfferConnect_forReconnectOutcomes() {
        DhdrSearchResultViewModel connect = assemble(result(DhdrSearchOutcome.CONNECT_REQUIRED, List.of(), List.of(),
                Truncation.NONE, true, null));
        DhdrSearchResultViewModel unauthorized = assemble(result(DhdrSearchOutcome.UNAUTHORIZED, List.of(), List.of(),
                Truncation.NONE, false, null));
        DhdrSearchResultViewModel busy = assemble(result(DhdrSearchOutcome.BUSY, List.of(), List.of(),
                Truncation.NONE, true, null));

        assertThat(connect.connectRequired()).isTrue();
        assertThat(connect.connectUnasked()).isTrue();
        assertThat(connect.notices().get(0).actions()).containsExactly(DhdrSearchResultViewModelAssembler.CONNECT);
        assertThat(unauthorized.connectRequired()).isTrue();
        assertThat(unauthorized.connectUnasked()).isFalse();
        assertThat(busy.connectRequired()).isFalse();
        assertThat(busy.connectUnasked()).isFalse();
    }

    @Test
    @DisplayName("should send the user to choose an organisation while the authority is pending")
    void shouldOfferOrganisation_whenAuthorityPending() {
        assertThat(assemble(result(DhdrSearchOutcome.AUTHORITY_PENDING)).notices().get(0).actions())
                .containsExactly(DhdrSearchResultViewModelAssembler.PICK_ORGANISATION);
    }

    @Test
    @DisplayName("should list what is missing for the patient, the setup and the request")
    void shouldListItems_forNotSentOutcomes() {
        assertThat(assemble(result(DhdrSearchOutcome.MISSING_PATIENT_DATA)).notices().get(0).items())
                .containsExactly("Health card number");
        assertThat(assemble(result(DhdrSearchOutcome.NOT_SET_UP)).notices().get(0).items())
                .containsExactly("The DHDR endpoint value");
        DhdrSearchResultViewModel invalid = assemble(DhdrSearchResult.invalidRequest(List.of("DAYS_INVALID"), AT));
        assertThat(invalid.notices().get(0).items()).containsExactly("Enter the number of days as a whole number.");
        assertThat(invalid.invalidFields()).containsExactly("DAYS_INVALID");
        assertThat(invalid.status()).isEqualTo("NOT_SENT");
        assertThat(invalid.periodText()).isEmpty();
    }

    @Test
    @DisplayName("should name the setup reason when no setup item is listed")
    void shouldUseReasonCode_whenNoSetupItems() {
        DhdrSearchResult result = new DhdrSearchResult(DhdrSearchOutcome.NOT_SET_UP, null, null, null, List.of(),
                null, List.of(), Truncation.NONE, List.of(), List.of(), List.of(), null, "ISSUER_MISSING",
                false, null, null, null, null, AT, null);

        assertThat(assemble(result).notices().get(0).items()).containsExactly("The FHIR issuer in the ONE ID toolbar");
    }

    @Test
    @DisplayName("should warn of a partial list and of records for different patients")
    void shouldWarn_forPartialAndPatientsDiffer() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.of(CHART));
        DhdrPatientIdentity other = new DhdrPatientIdentity(List.of("FAKE-Beth"), "FAKE-Other", "8888888888",
                "female", LocalDate.of(1980, 2, 29));

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS,
                List.of(sentFor(other)), List.of(), Truncation.EVENT_LIMIT, false, null));

        assertThat(view.partial()).isTrue();
        assertThat(view.notices()).extracting(DhdrNotice::kind).containsExactly("PARTIAL", "PATIENTS_DIFFER");
        assertThat(view.notices().get(0).text()).startsWith("Partial results: 1 events");
        assertThat(view.notices().get(0).items()).containsExactly("The limit on events per search was reached.");
        assertThat(view.notices().get(1).level()).isEqualTo(DhdrNotice.DANGER);
    }

    private static DhdrDispenseEvent sentFor(DhdrPatientIdentity patient) {
        return DhdrDispenseEvent.builder().genericName("FAKE-a").patient(patient).build();
    }

    private static List<String> marked(DhdrEventRow row) {
        return row.patient().items().stream().filter(item -> !item.mark().isEmpty())
                .map(item -> item.label() + "=" + item.value() + " " + item.mark()).toList();
    }

    @Test
    @DisplayName("should show whose record each event is when it is not the chart's patient's")
    void shouldFlagEachEvent_whosePatientDiffersFromChart() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.of(CHART));
        LocalDate born = CHART.birthDate();
        List<DhdrDispenseEvent> events = List.of(
                sentFor(new DhdrPatientIdentity(List.of("fake-ada", "FAKE-May"), "FAKE-TESTER", "9999999999AB",
                        "female", born)),
                sentFor(new DhdrPatientIdentity(List.of("FAKE-Beth"), "FAKE-Tester", "8888888888", "male",
                        LocalDate.of(1990, 1, 2))),
                sentFor(new DhdrPatientIdentity(List.of("FAKE-Ada"), "FAKE-Testor", "9999999999", "female", born)),
                sentFor(new DhdrPatientIdentity(List.of("FAKE-Ada"), "FAKE-Tester", "9999999999", null, born)),
                sentFor(null));

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS, events, List.of(),
                Truncation.NONE, false, null));

        List<DhdrEventRow> rows = view.drugEvents();
        assertThat(rows).hasSize(5);
        assertThat(view.drugTotal()).isEqualTo(5);
        assertThat(rows.get(0).patient()).as("a middle name alone").isNull();
        assertThat(rows.get(1).patient().level()).isEqualTo(DhdrNotice.DANGER);
        assertThat(rows.get(1).patient().items()).extracting(DhdrEventPatient.Item::value)
                .containsExactly("FAKE-Beth", "FAKE-Tester", "8888888888", "Male", "1990-01-02");
        assertThat(marked(rows.get(1))).containsExactly("First name=FAKE-Beth Does not match",
                "Health card number=8888888888 Does not match", "Gender=Male Does not match",
                "Date of birth=1990-01-02 Does not match");
        assertThat(rows.get(2).patient().level()).isEqualTo(DhdrNotice.WARNING);
        assertThat(marked(rows.get(2))).containsExactly("Last name=FAKE-Testor Does not match");
        assertThat(rows.get(2).patient().text()).isNotEqualTo(rows.get(1).patient().text());
        assertThat(marked(rows.get(3))).containsExactly("Gender= Missing");
        assertThat(rows.get(4).patient().level()).isEqualTo(DhdrNotice.WARNING);
        assertThat(rows.get(4).patient().items()).isEmpty();
        assertThat(rows.get(4).patient().text()).isEqualTo("DHDR sent no patient with this event.");
        assertThat(view.notices()).extracting(DhdrNotice::kind)
                .containsExactly("PATIENTS_DIFFER", "PATIENT_DETAILS_DIFFER", "PATIENT_NOT_GIVEN");
        assertThat(view.notices()).extracting(DhdrNotice::level)
                .containsExactly(DhdrNotice.DANGER, DhdrNotice.WARNING, DhdrNotice.WARNING);
        assertThat(view.notices().get(0).text()).contains(": 1.").contains("another person");
        assertThat(view.notices().get(1).text()).contains(": 2.").doesNotContain("another person");
        assertThat(view.notices().get(2).text()).contains(": 1.");
    }

    @Test
    @DisplayName("should not flag an event for a value CARLOS itself lacks")
    void shouldNotFlagEvent_whenChartLacksValue() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.of(new DhdrPatientIdentity(CHART.givenNames(),
                CHART.familyName(), CHART.healthCardNumber(), null, CHART.birthDate())));

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS, List.of(sentFor(CHART)),
                List.of(), Truncation.NONE, false, null));

        assertThat(view.drugEvents().get(0).patient()).isNull();
        assertThat(view.notices()).isEmpty();
    }

    @Test
    @DisplayName("should word every patient notice and mark in every language")
    void shouldWordPatientMarks_inEveryLanguage() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.of(CHART));
        DhdrPatientIdentity respelled = new DhdrPatientIdentity(CHART.givenNames(), "FAKE-Testor",
                CHART.healthCardNumber(), "female", CHART.birthDate());
        DhdrPatientIdentity other = new DhdrPatientIdentity(CHART.givenNames(), "FAKE-Tester", "8888888888",
                "female", CHART.birthDate());
        DhdrSearchResult search = result(DhdrSearchOutcome.RESULTS,
                List.of(sentFor(other), sentFor(respelled), sentFor(null)), List.of(), Truncation.NONE, false, null);

        for (Locale locale : List.of(Locale.FRENCH, Locale.of("es"), Locale.of("pl"), Locale.of("pt", "BR"))) {
            DhdrSearchResultViewModel view = assembler.assemble(search, DEMO,
                    ResourceBundle.getBundle("oscarResources", locale), ZoneOffset.UTC, TODAY);
            assertThat(view.notices()).as("%s", locale).hasSize(3).extracting(DhdrNotice::text)
                    .allSatisfy(text -> assertThat(text).contains(": 1.").doesNotContain("dhdr.", "{0}", "Events"));
            assertThat(view.drugEvents()).as("%s", locale).extracting(row -> row.patient().text())
                    .doesNotHaveDuplicates()
                    .allSatisfy(text -> assertThat(text).isNotBlank().doesNotContain("dhdr.", "event."));
        }
    }

    @Test
    @DisplayName("should say in every language how many returned records could not be read, beside the events that were")
    void shouldWarnOfUnreadRecords_inEveryLanguage() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        DhdrSearchResult read = result(DhdrSearchOutcome.RESULTS, List.of(drug("FAKE-a", null, null)), List.of(),
                Truncation.NONE, false, null);

        for (Locale locale : List.of(Locale.ENGLISH, Locale.FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
            assertThat(assembler.assemble(unread(read, 2), DEMO, bundle, ZoneOffset.UTC, TODAY).notices())
                    .as("%s", locale).singleElement().satisfies(notice -> {
                        assertThat(notice.kind()).isEqualTo("UNREAD_RECORDS");
                        assertThat(notice.level()).isEqualTo(DhdrNotice.WARNING);
                        assertThat(notice.text()).contains("2").doesNotContain("{0}", "dhdr.history.");
                    });
        }
        assertThat(assemble(unread(read, 2)).notices().get(0).text()).isEqualTo(
                "Records DHDR returned that CARLOS could not read: 2. This list may be missing events.");
        assertThat(assemble(unread(read, 0)).notices()).isEmpty();
        // An answer with nothing readable has its own notice, which already says so.
        assertThat(assemble(unread(result(DhdrSearchOutcome.UNREADABLE_RESPONSE), 2)).notices())
                .extracting(DhdrNotice::kind).containsExactly("UNREADABLE_RESPONSE");
    }

    private static DhdrSearchResult unread(DhdrSearchResult result, int unreadEntries) {
        return new DhdrSearchResult(result.outcome(), result.period(), result.from(), result.to(), result.events(),
                result.dhdrPatient(), result.issues(), result.truncation(),
                result.missingPatientItems(), result.missingSetup(), result.invalidFields(), result.pageFailure(),
                result.reasonCode(), result.connectUnasked(), result.httpStatus(), result.supportRef(),
                result.transactionId(), result.organisationName(), result.completedAt(), result.printToken(),
                result.newestFirst(), unreadEntries);
    }

    @Test
    @DisplayName("should show each other message from DHDR at its own level")
    void shouldShowIssues_atTheirLevel() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        List<DhdrOutcomeIssue> issues = List.of(
                new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.OTHER, "error", "processing", " ERR-9 ", " FAKE failure "),
                new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.TEMPORARY_UNBLOCK, "information", "informational", null, null),
                new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.OTHER, "warning", "business-rule", null, " "),
                new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.OTHER, "information", null, null, "FAKE note"));

        List<DhdrNotice> notices = assemble(result(DhdrSearchOutcome.RESULTS, List.of(), issues, Truncation.NONE,
                false, null)).notices();

        assertThat(notices).extracting(DhdrNotice::kind)
                .containsExactly("ISSUE", "TEMPORARY_UNBLOCK", "ISSUE", "ISSUE");
        assertThat(notices).extracting(DhdrNotice::level)
                .containsExactly(DhdrNotice.DANGER, DhdrNotice.INFO, DhdrNotice.WARNING, DhdrNotice.INFO);
        assertThat(notices.get(0).text()).isEqualTo("FAKE failure");
        assertThat(notices.get(0).code()).isEqualTo("ERR-9");
        assertThat(notices.get(1).text()).isEqualTo("A temporary consent unblock is in effect for this patient.");
        assertThat(notices.get(2).text()).isEqualTo("DHDR returned a message without a description.");
        assertThat(notices.get(2).code()).isEqualTo("business-rule");
    }

    @Test
    @DisplayName("should keep each dosage instruction's dose, frequency and directions in the same position")
    void shouldPairDosageColumns_forSeveralInstructions() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        DhdrFrequency daily = new DhdrFrequency(1, null, BigDecimal.ONE, null, "d", "QD");
        DhdrFrequency twice = new DhdrFrequency(2, null, BigDecimal.ONE, null, "d", "BID");
        DhdrDispenseEvent doseThenFrequency = DhdrDispenseEvent.builder().genericName("FAKEDRUGINE")
                .dosages(List.of(new DhdrDosage("1 TAB", null, null), new DhdrDosage(null, daily, null)))
                .build();
        DhdrDispenseEvent sameDoseTwoFrequencies = DhdrDispenseEvent.builder().genericName("FAKEDRUGINE")
                .dosages(List.of(new DhdrDosage("1 TAB", daily, null), new DhdrDosage("1 TAB", twice, null)))
                .build();

        List<DhdrEventRow> rows = assemble(result(DhdrSearchOutcome.RESULTS,
                List.of(doseThenFrequency, sameDoseTwoFrequencies), List.of(), Truncation.NONE, false, null))
                .drugEvents();

        assertThat(rows.get(0).dose()).isEqualTo("1 TAB; \u2014");
        assertThat(rows.get(0).frequency()).isEqualTo("\u2014; once per day (QD)");
        assertThat(rows.get(0).instructions()).isEmpty();
        assertThat(rows.get(1).dose()).isEqualTo("1 TAB; 1 TAB");
        assertThat(rows.get(1).frequency()).isEqualTo("once per day (QD); 2 times per day (BID)");
    }

    private DhdrEventRow rowOf(ResourceBundle bundle, DhdrDosage... dosages) {
        return assembler.assemble(result(DhdrSearchOutcome.RESULTS,
                List.of(DhdrDispenseEvent.builder().genericName("FAKEDRUGINE").dosages(List.of(dosages)).build()),
                List.of(), Truncation.NONE, false, null), DEMO, bundle, ZoneOffset.UTC, TODAY)
                .drugEvents().get(0);
    }

    @Test
    @DisplayName("should word a single dose limit as a limit, and add the maximum dose")
    void shouldWordDoseLimit_andMaximumDose() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        DhdrDosage upTo = new DhdrDosage("4 tablet", DoseLimit.UP_TO, "8 tablet / 1 day", null, false, null, null, null, null);

        assertThat(rowOf(EN, upTo).dose()).isEqualTo("up to 4 tablet, maximum 8 tablet / 1 day");
        assertThat(rowOf(EN, new DhdrDosage("1 tablet", DoseLimit.AT_LEAST, null, null, false, null, null, null, null))
                .dose())
                .isEqualTo("at least 1 tablet");
        assertThat(rowOf(EN, new DhdrDosage(null, null, "3 g / 24 hours", null, false, null, null, null, null)).dose())
                .isEqualTo("maximum 3 g / 24 hours");
        for (Locale locale : List.of(Locale.FRENCH, Locale.of("es"), Locale.of("pl"), Locale.of("pt", "BR"))) {
            assertThat(rowOf(ResourceBundle.getBundle("oscarResources", locale), upTo).dose()).as("%s", locale)
                    .contains("4 tablet", "8 tablet / 1 day").doesNotContain("up to", "dhdr.", "{0}");
        }
    }

    @Test
    @DisplayName("should add the instructions DHDR sends beside the directions, once")
    void shouldAddAdditionalInstructions_toDirections() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());

        assertThat(rowOf(EN, new DhdrDosage(null, null, null, null, false, null, " FAKE take daily ",
                List.of("FAKE with food", "FAKE no alcohol"), null)).instructions())
                .isEqualTo("FAKE take daily (FAKE with food, FAKE no alcohol)");
        assertThat(rowOf(EN, new DhdrDosage(null, null, null, null, false, null, "FAKE take daily, fake WITH food",
                List.of("FAKE with food"), null)).instructions()).isEqualTo("FAKE take daily, fake WITH food");
        assertThat(rowOf(EN, new DhdrDosage(null, null, null, null, false, null, null, List.of("FAKE with food"), null))
                .instructions())
                .isEqualTo("FAKE with food");
    }

    private static DhdrDosage asNeeded(DhdrFrequency frequency, String text, String patientInstruction) {
        return new DhdrDosage(null, null, null, frequency, true, " FAKE oral ", text, null, patientInstruction);
    }

    @Test
    @DisplayName("should mark an as-needed drug in its frequency, and show the route")
    void shouldMarkAsNeeded_inFrequency() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        DhdrFrequency everyFour = new DhdrFrequency(1, null, new BigDecimal("4"), new BigDecimal("6"), "h", null);

        DhdrEventRow row = rowOf(EN, asNeeded(everyFour, "FAKE take 2 every 4 to 6 hours", null));

        assertThat(row.frequency()).isEqualTo("once per 4-6 hours, as needed");
        assertThat(row.route()).isEqualTo("FAKE oral");
        assertThat(rowOf(EN, asNeeded(null, null, null)).frequency()).isEqualTo("as needed");
        assertThat(rowOf(EN, new DhdrDosage("1 TAB", everyFour, null)).frequency()).isEqualTo("once per 4-6 hours");
        for (Locale locale : List.of(Locale.FRENCH, Locale.of("es"), Locale.of("pl"), Locale.of("pt", "BR"))) {
            assertThat(rowOf(ResourceBundle.getBundle("oscarResources", locale), asNeeded(null, null, null))
                    .frequency()).as("%s", locale).isNotEmpty().doesNotContain("needed", "dhdr.");
        }
    }

    @Test
    @DisplayName("should show the instruction for the patient only when it differs from the directions")
    void shouldShowPatientInstruction_whenItDiffers() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());

        assertThat(rowOf(EN, asNeeded(null, "FAKE take 2 tablets", "FAKE with food")).patientInstruction())
                .isEqualTo("FAKE with food");
        assertThat(rowOf(EN, asNeeded(null, "FAKE take  2 tablets", " fake take 2 TABLETS ")).patientInstruction())
                .isEmpty();
        DhdrEventRow two = rowOf(EN, asNeeded(null, "FAKE one", "FAKE one"), asNeeded(null, null, "FAKE two"));
        assertThat(two.patientInstruction()).isEqualTo("\u2014; FAKE two");
        assertThat(two.route()).isEqualTo("FAKE oral; FAKE oral");
    }

    @Test
    @DisplayName("should fill every column of a drug row from the dispense event")
    void shouldFillRow_fromDispenseEvent() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        DhdrDispenseEvent event = DhdrDispenseEvent.builder()
                .category(" FAKE-antibiotic ")
                .dispensed(day(LocalDate.of(2026, 11, 1)))
                .pickedUp(day(LocalDate.of(2026, 11, 2)))
                .genericName(" FAKE-Amoxicillin ")
                .strength("500 mg")
                .dosageForm("CAP")
                .dosages(List.of(
                        new DhdrDosage("1 CAP", new DhdrFrequency(3, null, BigDecimal.ONE, null, "d", "TID"), "with food"),
                        new DhdrDosage(" 1 CAP ", new DhdrFrequency(3, null, BigDecimal.ONE, null, "d", "TID"),
                                "with food")))
                .daysSupply(new DhdrAmount(new BigDecimal("10.0"), null))
                .quantity(new DhdrAmount(new BigDecimal("30"), "CAP"))
                .refillsRemaining(" 1 ")
                .quantityRemaining(new DhdrAmount(new BigDecimal("30"), "CAP"))
                .prescriber(new DhdrPrescriber("Test", "FAKE-Doctor", "555-0100", "12345", PHYSICIANS))
                .pharmacy(new DhdrPharmacy("FAKE Pharmacy", "555-0101", "555-0102"))
                .pharmacistName("FAKE-Pharmacist, Pat")
                .drugIdentifier("02345678", DrugIdentifierType.DIN)
                .reasonsForUse(List.of("FAKE-infection", "FAKE-infection", " "))
                .rxNumbers(List.of("RX-1", "RX-2"))
                .build();

        DhdrEventRow row = assemble(result(DhdrSearchOutcome.RESULTS, List.of(event), List.of(), Truncation.NONE,
                false, null)).drugEvents().get(0);

        assertThat(row.id()).isEqualTo("e0");
        assertThat(row.groupKey()).isEqualTo("e0");
        assertThat(row.category()).isEqualTo("FAKE-antibiotic");
        assertThat(row.dispensedDate()).isEqualTo("2026-11-01");
        assertThat(row.dispensedDay()).isEqualTo("2026-11-01");
        assertThat(row.dispensedSort()).isEqualTo(LocalDate.of(2026, 11, 1).toEpochDay());
        assertThat(row.pickupDate()).isEqualTo("2026-11-02");
        assertThat(row.genericName()).isEqualTo("FAKE-Amoxicillin");
        assertThat(row.genericSort()).isEqualTo("fake-amoxicillin");
        assertThat(row.dose()).isEqualTo("1 CAP");
        assertThat(row.frequency()).isEqualTo("3 times per day (TID)");
        assertThat(row.instructions()).isEqualTo("with food");
        assertThat(row.daysSupply()).isEqualTo("10 days");
        assertThat(row.quantity()).isEqualTo("30 CAP");
        assertThat(row.refillsRemaining()).isEqualTo("1");
        assertThat(row.prescriber()).isEqualTo("FAKE-Doctor, Test");
        assertThat(row.prescriberPhone()).isEqualTo("555-0100");
        assertThat(row.prescriberId()).isEqualTo("12345");
        assertThat(row.regulatoryBody()).isEqualTo("College of Physicians and Surgeons of Ontario");
        assertThat(row.pharmacyName()).isEqualTo("FAKE Pharmacy");
        assertThat(row.pharmacyPhone()).isEqualTo("555-0101");
        assertThat(row.pharmacyFax()).isEqualTo("555-0102");
        assertThat(row.pharmacist()).isEqualTo("FAKE-Pharmacist, Pat");
        assertThat(row.drugIdentifier()).isEqualTo("02345678");
        assertThat(row.drugIdentifierType()).isEqualTo("DIN");
        assertThat(row.reasonsForUse()).isEqualTo("FAKE-infection");
        assertThat(row.rxNumber()).isEqualTo("RX-1");
        assertThat(row.otherRxNumber()).isEqualTo("RX-2");
    }

    @Test
    @DisplayName("should word a structured frequency, and fall back to its code")
    void shouldWordFrequency_fromStructuredTiming() {
        assertThat(DhdrSearchResultViewModelAssembler.frequencyText(
                new DhdrFrequency(1, null, BigDecimal.ONE, null, "d", null), EN)).isEqualTo("once per day");
        assertThat(DhdrSearchResultViewModelAssembler.frequencyText(
                new DhdrFrequency(1, 2, new BigDecimal("4"), new BigDecimal("6"), "h", "Q4-6H PRN"), EN))
                .isEqualTo("1-2 times per 4-6 hours (Q4-6H PRN)");
        assertThat(DhdrSearchResultViewModelAssembler.frequencyText(
                new DhdrFrequency(null, null, null, null, null, " BID "), EN)).isEqualTo("BID");
        assertThat(DhdrSearchResultViewModelAssembler.frequencyText(
                new DhdrFrequency(2, null, BigDecimal.ONE, null, "fortnight", null), EN)).isEqualTo("2 times per fortnight");
        assertThat(DhdrSearchResultViewModelAssembler.frequencyText(
                new DhdrFrequency(null, null, null, null, null, null), EN)).isEmpty();
        assertThat(DhdrSearchResultViewModelAssembler.frequencyText(null, EN)).isEmpty();
    }

    @Test
    @DisplayName("should offer each name, prescriber and day once, with an entry for rows that lack one")
    void shouldBuildFilters_fromRows() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        List<DhdrDispenseEvent> events = new ArrayList<>();
        events.add(drug("b-drug", "FAKE-Zed", LocalDate.of(2026, 1, 1)));
        events.add(drug("A-drug", "FAKE-Able", LocalDate.of(2026, 3, 1)));
        events.add(drug("a-DRUG", "FAKE-Able", LocalDate.of(2026, 3, 1)));
        events.add(drug(null, null, null));

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS, events, List.of(),
                Truncation.NONE, false, null));

        assertThat(view.drugFilters().genericNames()).containsExactly("A-drug", "b-drug", "");
        assertThat(view.drugFilters().prescribers()).containsExactly("FAKE-Able, Test", "FAKE-Zed, Test", "");
        assertThat(view.drugFilters().dispensedDates()).containsExactly("2026-03-01", "2026-01-01", "");
        assertThat(view.serviceFilters().genericNames()).isEmpty();
    }

    @Test
    @DisplayName("should show the product name and the ingredients as items of their own, not as a generic name")
    void shouldShowProductName_apartFromGenericName() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        DhdrDispenseEvent brandOnly = DhdrDispenseEvent.builder().productName(" FAKE-BRAND ")
                .ingredients(List.of("FAKE-ONE 1 %", "FAKE-TWO")).build();

        DhdrSearchResultViewModel view = assemble(result(DhdrSearchOutcome.RESULTS,
                List.of(brandOnly, drug("FAKE-a", null, null)), List.of(), Truncation.NONE, false, null));

        assertThat(view.drugEvents()).extracting(DhdrEventRow::productName).containsExactly("FAKE-BRAND", "");
        assertThat(view.drugEvents()).extracting(DhdrEventRow::ingredients)
                .containsExactly("FAKE-ONE 1 %; FAKE-TWO", "");
        assertThat(view.drugEvents()).extracting(DhdrEventRow::genericName).containsExactly("", "FAKE-a");
        assertThat(view.drugFilters().genericNames()).containsExactly("FAKE-a", "");
    }

    @Test
    @DisplayName("should list the CARLOS prescriptions beside DHDR's when DHDR answered")
    void shouldListEmrMedications_whenAnswered() {
        when(identityLoader.load(DEMO)).thenReturn(Optional.empty());
        when(medicationLoader.load(DEMO)).thenReturn(List.of(
                new EmrMedicationRecord(LocalDate.of(2026, 5, 4), "02345678", "FAKE-Brand", "FAKE-Generic", "5 mg",
                        "1 TAB", "OD", "30 days", "30", 2, 28, "30", "FAKE-Doctor, Test", true, false),
                new EmrMedicationRecord(null, null, "FAKE-Other", null, null, null, null, null, null, null, 0,
                        null, null, false, true)));

        List<EmrMedicationRow> rows = assemble(result(DhdrSearchOutcome.NO_RECORDS)).emrMedications();

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).prescribedDate()).isEqualTo("2026-05-04");
        assertThat(rows.get(0).genericSort()).isEqualTo("fake-generic");
        assertThat(rows.get(0).repeats()).isEqualTo("2");
        assertThat(rows.get(0).refillDuration()).isEqualTo("28 days");
        assertThat(rows.get(0).current()).isTrue();
        assertThat(rows.get(1).dateSort()).isEqualTo(Long.MIN_VALUE);
        assertThat(rows.get(1).genericSort()).isEqualTo("fake-other");
        assertThat(rows.get(1).refillDuration()).isEmpty();
        assertThat(rows.get(1).din()).isEmpty();
        assertThat(rows.get(1).archived()).isTrue();
    }

    @Test
    @DisplayName("should word a range and an all-events period from their dates")
    void shouldWordPeriod_forRangeAndAllEvents() {
        DhdrSearchResult range = new DhdrSearchResult(DhdrSearchOutcome.BUSY,
                DhdrSearchPeriod.dateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1)),
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 1), List.of(), null, List.of(),
                Truncation.NONE, List.of(), List.of(), List.of(), null, null, false, null, null, null, null, AT, null);
        DhdrSearchResult all = new DhdrSearchResult(DhdrSearchOutcome.BUSY, DhdrSearchPeriod.allEvents(),
                LocalDate.of(1900, 1, 1), null, List.of(), null, List.of(), Truncation.NONE, List.of(),
                List.of(), List.of(), null, null, false, null, null, null, null, AT, null);

        assertThat(assemble(range).periodText()).isEqualTo("2026-01-01 to 2026-02-01");
        assertThat(assemble(all).periodText()).isEqualTo("All available events (from 1900-01-01)");
        assertThat(assemble(all).periodTo()).isEqualTo("2026-12-08");
    }
}
