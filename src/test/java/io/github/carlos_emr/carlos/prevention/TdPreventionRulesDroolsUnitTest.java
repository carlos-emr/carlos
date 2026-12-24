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
package io.github.carlos_emr.carlos.prevention;

import java.net.URL;
import java.util.Calendar;
import java.util.Date;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.kie.api.KieBase;
import org.kie.api.runtime.KieSession;

import io.github.carlos_emr.carlos.drools.DroolsCompilationException;
import io.github.carlos_emr.carlos.drools.DroolsHelper;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The tetanus reminders in {@code prevention.drl}: an adult with a Td whose last tetanus-containing vaccine was given
 * ten or more years ago is told "Needs repeat Td" (rule "Td 2", #4998), one vaccinated more recently, with Td or any
 * other tetanus-containing vaccine, is not, and an adult whose only tetanus vaccine is an old Tdap is told "Needs Td"
 * (rule "Td 1") rather than both.
 *
 * <p>#5048, following the Canadian Immunization Guide (Tetanus toxoid): the teen Tdap ("Tdap 1") is due from age 14,
 * ten years after the 4-6-year booster whichever product it was (DTaP-IPV, Tdap-IPV, or a DTaP-IPV-Hib or TdP-IPV-Hib
 * given at 4 years or later; infant doses do not count), and the first Td ("Td 1") ten years after the most recent
 * booster-age tetanus product (Tdap, Td-IPV, Tdap-IPV, or a TdP-IPV-Hib given at 4 years or later; its infant doses
 * do not count here either). When both apply, as for a teen whose school booster was a Tdap-IPV ten years ago, both
 * reminders show. By the owner's decision, a teen of 14 to 16 with no booster dose on file at all is also asked for
 * the Tdap ("Tdap 2"), since childhood records are often missing.</p>
 *
 * @since 2026-10-18
 */
@Tag("unit")
@Tag("drools")
@Tag("prevention")
@DisplayName("Td prevention rules")
class TdPreventionRulesDroolsUnitTest {

    private static final String REPEAT_TD = "Needs repeat Td";
    private static final String NEEDS_TD = "Needs Td";
    private static final String NEEDS_TDAP = "Needs Tdap";
    private static final String ADULT_TDAP = "Needs adult Tdap (one dose)";
    private static final String SECOND_DTAP_IPV = "Needs Second DTaP-IPV /HIB";
    private static final String THIRD_DTAP_IPV = "Needs Third DTaP-IPV /HIB";

    private static KieBase kieBase;

    @BeforeAll
    static void loadPreventionDrl() throws DroolsCompilationException {
        URL url = TdPreventionRulesDroolsUnitTest.class.getResource("/oscar/prevention/prevention.drl");
        assertThat(url).as("prevention.drl must be on the classpath").isNotNull();
        kieBase = DroolsHelper.loadFromUrl(url);
    }

    private static Date yearsAgo(int years) {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.YEAR, -years);
        return cal.getTime();
    }

    /** A 70-year-old with the given tetanus-containing vaccines, each given the given number of years ago. */
    private static Prevention adultWith(Object... typeAndYearsAgo) {
        return personWith(70, typeAndYearsAgo);
    }

    /** A person of the given age with the given vaccines, each given the given number of years ago. */
    private static Prevention personWith(int ageInYears, Object... typeAndYearsAgo) {
        Prevention prev = new Prevention("M", yearsAgo(ageInYears));
        for (int i = 0; i < typeAndYearsAgo.length; i += 2) {
            prev.addPreventionItem(new PreventionItem((String) typeAndYearsAgo[i], yearsAgo((Integer) typeAndYearsAgo[i + 1])));
        }
        return prev;
    }

    /** A person of the given age with doses of one type given at the given ages in months. */
    /**
     * A person born on {@code birth} with doses at the given months of age, the last one recording a next date of
     * yesterday. The DTaP-IPV next-date overrides ("DTaP-IPV 2.1", "3.1") fire only for an explicit, passed next
     * date (#7210), so the tests of their 7-year limit (#5048) give one.
     */
    private static Prevention personWithOverdueFollowUp(Date birth, String type, int... monthsOfAge) {
        Prevention prev = new Prevention("M", birth);
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_MONTH, -1);
        for (int index = 0; index < monthsOfAge.length; index++) {
            Calendar given = Calendar.getInstance();
            given.setTime(birth);
            given.add(Calendar.MONTH, monthsOfAge[index]);
            Date next = index == monthsOfAge.length - 1 ? yesterday.getTime() : null;
            prev.addPreventionItem(new PreventionItem(type, given.getTime(), "0", next));
        }
        return prev;
    }

    /** A birth date the given whole months before today. */
    private static Date bornMonthsAgo(int ageInMonths) {
        Calendar birth = Calendar.getInstance();
        birth.setTime(yearsAgo(0));
        birth.add(Calendar.MONTH, -ageInMonths);
        return birth.getTime();
    }

    private static Prevention personWithDosesAtAgeInMonths(int ageInYears, String type, int... monthsOfAge) {
        Date birth = yearsAgo(ageInYears);
        Prevention prev = new Prevention("M", birth);
        for (int months : monthsOfAge) {
            Calendar given = Calendar.getInstance();
            given.setTime(birth);
            given.add(Calendar.MONTH, months);
            prev.addPreventionItem(new PreventionItem(type, given.getTime()));
        }
        return prev;
    }

    /** A Tdap record dated today, saved the way the prevention page saves it: refused, or "ineligible". */
    private static PreventionItem declinedTdapToday(boolean ineligible) {
        return declinedTdapToday(ineligible, false);
    }

    /** As above, with "never remind" ticked as well, as the prevention page saves it beside the status. */
    private static PreventionItem declinedTdapToday(boolean ineligible, boolean neverRemind) {
        io.github.carlos_emr.carlos.commn.model.Prevention record = new io.github.carlos_emr.carlos.commn.model.Prevention();
        record.setPreventionType("Tdap");
        record.setPreventionDate(yearsAgo(0));
        if (ineligible) {
            record.setIneligible(true);
        } else {
            record.setRefused(true);
        }
        record.setNever(neverRemind);
        return new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), null));
    }

    private static Prevention fireRules(Prevention prev) {
        KieSession session = kieBase.newKieSession();
        try {
            session.insert(prev);
            session.fireAllRules();
        } finally {
            session.dispose();
        }
        return prev;
    }

    @Test
    void shouldRemindOfARepeatTd_whenTheOnlyTdIsTwelveYearsOldAfterTheAdultTdap() {
        // The adult Tdap was given at 30, so the 10-year Td rule decides (#5048: while it is due, it is the only one).
        assertThat(fireRules(adultWith("Tdap", 40, "Td", 12)).getWarnings()).contains(REPEAT_TD).doesNotContain(ADULT_TDAP);
    }

    @Test
    void shouldRemindOfARepeatTd_whenEveryTetanusVaccineIsTenOrMoreYearsOld() {
        assertThat(fireRules(adultWith("Td", 15, "Tdap", 11)).getWarnings()).contains(REPEAT_TD);
    }

    @Test
    void shouldNotRemind_whenTheTdIsFiveYearsOld() {
        // With the adult Tdap given at 40, only the 10-year Td interval holds the reminder back.
        assertThat(fireRules(adultWith("Tdap", 30, "Td", 5)).getWarnings()).doesNotContain(REPEAT_TD, ADULT_TDAP);
    }

    @Test
    void shouldNotRemind_whenAnOlderTdWasFollowedByARecentTdap() {
        assertThat(fireRules(adultWith("Td", 12, "Tdap", 2)).getWarnings()).doesNotContain(REPEAT_TD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DTaP", "DTaP-IPV", "DTaP-IPV-Hib", "DT-IPV", "DTaP-Hib", "DTaP-IPV-HB",
            "DTaP-IPV-Hib-HB", "DTaP-HB-IPV-Hib"})
    void shouldPostponeTheFirstTd_whenAnotherTetanusProductIsUnderTenYearsOld(String product) {
        assertThat(fireRules(personWith(15, "Tdap-IPV", 11, product, 9)).getWarnings()).doesNotContain(NEEDS_TD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DTaP", "DTaP-IPV", "DTaP-IPV-Hib", "DT-IPV", "DTaP-Hib", "DTaP-IPV-HB",
            "DTaP-IPV-Hib-HB", "DTaP-HB-IPV-Hib"})
    void shouldPostponeTheRepeatTd_whenAnotherTetanusProductIsUnderTenYearsOld(String product) {
        assertThat(fireRules(adultWith("Tdap", 40, "Td", 12, product, 9)).getWarnings()).doesNotContain(REPEAT_TD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DTaP", "DTaP-IPV", "DTaP-IPV-Hib", "DT-IPV", "DTaP-Hib", "DTaP-IPV-HB",
            "DTaP-IPV-Hib-HB", "DTaP-HB-IPV-Hib"})
    void shouldAllowBothTdIntervals_whenAnotherTetanusProductIsExactlyTenYearsOld(String product) {
        assertThat(fireRules(personWith(15, "Tdap-IPV", 11, product, 10)).getWarnings()).contains(NEEDS_TD);
        assertThat(fireRules(adultWith("Tdap", 40, "Td", 12, product, 10)).getWarnings()).contains(REPEAT_TD);
    }

    @Test
    void shouldAskForATdOnce_whenTheOnlyTetanusVaccineIsATdapElevenYearsOld() {
        assertThat(fireRules(adultWith("Tdap", 11)).getWarnings()).contains(NEEDS_TD).doesNotContain(REPEAT_TD, ADULT_TDAP);
    }

    @Test
    void shouldRaiseNeitherTdReminder_whenNoTetanusVaccineWasEverGiven() {
        assertThat(fireRules(adultWith()).getWarnings()).doesNotContain(REPEAT_TD, NEEDS_TD);
    }

    @Test
    void shouldAskForTheTeenTdap_whenTheSchoolBoosterWasTdapIpvTenYearsAgo() {
        Prevention teen = personWith(15, "DTaP-IPV-Hib", 15, "DTaP-IPV-Hib", 14, "Tdap-IPV", 10);
        assertThat(fireRules(teen).getWarnings()).contains(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheTeenTdap_whenTheLastChildhoodDoseWasDtapIpvHibTenYearsAgo() {
        assertThat(fireRules(personWith(15, "DTaP-IPV-Hib", 14, "DTaP-IPV-Hib", 10)).getWarnings()).contains(NEEDS_TDAP);
    }

    @Test
    void shouldStillAskForTheTeenTdap_whenTheSchoolBoosterWasDtapIpvTenYearsAgo() {
        assertThat(fireRules(personWith(15, "DTaP-IPV", 14, "DTaP-IPV", 10)).getWarnings()).contains(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdapYet_whenALaterTdapIpvBoosterIsUnderTenYearsOld() {
        assertThat(fireRules(personWith(16, "DTaP-IPV", 15, "Tdap-IPV", 9)).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdap_beforeAgeFourteen() {
        assertThat(fireRules(personWith(13, "DTaP-IPV", 10)).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheTeenTdap_atExactlyFourteen() {
        assertThat(fireRules(personWith(14, "DTaP-IPV", 10)).getWarnings()).contains(NEEDS_TDAP);
    }

    @Test
    void shouldNotStartTheTeenTdapClock_fromADtapIpvHibGivenAtFortySevenMonths() {
        // At 17, past the 14-16 no-booster rule ("Tdap 2"), only the 10-year clock decides.
        assertThat(fireRules(personWithDosesAtAgeInMonths(17, "DTaP-IPV-Hib", 2, 4, 6, 47)).getWarnings())
                .doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldStartTheTeenTdapClock_fromADtapIpvHibGivenAtFortyEightMonths() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(15, "DTaP-IPV-Hib", 2, 4, 6, 48)).getWarnings())
                .contains(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdapYet_whenALaterBoosterDtapIpvHibIsUnderTenYearsOld() {
        Prevention teen = personWithDosesAtAgeInMonths(16, "DTaP-IPV", 6);
        Calendar booster = Calendar.getInstance();
        booster.setTime(yearsAgo(16));
        booster.add(Calendar.MONTH, 100);
        teen.addPreventionItem(new PreventionItem("DTaP-IPV-Hib", booster.getTime()));
        assertThat(fireRules(teen).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldNotStartTheTeenTdapClock_fromInfantDtapIpvHibDoses() {
        // At 17, past the 14-16 no-booster rule ("Tdap 2"), only the 10-year clock decides.
        Prevention teen = personWith(17, "DTaP-IPV-Hib", 17, "DTaP-IPV-Hib", 16, "DTaP-IPV-Hib", 15);
        assertThat(fireRules(teen).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheTeenTdap_whenTheSchoolBoosterWasTheOlderTdpIpvHib() {
        assertThat(fireRules(personWith(15, "TdP-IPV-Hib", 14, "TdP-IPV-Hib", 10)).getWarnings()).contains(NEEDS_TDAP);
    }

    @Test
    void shouldAskOnlyForTheAdultTdap_whenAnAdultsOnlyTetanusVaccineIsATdpIpvHibTwelveYearsOld() {
        // The first Td is due too, but the adult Tdap is the one dose to give (#5048); the Td rule's counting of a
        // TdP-IPV-Hib booster is covered at 16 (shouldAskForATd_whenATdpIpvHibBoosterGivenAtFiveIsElevenYearsOld).
        assertThat(fireRules(adultWith("TdP-IPV-Hib", 12)).getWarnings())
                .containsOnlyOnce(ADULT_TDAP).doesNotContain(NEEDS_TD, REPEAT_TD, NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForATd_whenATwelveYearOldHadOnlyInfantTdpIpvHibDoses() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(12, "TdP-IPV-Hib", 2, 4, 18)).getWarnings())
                .doesNotContain(NEEDS_TD, NEEDS_TDAP, REPEAT_TD);
    }

    @Test
    void shouldNotAskForATd_whenATwelveYearOldHadInfantTdpIpvHibAndADtapIpvBoosterAtFive() {
        Prevention child = personWithDosesAtAgeInMonths(12, "TdP-IPV-Hib", 2, 4, 18);
        Calendar booster = Calendar.getInstance();
        booster.setTime(yearsAgo(12));
        booster.add(Calendar.MONTH, 60);
        child.addPreventionItem(new PreventionItem("DTaP-IPV", booster.getTime()));
        assertThat(fireRules(child).getWarnings()).doesNotContain(NEEDS_TD, NEEDS_TDAP, REPEAT_TD);
    }

    @Test
    void shouldAskForATd_whenATdpIpvHibBoosterGivenAtFiveIsElevenYearsOld() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(16, "TdP-IPV-Hib", 2, 4, 18, 60)).getWarnings())
                .contains(NEEDS_TD).doesNotContain(REPEAT_TD);
    }

    @Test
    void shouldAskForTheTeenTdapOnce_whenAFifteenYearOldHasNoTetanusRecord() {
        assertThat(fireRules(personWith(15)).getWarnings()).containsOnlyOnce(NEEDS_TDAP).doesNotContain(NEEDS_TD, REPEAT_TD);
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenAThirteenYearOldHasNoTetanusRecord() {
        assertThat(fireRules(personWith(13)).getWarnings()).doesNotContain(NEEDS_TDAP, NEEDS_TD, REPEAT_TD);
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenASeventeenYearOldHasNoTetanusRecord() {
        // The no-record reminder covers the guide's 14-16 window only.
        assertThat(fireRules(personWith(17)).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheTeenTdapButNoTd_whenAFourteenYearOldHasOnlyInfantTdpIpvHibDoses() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(14, "TdP-IPV-Hib", 2, 4, 18)).getWarnings())
                .containsOnlyOnce(NEEDS_TDAP).doesNotContain(NEEDS_TD, REPEAT_TD);
    }

    @Test
    void shouldAskForTheTeenTdap_whenTheSchoolBoosterWasRecordedAsDtIpv() {
        // DT-IPV (and the other rarely used childhood products) is not counted as the 4-6-year booster.
        assertThat(fireRules(personWith(15, "DT-IPV", 10)).getWarnings()).containsOnlyOnce(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheTeenTdap_whenOnlyATdIpvIsOnFile() {
        // A Td-IPV has no pertussis component, so the teen dose is still due.
        assertThat(fireRules(personWith(15, "Td-IPV", 2)).getWarnings()).containsOnlyOnce(NEEDS_TDAP).doesNotContain(NEEDS_TD);
    }

    @Test
    void shouldNotAskForTheTeenTdapYet_whenAFifteenYearOldsBoosterIsSevenYearsOld() {
        assertThat(fireRules(personWith(15, "DTaP-IPV", 7)).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdapButForTheAdultOne_whenTheTdapOnFileWasGivenAtFifteen() {
        assertThat(fireRules(personWith(30, "Tdap-IPV", 25, "Tdap", 15)).getWarnings())
                .doesNotContain(NEEDS_TDAP).containsOnlyOnce(ADULT_TDAP);
    }

    @Test
    void shouldAskForBothTheTdapAndATd_whenTheLastTetanusVaccineIsATdapIpvBoosterTenYearsOld() {
        assertThat(fireRules(personWith(15, "Tdap-IPV", 10)).getWarnings())
                .contains(NEEDS_TDAP, NEEDS_TD).doesNotContain(REPEAT_TD);
    }

    @Test
    void shouldAskForATd_whenASeventeenYearOldsOnlyTetanusVaccineIsATdIpvTwelveYearsOld() {
        // Under 18 the adult Tdap does not apply, so the first Td rule's counting of a Td-IPV shows on its own.
        assertThat(fireRules(personWith(17, "Td-IPV", 12)).getWarnings())
                .containsOnlyOnce(NEEDS_TD).doesNotContain(NEEDS_TDAP, REPEAT_TD, ADULT_TDAP);
    }

    @Test
    void shouldAskOnlyForTheAdultTdap_whenAnAdultsOnlyTetanusVaccineIsATdIpvTwelveYearsOld() {
        assertThat(fireRules(adultWith("Td-IPV", 12)).getWarnings())
                .containsOnlyOnce(ADULT_TDAP).doesNotContain(NEEDS_TD, NEEDS_TDAP, REPEAT_TD);
    }

    @Test
    void shouldNotAskForATdYet_whenAnOldTdapWasFollowedByARecentTdIpv() {
        assertThat(fireRules(adultWith("Tdap", 15, "Td-IPV", 3)).getWarnings()).doesNotContain(NEEDS_TD);
    }

    @Test
    void shouldAskForATd_whenATdapWasFollowedByATdapIpvElevenYearsAgo() {
        assertThat(fireRules(adultWith("Tdap", 20, "Tdap-IPV", 11)).getWarnings()).contains(NEEDS_TD);
    }

    // Adult Tdap (#5048). Canadian Immunization Guide, Pertussis vaccine: "Adults who have not received an adult dose
    // of pertussis-containing vaccine should receive one dose of Tdap vaccine, which can be administered regardless of
    // the interval since the last dose of tetanus and diphtheria toxoid-containing vaccine."

    @Test
    void shouldAskForTheAdultTdapOnce_whenAnAdultHasNoTetanusRecord() {
        assertThat(fireRules(personWith(30)).getWarnings())
                .containsOnlyOnce(ADULT_TDAP).doesNotContain(NEEDS_TDAP, NEEDS_TD, REPEAT_TD);
    }

    @Test
    void shouldAskForTheAdultTdap_atExactlyEighteen() {
        assertThat(fireRules(personWith(18)).getWarnings()).containsOnlyOnce(ADULT_TDAP);
    }

    @Test
    void shouldNotAskForTheAdultTdap_atSeventeen() {
        assertThat(fireRules(personWith(17, "DTaP-IPV", 12)).getWarnings()).doesNotContain(ADULT_TDAP).contains(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheAdultTdapAndNotTheTeenOne_whenAnAdultsSchoolBoosterIsOld() {
        assertThat(fireRules(personWith(25, "DTaP-IPV", 20)).getWarnings())
                .containsOnlyOnce(ADULT_TDAP).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheAdultTdap_whenTheTdapWasGivenAtSeventeenYearsElevenMonths() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(30, "Tdap", 215)).getWarnings()).containsOnlyOnce(ADULT_TDAP);
    }

    @Test
    void shouldNotAskForTheAdultTdap_whenTheTdapWasGivenAtEighteen() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(30, "Tdap", 216)).getWarnings()).doesNotContain(ADULT_TDAP);
    }

    @Test
    void shouldNotAskForTheAdultTdap_whenATdapIpvWasGivenAsAnAdult() {
        assertThat(fireRules(personWith(40, "Tdap-IPV", 10)).getWarnings()).doesNotContain(ADULT_TDAP, NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheAdultTdap_regardlessOfARecentTd() {
        assertThat(fireRules(adultWith("Td", 2)).getWarnings())
                .containsOnlyOnce(ADULT_TDAP).doesNotContain(NEEDS_TD, REPEAT_TD);
    }

    @Test
    void shouldAskOnlyForTheAdultTdap_whenARepeatTdIsAlsoDue() {
        // One Tdap dose is also the 10-year tetanus booster, so "Needs repeat Td" waits until it is on file.
        assertThat(fireRules(adultWith("Td", 12)).getWarnings())
                .containsOnlyOnce(ADULT_TDAP).doesNotContain(REPEAT_TD, NEEDS_TD);
    }

    @Test
    void shouldNotAskForTheAdultTdap_whenTheTdapIsMarkedNeverRemind() {
        Prevention adult = personWith(30);
        adult.addPreventionItem(new PreventionItem("Tdap", yearsAgo(20), "1", null));
        assertThat(fireRules(adult).getWarnings()).doesNotContain(ADULT_TDAP);
    }

    // A school booster given late (#5048): the teen Tdap follows it by 10 years, as the guide's catch-up schedule for
    // children 7 to 17 has it (Part 1, Table 3: "Tdap ... 10 years after last dose of Tdap-IPV"), so a booster given
    // at 7 is followed by the reminder at 17, not 16.

    @Test
    void shouldNotAskForTheTeenTdapAtSixteen_whenTheSchoolBoosterWasGivenAtSeven() {
        assertThat(fireRules(personWith(16, "DTaP-IPV", 9)).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheTeenTdapAtSeventeen_whenTheSchoolBoosterGivenAtSevenIsTenYearsOld() {
        assertThat(fireRules(personWith(17, "DTaP-IPV", 10)).getWarnings()).containsOnlyOnce(NEEDS_TDAP);
    }

    @Test
    void shouldAskForTheTeenTdapAtSeventeen_whenACatchUpTdapIpvGivenAtSevenIsTenYearsOld() {
        assertThat(fireRules(personWith(17, "Tdap-IPV", 10)).getWarnings()).containsOnlyOnce(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdapAtSeventeen_whenTheSchoolBoosterGivenAtEightIsNineYearsOld() {
        assertThat(fireRules(personWith(17, "DTaP-IPV", 9)).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenACatchUpTdapIpvWasGivenAtTen() {
        // Ten years after it would be 20, past the teen rule; the adult Tdap is then due from 18.
        assertThat(fireRules(personWith(16, "Tdap-IPV", 6)).getWarnings()).doesNotContain(NEEDS_TDAP, ADULT_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdapAtEighteen_whenTheLateBoosterIsUnderTenYearsOld() {
        // From 18 the adult Tdap takes over.
        assertThat(fireRules(personWith(18, "DTaP-IPV", 9)).getWarnings())
                .doesNotContain(NEEDS_TDAP).containsOnlyOnce(ADULT_TDAP);
    }

    @Test
    void shouldNotAskForTheAdultTdap_atSeventeenYearsAndThreeHundredSixtyFourDays() {
        Calendar birth = Calendar.getInstance();
        birth.setTime(yearsAgo(18));
        birth.add(Calendar.DAY_OF_MONTH, 1);
        assertThat(fireRules(new Prevention("M", birth.getTime())).getWarnings()).doesNotContain(ADULT_TDAP);
    }

    @Test
    void shouldRemindOfARepeatTd_whenTheAdultTdapIsMarkedNeverRemind() {
        // "Never remind" silences the adult Tdap; the Td rules then decide, and the Td is 12 years old.
        Prevention adult = adultWith("Td", 12);
        adult.addPreventionItem(new PreventionItem("Tdap", yearsAgo(60), "1", null));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(REPEAT_TD).doesNotContain(ADULT_TDAP);
    }

    // A refused or "ineligible" Tdap is not a dose to the Td rules (#5048): dismissing the adult Tdap must not
    // silence an overdue Td booster for 10 years.

    @Test
    void shouldRemindOfARepeatTd_whenTheAdultTdapWasRefusedToday() {
        Prevention adult = adultWith("Td", 12);
        adult.addPreventionItem(declinedTdapToday(false));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(REPEAT_TD).doesNotContain(ADULT_TDAP, NEEDS_TD);
    }

    @Test
    void shouldRemindOfARepeatTd_whenTheAdultTdapWasRefusedTodayWithNeverRemind() {
        // The usual way to dismiss it for good: refused, and "never remind" ticked, dated today.
        Prevention adult = adultWith("Td", 12);
        adult.addPreventionItem(declinedTdapToday(false, true));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(REPEAT_TD).doesNotContain(ADULT_TDAP);
    }

    @Test
    void shouldRemindOfARepeatTd_whenTheAdultTdapWasRecordedIneligibleToday() {
        Prevention adult = adultWith("Td", 12);
        adult.addPreventionItem(declinedTdapToday(true));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(REPEAT_TD).doesNotContain(ADULT_TDAP);
    }

    @Test
    void shouldAskForATd_whenTheAdultTdapWasRefusedAfterAnOldTdIpv() {
        Prevention adult = adultWith("Td-IPV", 12);
        adult.addPreventionItem(declinedTdapToday(false));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(NEEDS_TD).doesNotContain(ADULT_TDAP, REPEAT_TD);
    }

    @Test
    void shouldNotAskForATd_whenTheOnlyTetanusRecordIsARefusedTdap() {
        Prevention adult = adultWith();
        adult.addPreventionItem(declinedTdapToday(false));
        assertThat(fireRules(adult).getWarnings()).doesNotContain(NEEDS_TD, REPEAT_TD, ADULT_TDAP);
    }

    // No refused or "ineligible" tetanus record restarts the 10-year Td clock (owner's decision, #5048): the Td rules
    // count doses given only, so a declined Td, Td-IPV or Tdap-IPV leaves the reminder due 10 years after the last
    // dose given. Each adult here had the adult Tdap 15 years ago, so the Td rules decide.

    /** A record of the given type dated the given years ago, saved as refused or "ineligible". */
    private static PreventionItem declined(String type, int yearsAgo, boolean ineligible) {
        io.github.carlos_emr.carlos.commn.model.Prevention record = new io.github.carlos_emr.carlos.commn.model.Prevention();
        record.setPreventionType(type);
        record.setPreventionDate(yearsAgo(yearsAgo));
        if (ineligible) {
            record.setIneligible(true);
        } else {
            record.setRefused(true);
        }
        return new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), null));
    }

    @Test
    void shouldStillRemindOfARepeatTd_whenATdWasRefusedThreeYearsAfterATwelveYearOldTd() {
        Prevention adult = adultWith("Td", 12, "Tdap", 15);
        adult.addPreventionItem(declined("Td", 3, false));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(REPEAT_TD).doesNotContain(NEEDS_TD, ADULT_TDAP);
    }

    @Test
    void shouldStillRemindOfARepeatTd_whenATdWasRecordedIneligibleThreeYearsAfterATwelveYearOldTd() {
        Prevention adult = adultWith("Td", 12, "Tdap", 15);
        adult.addPreventionItem(declined("Td", 3, true));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(REPEAT_TD).doesNotContain(NEEDS_TD, ADULT_TDAP);
    }

    @Test
    void shouldStillAskForATd_whenATdIpvWasRefusedThreeYearsAfterATwelveYearOldTdIpv() {
        Prevention adult = adultWith("Td-IPV", 12, "Tdap", 15);
        adult.addPreventionItem(declined("Td-IPV", 3, false));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(NEEDS_TD).doesNotContain(REPEAT_TD, ADULT_TDAP);
    }

    @Test
    void shouldStillAskForATd_whenATdapIpvWasRecordedIneligibleThreeYearsAfterATwelveYearOldTdIpv() {
        Prevention adult = adultWith("Td-IPV", 12, "Tdap", 15);
        adult.addPreventionItem(declined("Tdap-IPV", 3, true));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(NEEDS_TD).doesNotContain(REPEAT_TD, ADULT_TDAP);
    }

    @Test
    void shouldAskForAFirstTd_whenTheOnlyTdRecordIsARefusal() {
        // A refused Td is not a Td on file: the first-Td reminder, not the repeat, after a 12-year-old Td-IPV.
        Prevention adult = adultWith("Td-IPV", 12, "Tdap", 15);
        adult.addPreventionItem(declined("Td", 3, false));
        assertThat(fireRules(adult).getWarnings()).containsOnlyOnce(NEEDS_TD).doesNotContain(REPEAT_TD, ADULT_TDAP);
    }

    // The teen Tdap ("Tdap 1", "Tdap 2") stops for a Tdap given, for a refused or "ineligible" Tdap dated at 14 or
    // later, and for a Tdap marked "never remind" (#5048, as the header's clinical sign-off says: a teen who cannot
    // have the Tdap is not reminded again).

    /** A Tdap record dated the given years ago, saved as refused or "ineligible", with "never remind" as given. */
    private static PreventionItem declinedTdap(int yearsAgo, boolean ineligible, boolean neverRemind) {
        io.github.carlos_emr.carlos.commn.model.Prevention record = new io.github.carlos_emr.carlos.commn.model.Prevention();
        record.setPreventionType("Tdap");
        record.setPreventionDate(yearsAgo(yearsAgo));
        if (ineligible) {
            record.setIneligible(true);
        } else {
            record.setRefused(true);
        }
        record.setNever(neverRemind);
        return new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), null));
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenAFifteenYearOldsTdapWasRefusedToday() {
        Prevention teen = personWith(15);
        teen.addPreventionItem(declinedTdapToday(false));
        assertThat(fireRules(teen).getWarnings()).doesNotContain(NEEDS_TDAP, NEEDS_TD, REPEAT_TD);
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenAFifteenYearOldsTdapWasRecordedIneligibleToday() {
        Prevention teen = personWith(15);
        teen.addPreventionItem(declinedTdapToday(true));
        assertThat(fireRules(teen).getWarnings()).doesNotContain(NEEDS_TDAP, NEEDS_TD, REPEAT_TD);
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenTheTdapIsMarkedNeverRemind() {
        // Refused at 12, before the teen window, so only "never remind" can stop the reminder at 15.
        Prevention teen = personWith(15);
        teen.addPreventionItem(declinedTdap(3, false, true));
        assertThat(fireRules(teen).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenAFifteenYearOldHadTheTdap() {
        assertThat(fireRules(personWith(15, "Tdap", 0)).getWarnings()).doesNotContain(NEEDS_TDAP, ADULT_TDAP);
    }

    @Test
    void shouldStillAskForTheTeenTdap_whenTheOnlyRefusalWasDatedBeforeFourteen() {
        // A refusal at 12 is not a decline of the teen dose.
        Prevention teen = personWith(15);
        teen.addPreventionItem(declinedTdap(3, false, false));
        assertThat(fireRules(teen).getWarnings()).containsOnlyOnce(NEEDS_TDAP);
    }

    @Test
    void shouldNotAskForTheTeenTdap_whenItWasRefusedAfterASchoolBoosterTenYearsOld() {
        // "Tdap 1": the 4-6-year booster is 11 years old, and the teen Tdap was refused today.
        Prevention teen = personWith(15, "DTaP-IPV", 11);
        teen.addPreventionItem(declinedTdapToday(false));
        assertThat(fireRules(teen).getWarnings()).doesNotContain(NEEDS_TDAP);
    }

    // DTaP-IPV is a childhood product (#5048): its next-date reminders ("DTaP-IPV 2.1", "3.1", "4.1") stop at 7, so
    // an adult's old record raises no DTaP-IPV reminder beside the adult Tdap.

    @Test
    void shouldAskOnlyForTheAdultTdap_whenAnAdultHasOneOldDtapIpv() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(30, "DTaP-IPV", 2)).getWarnings())
                .doesNotContain(SECOND_DTAP_IPV).containsOnlyOnce(ADULT_TDAP);
    }

    @Test
    void shouldAskOnlyForTheAdultTdap_whenAnAdultHasTwoOldDtapIpv() {
        assertThat(fireRules(personWithDosesAtAgeInMonths(30, "DTaP-IPV", 2, 4)).getWarnings())
                .doesNotContain(THIRD_DTAP_IPV).containsOnlyOnce(ADULT_TDAP);
    }

    @Test
    void shouldStillAskForTheSecondDtapIpv_whenASixYearOldHasOneDose() {
        assertThat(fireRules(personWithOverdueFollowUp(yearsAgo(6), "DTaP-IPV", 2)).getWarnings()).contains(SECOND_DTAP_IPV);
    }

    @Test
    void shouldNotAskForTheSecondDtapIpv_whenASevenYearOldHasOneDose() {
        assertThat(fireRules(personWithOverdueFollowUp(yearsAgo(7), "DTaP-IPV", 2)).getWarnings()).doesNotContain(SECOND_DTAP_IPV);
    }

    @Test
    void shouldStillAskForTheSecondDtapIpv_atEightyThreeMonths() {
        assertThat(fireRules(personWithOverdueFollowUp(bornMonthsAgo(83), "DTaP-IPV", 2)).getWarnings()).contains(SECOND_DTAP_IPV);
    }

    @Test
    void shouldStillAskForTheThirdDtapIpv_whenASixYearOldHasTwoDoses() {
        assertThat(fireRules(personWithOverdueFollowUp(yearsAgo(6), "DTaP-IPV", 2, 4)).getWarnings()).contains(THIRD_DTAP_IPV);
    }

    @Test
    void shouldNotAskForADtapIpvDose_whenTheBirthDateIsUnknown() {
        Prevention unknown = new Prevention("M", null);
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_MONTH, -1);
        unknown.addPreventionItem(new PreventionItem("DTaP-IPV", yearsAgo(5), "0", yesterday.getTime()));
        assertThat(fireRules(unknown).getWarnings()).doesNotContain(SECOND_DTAP_IPV, THIRD_DTAP_IPV);
    }

    @Test
    void shouldAskOnlyForTheTeenTdap_whenAFifteenYearOldHadFourDtapIpvDosesByAgeFour() {
        // The teen dose is the Tdap: no DTaP-IPV reminder at 14 or later ("DTaP-IPV 6" removed, #5048).
        assertThat(fireRules(personWithDosesAtAgeInMonths(15, "DTaP-IPV", 2, 4, 6, 18)).getWarnings())
                .containsOnlyOnce(NEEDS_TDAP).doesNotContain(THIRD_DTAP_IPV, SECOND_DTAP_IPV);
    }

    /** A date the given whole calendar months before today (clamped to a month's last day), plus some days. */
    private static Date monthsAgo(int months, int plusDays) {
        return Date.from(java.time.LocalDate.now().minusMonths(months).plusDays(plusDays).atStartOfDay()
                .atZone(java.time.ZoneId.systemDefault()).toInstant());
    }

    /** A 70-year-old with a plain Tdap given the given calendar months ago (plus days), and other vaccines in years. */
    private static Prevention adultWithTdapMonthsOld(int months, int plusDays, Object... otherTypeAndYearsAgo) {
        Prevention prev = adultWith(otherTypeAndYearsAgo);
        prev.addPreventionItem(new PreventionItem("Tdap", monthsAgo(months, plusDays)));
        return prev;
    }

    // The Tdap clock of both Td rules counts calendar months without the drift of the legacy count (#5048): the
    // exact edge in months, for a plain Tdap (the adult Tdap was given at 60, so the 10-year Td rules decide).

    @Test
    void shouldAskForATd_whenThePlainTdapIsExactlyOneHundredTwentyMonthsOld() {
        assertThat(fireRules(adultWithTdapMonthsOld(120, 0)).getWarnings())
                .contains(NEEDS_TD).doesNotContain(ADULT_TDAP, REPEAT_TD);
    }

    @Test
    void shouldNotAskForATd_whenThePlainTdapIsThreeDaysShortOfOneHundredTwentyMonths() {
        // 119 months and a few days: no Td, and no adult Tdap either (it was given at 60).
        assertThat(fireRules(adultWithTdapMonthsOld(120, 3)).getWarnings())
                .doesNotContain(NEEDS_TD, REPEAT_TD, ADULT_TDAP);
    }

    @Test
    void shouldNotAskForATd_whenThePlainTdapIsOneHundredNineteenMonthsOld() {
        assertThat(fireRules(adultWithTdapMonthsOld(119, 0)).getWarnings())
                .doesNotContain(NEEDS_TD, REPEAT_TD, ADULT_TDAP);
    }

    @Test
    void shouldAskForARepeatTd_whenTheTdIsTwelveYearsOldAndThePlainTdapExactlyOneHundredTwentyMonthsOld() {
        assertThat(fireRules(adultWithTdapMonthsOld(120, 0, "Td", 12)).getWarnings())
                .contains(REPEAT_TD).doesNotContain(NEEDS_TD, ADULT_TDAP);
    }

    @Test
    void shouldNotAskForARepeatTd_whenThePlainTdapIsThreeDaysShortOfOneHundredTwentyMonths() {
        // The Td is old enough; the Tdap, under 120 months, holds the repeat Td back.
        assertThat(fireRules(adultWithTdapMonthsOld(120, 3, "Td", 12)).getWarnings())
                .doesNotContain(REPEAT_TD, NEEDS_TD, ADULT_TDAP);
    }
}
