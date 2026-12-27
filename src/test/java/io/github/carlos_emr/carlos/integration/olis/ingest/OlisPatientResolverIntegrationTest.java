/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver.Match;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/** In which chart a polled OLIS report is filed, with the real chart lookup. */
@Tag("integration")
@Tag("lab")
@Tag("olis")
@Transactional
@DisplayName("OLIS automatic patient matching")
class OlisPatientResolverIntegrationTest extends CarlosTestBase {

    private static final String HEALTH_NUMBER = "9999999974";

    @Autowired LabRoutingLookupDao lookups;
    @Autowired DemographicDao demographics;
    @Autowired DemographicMergedDao merges;

    private OlisPatientResolver resolver;

    @BeforeEach
    void createResolver() {
        resolver = new OlisPatientResolver(lookups, demographics, new DemographicMergeResolver(merges));
    }

    @Test
    void shouldNotConfirmAnIdentity_whenEitherThePatientOrTheChartIsMissing() {
        var reported = patient(HEALTH_NUMBER, "FAKE-ALPHA", "1985-01-02", "F");
        var chart = demographics.getDemographicById(chart("FAKE-ALPHA", HEALTH_NUMBER, "F"));

        assertThat(resolver.resolve(null)).isEqualTo(Match.NONE);
        assertThat(resolver.openElements(null)).isEmpty();
        assertThat(OlisPatientIdentity.compare(chart, null).unstated())
                .containsExactlyInAnyOrder(OlisPatientIdentity.Element.values());
        assertThat(OlisPatientIdentity.compare(null, reported).unstated())
                .containsExactlyInAnyOrder(OlisPatientIdentity.Element.values());
    }

    @Test
    void shouldStillRequireACompleteBirthDate_whenTheIssuerAndNumberAgree() {
        int id = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        Demographic chart = demographics.getDemographicById(id);
        chart.setHcType("ON");
        chart.setYearOfBirth("85");
        hibernateTemplate.flush();
        var reported = new PatientSnapshot(HEALTH_NUMBER, "", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), "ON");

        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
        assertThat(resolver.openElements(reported)).containsExactly(OlisPatientIdentity.Element.BIRTH_DATE);
    }

    @ParameterizedTest
    @CsvSource({
            "9999999974, FAKE-ALPHA, 1985-01-02, F", "9999999974, FAKE ALPHA, 1985-01-02, F",
            "9999999974, fakealph\u00e1, 1985-01-02, F"})
    void shouldFileInTheChart_whenAllFourElementsAgree(String hin, String lastName, String born, String sex) {
        int chart = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");

        assertThat(resolver.resolve(patient(hin, lastName, born, sex))).isEqualTo(new Match(chart, "999998"));
    }

    @Test
    void shouldDistinguishHealthNumbersIssuedByDifferentProvinces_whenTheOtherDetailsAgree() {
        var reported = new PatientSnapshot(HEALTH_NUMBER, "", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), "BC");
        int ontario = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        demographics.getDemographicById(ontario).setHcType("ON");
        hibernateTemplate.flush();

        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
        assertThat(resolver.openElements(reported)).containsExactly(OlisPatientIdentity.Element.HEALTH_NUMBER);

        int bc = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        demographics.getDemographicById(bc).setHcType("BC");
        hibernateTemplate.flush();
        assertThat(resolver.resolve(reported)).isEqualTo(new Match(bc, "999998"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "999999997%", "999999997_"})
    void shouldNotFindAChartByPlaceholderOrPattern(String number) {
        chart("FAKE-ALPHA", "UNKNOWN", "F");
        chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        var reported = patient(number, "FAKE-ALPHA", "1985-01-02", "F");
        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
        assertThat(resolver.openElements(reported)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {HEALTH_NUMBER + "A", HEALTH_NUMBER + "AB", "9999-999-974 a", "9999 999 974 AB"})
    void shouldFindASoleOntarioChart_whenItsNumberIncludesTheVersion(String stored) {
        int chart = chart("FAKE-ALPHA", stored, "F");
        demographics.getDemographicById(chart).setHcType("ON");
        hibernateTemplate.flush();
        var reported = new PatientSnapshot(HEALTH_NUMBER, "A", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), "ON");

        assertThat(resolver.resolve(reported)).isEqualTo(new Match(chart, "999998"));
        int duplicate = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        demographics.getDemographicById(duplicate).setHcType("ON");
        hibernateTemplate.flush();
        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
    }

    @ParameterizedTest
    @CsvSource({"NL, 999999997412", "BC, 9999999974A", "ON, 99999999740"})
    void shouldIgnoreLongerCardNumbers_whenOnlyTheFirstTenDigitsAgree(String province, String stored) {
        int chart = chart("FAKE-ALPHA", stored, "F");
        demographics.getDemographicById(chart).setHcType(province);
        hibernateTemplate.flush();
        var reported = patient(HEALTH_NUMBER, "FAKE-ALPHA", "1985-01-02", "F");

        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
        assertThat(resolver.openElements(reported)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"CA-ON, ON", "' bc ', BC", "NF, NL", "ON, ''", "'', ON", "OT, ON"})
    void shouldRecogniseTheNumber_whenTheIssuerAgreesOrIsUnknown(String cardType, String province) {
        int chart = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        demographics.getDemographicById(chart).setHcType(cardType);
        hibernateTemplate.flush();
        var reported = new PatientSnapshot(HEALTH_NUMBER, "", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), province);

        assertThat(resolver.resolve(reported)).isEqualTo(new Match(chart, "999998"));
    }

    @ParameterizedTest
    @CsvSource({
            "9999999974, FAKE-OTHER, 1985-01-02, F", "9999999974, FAKE-OTHER, '', ''", "9999999974, '', 1985-01-02, F",
            "9999999974, FAKE-ALPHA, '', F", "9999999974, FAKE-ALPHA, 1985-01, F", "9999999974, FAKE-ALPHA, 1985, F",
            "9999999974, FAKE-ALPHA, 1985-01-03, F", "9999999974, FAKE-ALPHA, 1985-01-02, ''",
            "9999999974, FAKE-ALPHA, 1985-01-02, U", "9999999974, FAKE-ALPHA, 1985-01-02, M",
            "'', FAKE-ALPHA, 1985-01-02, F", "9999999982, FAKE-ALPHA, 1985-01-02, F"})
    void shouldLeaveTheReportForStaff_whenAnElementDiffersOrIsMissing(
            String hin, String lastName, String born, String sex) {
        chart("FAKE-ALPHA", HEALTH_NUMBER, "F");

        assertThat(resolver.resolve(patient(hin, lastName, born, sex))).isEqualTo(Match.NONE);
    }

    @Test
    void shouldFileInTheChart_whenItsSexIsNeitherMaleNorFemale() {
        int chart = chart("FAKE-ALPHA", HEALTH_NUMBER, "X");

        assertThat(resolver.resolve(patient(HEALTH_NUMBER, "FAKE-ALPHA", "1985-01-02", "F")).demographicNo())
                .isEqualTo(chart);
    }

    @ParameterizedTest
    @CsvSource({
            "9999999974, FAKE-OTHER, 1985-01-02, F, LAST_NAME", "9999999974, FAKE-ALPHA, 1985-01, F, BIRTH_DATE",
            "9999999974, FAKE-ALPHA, 1985-01-03, M, SEX BIRTH_DATE", "9999999974, FAKE-ALPHA, 1985-01-02, F, ''",
            "9999999982, FAKE-OTHER, 1985-01-03, M, ''", "'', FAKE-OTHER, 1985-01-02, F, ''"})
    void shouldNameWhatKeptAReportOut_ofTheChartWithItsHealthNumber(
            String hin, String lastName, String born, String sex, String open) {
        chart("FAKE-ALPHA", HEALTH_NUMBER, "F");

        assertThat(resolver.openElements(patient(hin, lastName, born, sex)).stream().map(Enum::name)
                .collect(Collectors.joining(" "))).isEqualTo(open);
    }

    @ParameterizedTest
    @ValueSource(strings = {HEALTH_NUMBER, ""})
    void shouldFileInTheRemainingChart_whenThePatientsChartsWereMerged(String numberOfTheRemainingChart) {
        int merged = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        int remaining = chart("FAKE-ALPHA", numberOfTheRemainingChart, "F", "999997");
        merge(merged, remaining);

        assertThat(resolver.resolve(patient(HEALTH_NUMBER, "FAKE-ALPHA", "1985-01-02", "F")))
                .isEqualTo(new Match(remaining, "999997"));
        assertThat(resolver.remainingChart(merged)).isEqualTo(remaining);
        assertThat(resolver.remainingChart(remaining)).isEqualTo(remaining);
    }

    @Test
    void shouldUseAllTwelveDigits_whenTheIssuerIsNewfoundlandAndLabrador() {
        String number = HEALTH_NUMBER + "12";
        int other = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        demographics.getDemographicById(other).setHcType("ON");
        int matching = chart("FAKE-ALPHA", number, "F");
        demographics.getDemographicById(matching).setHcType("NL");
        hibernateTemplate.flush();
        var reported = new PatientSnapshot(number, "", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), "NL");

        assertThat(resolver.resolve(reported)).isEqualTo(new Match(matching, "999998"));
    }

    @ParameterizedTest
    @ValueSource(strings = {HEALTH_NUMBER, ""})
    void shouldLeaveTheReportForStaff_whenOnlyTheOldChartAgreesWithTheIssuer(String remainingNumber) {
        int merged = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        int remaining = chart("FAKE-ALPHA", remainingNumber, "F");
        demographics.getDemographicById(merged).setHcType("BC");
        demographics.getDemographicById(remaining).setHcType("ON");
        merge(merged, remaining);
        var reported = new PatientSnapshot(HEALTH_NUMBER, "", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), "BC");

        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
        assertThat(resolver.openElements(reported)).containsExactly(OlisPatientIdentity.Element.HEALTH_NUMBER);
    }

    @ParameterizedTest
    @CsvSource({"ON, 9999999974", "ON, 9999999974AB", "CA-ON, 9999-999-974 a"})
    void shouldUseOnlyTheHistoryOfThisCard_whenAReportIsCheckedAfterAMerge(String issuer, String previousNumber) {
        int old = chart("FAKE-ALPHA", previousNumber, "F");
        int current = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        demographics.getDemographicById(old).setHcType(issuer);
        demographics.getDemographicById(current).setHcType("OT");
        merge(old, current);
        var reported = new PatientSnapshot(HEALTH_NUMBER, "", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), "BC");

        assertThat(resolver.hasConflictingCard(current, reported)).isTrue();
        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
        assertThat(resolver.openElements(reported)).containsExactly(OlisPatientIdentity.Element.HEALTH_NUMBER);
        var ontario = new PatientSnapshot(HEALTH_NUMBER, "", "", "", "FAKE-ALPHA", "FAKE-A", "",
                "1985-01-02", "F", false, List.of(), "ON");
        assertThat(resolver.resolve(ontario)).isEqualTo(new Match(current, "999998"));
        demographics.getDemographicById(old).setHin("");
        assertThat(resolver.hasConflictingCard(current, reported)).isTrue();
        assertThat(resolver.resolve(reported)).isEqualTo(Match.NONE);
        demographics.getDemographicById(old).setHcType("NL");
        demographics.getDemographicById(old).setHin(HEALTH_NUMBER + "12");
        assertThat(resolver.hasConflictingCard(current, reported)).isFalse();
        assertThat(resolver.resolve(reported)).isEqualTo(new Match(current, "999998"));
    }

    @Test
    void shouldLeaveTheReportForStaff_whenTwoChartsAgreeOrTheMergeHasNoEnd() {
        int first = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        int second = chart("FAKE-ALPHA", HEALTH_NUMBER, "F");
        PatientSnapshot patient = patient(HEALTH_NUMBER, "FAKE-ALPHA", "1985-01-02", "F");

        assertThat(resolver.resolve(patient)).isEqualTo(Match.NONE);
        merge(first, second);
        merge(second, first);
        assertThat(resolver.resolve(patient)).isEqualTo(Match.NONE);
        // Whoever has a chart open has chosen it.
        assertThat(resolver.remainingChart(first)).isEqualTo(first);
    }

    private void merge(int chart, int into) {
        var link = new DemographicMerged();
        link.setDemographicNo(chart);
        link.setMergedTo(into);
        link.setLastUpdateUser("999998");
        link.setLastUpdateDate(new Date());
        merges.persist(link);
        hibernateTemplate.flush();
    }

    private int chart(String lastName, String healthNumber, String sex) {
        return chart(lastName, healthNumber, sex, "999998");
    }

    private int chart(String lastName, String healthNumber, String sex, String providerNo) {
        var chart = new Demographic();
        chart.setFirstName("FAKE-A");
        chart.setLastName(lastName);
        chart.setPrefName("");
        chart.setHin(healthNumber);
        chart.setYearOfBirth("1985");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("02");
        chart.setSex(sex);
        chart.setPatientStatus("AC");
        chart.setProviderNo(providerNo);
        demographics.save(chart);
        hibernateTemplate.flush();
        return chart.getDemographicNo();
    }

    private static PatientSnapshot patient(String hin, String lastName, String born, String sex) {
        return new PatientSnapshot(hin, "", "", "", lastName, "FAKE-A", "", born, sex, false, List.of());
    }
}
