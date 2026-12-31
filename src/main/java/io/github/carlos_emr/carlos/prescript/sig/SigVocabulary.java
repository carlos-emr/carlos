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
package io.github.carlos_emr.carlos.prescript.sig;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The words directions are written with, grouped by what they do.
 *
 * <p>Every word of a direction has to be used by a phrase or be known to say nothing about how much
 * is taken; a direction with any other word in a dosing clause gets no calculated quantity. The
 * groups below are therefore a safety decision, not a style list. A word belongs to
 * {@link #REMARKS} or {@link #LINKING_WORDS} only when leaving it out can never change the amount;
 * a word that can, such as {@code extra} or {@code alternate}, belongs to
 * {@link #SCHEDULING_WORDS}, and one nobody has classified stays unknown.
 *
 * <p>Words are in the agreed lower-case spelling that {@link SigLexer} gives a token.
 *
 * @since 2026-12-22
 */
final class SigVocabulary {

    /** Words between the first and the last of numbered days or weeks. */
    static final Set<String> RANGE = Set.of("-", "to", "through", "thru", "until", "till", "til");

    /** Words that say how a dose is given; one of them opens a dose. */
    static final Set<String> METHODS = words("take takes taking took apply instill inhale insert use inject give"
            + " giving rub chew dissolve place swallow spray administer gargle swish put massage drink"
            + " suck dose", "rub well in");

    /** Words that lead a remark about place, time or purpose: {@code for pain}, {@code around the ankle}. */
    static final Set<String> PREPOSITIONS = words("for to with into onto on in around over under after before until"
            + " throughout via near between due through against behind during from because per by inside starting start"
            + " beginning begin started");

    /** What the patient does with the drug besides taking it: {@code swallow with water}, {@code rinse and spit}. */
    static final Set<String> TECHNIQUES = words("spit swallow rinse cover mix blend wipe blot press leave expectorate"
            + " gargle swish stir massage rub wash wait hold allow let discard dilute sprinkle chew suck shake drink"
            + " aim");

    /** What a dose is for, after {@code to}: {@code take 1 to relieve pain}. */
    static final Set<String> PURPOSES = words("relieve treat prevent control help ease reduce manage improve lower keep"
            + " maintain avoid stop promote aid");

    /** Events a single dose is timed by: {@code 30 minutes before the procedure}. */
    static final Set<String> EVENTS = words("appointment procedure surgery dental dentist flight exam test scan mri ct"
            + " imaging treatment operation intervention colonoscopy chemotherapy chemo vaccination injection contrast"
            + " biopsy endoscopy gastroscopy cystoscopy bronchoscopy sigmoidoscopy hysteroscopy angiogram ultrasound"
            + " extraction extractions insertion travel travelling traveling trip departure");

    /** Events that come back, nobody writes how often. */
    static final Set<String> REPEATED_EVENTS = words("chemo chemotherapy treatment injection travel travelling"
            + " traveling trip departure");

    /** Words of a visit, a call or a test after which a new prescription is written. */
    static final Set<String> VISITS = words("visit appointment appt follow followup follow-up fu rtc rv return"
            + " review reassess re-assess reevaluate re-evaluate recheck call book lab labs bloodwork bw");

    /** Lab and perioperative words that indicate a one-day event hold rather than a chronic dose omission. */
    static final Set<String> EVENT_HOLD_TARGETS = words("lab labs bloodwork blood bw op preop postop");

    /** Words that remark on a dose and never change its amount. */
    static final Set<String> REMARKS = words("well slowly gently evenly thinly generously sparingly liberally topically"
            + " externally thin layer film affected area areas skin scalp face water directly again regularly"
            + " consistently directed instructed prescribed tolerated discussed advised food empty stomach fasting"
            + " awake spaced equally along long term chronic acute regular strictly preferably ideally immediately"
            + " promptly same place time times-of-day necessary pain nausea itching itch rash cough fever infection"
            + " wheeze sleep anxiety headache allergies constipation heartburn reflux generic brand only then and be"
            + " your his her their this that these it them they you he she daily-dose maintenance therapy treatment"
            + " regimen course cream ointment gel lotion solution suspension syrup liquid oil foam shampoo powder paste"
            + " elixir emulsion inhaler contents content mixed mix dissolved diluted crushed swish swallow spit gargle"
            + " single separate remaining entire am pm wake waking arising upright standing sitting supine lying"
            + " internally sublingually buccally intravaginally clean dry intact alternate-sites ok okay also hours'"
            + " inhalation application injection infusion vitamin vit extended modified sustained controlled immediate"
            + " delayed prolonged release releasing retard xr er sr cr mr xl ir dr ec la odt continuous continuously"
            + " ongoing indefinitely lifelong apart chewable coated enteric sublingual buccal vaginal rectal nasal"
            + " transdermal dissolvable dispersible orodispersible effervescent metered medicated scored soft white"
            + " whole odb otc eap wsib claim covered coverage insurance private special authority approved pending"
            + " approval medically formulary nonformulary renewal renewed prescription prescriptions rx med meds"
            + " medication medications medicine trial sample samples given medscheck scheduled ud utd ut dict mdu short"
            + " indication dx diagnosis reason hx aware informed counselled counseled reviewed consent obtained verbal"
            + " risks benefits side effects parents mother father caregiver thank thanks many asap urgent urgently"
            + " spacer aerochamber drowsiness dizziness dairy lightly tightly hospital discharge home enough supply"
            + " early last thing gone finished finish postop preop op operatively renally nkda nka previous current"
            + " present name causes contraindicated very ever slightly opening bedside working packed pocket burning"
            + " trouble turning batch cuff catch atc bolus opened sprinkled yogurt yoghurt applesauce pudding"
            + " pregnant chewed swallowed neb nebs nebulized nebulised inj unprotected");

    /** Words that only link the parts of a direction. */
    static final Set<String> LINKING_WORDS = words("please patient pt basis to should must start starting begin"
            + " initially first continue resume taken the with by sig directions duration course about approximately"
            + " approx only just each in on at a an of x for from new usual total is as up will need needs scheme"
            + " schema frequency freq route dosage dosing dose doses administration");

    /** Before a length these words make it a moment, not a course: {@code in 7 days}, {@code past 2 weeks}. */
    static final Set<String> BEFORE_A_MOMENT = words("in within after every before past last since of first by until");

    /** Words that open advice to the patient, not a dose: {@code see}, {@code store}, {@code recheck}. */
    static final Set<String> ADVICE = words("drink see call check recheck return wait rinse store shake finish complete"
            + " wash keep discard monitor follow contact report repeat may can watch space allow eat rest stay wear"
            + " limit remember try ensure make bring review reassess refrigerate refill refills repeats remove rotate"
            + " clean press tilt breathe exhale crush seek go book stop discontinue caution warning works replace test"
            + " measure weigh record sunscreen fu rtc rv appt appointment cancel remain sit reevaluate ophtho"
            + " ophthalmology ophthalmologist optometry optometrist dermatology dermatologist cardiology cardiologist"
            + " target goal fax faxed protect counsel bill lie lying spf");

    /** Labels for repeats on a prescription. Singular "repeat" can also be a dosing instruction. */
    static final Set<String> REFILLS = words("repeats refill refills rf rfs rpt rpts r\u00e9p\u00e9titions repetitions");

    /** What a powder is mixed with or a tablet taken with. */
    static final Set<String> DRINKS = words("water juice liquid fluid fluids milk saline beverage formula coffee tea"
            + " broth soda gatorade");

    /** Things that are measured but never dispensed: {@code 8 oz of water}, {@code 70 kg}. */
    static final Set<String> OTHER_MEASURES = words("oz ounce ounces glass glasses cup cups % kg lb lbs mmhg degrees"
            + " years yrs breath breaths refill refills rf rfs repeat repeats rpt rpts l litre litres liter liters cm"
            + " mm inch inches calories");

    /** Words that change how much is taken; left unread in a dosing clause, they withhold the quantity. */
    static final Set<String> SCHEDULING_WORDS = words("except other another alternate alternating alternately"
            + " alternatively double extra additional every twice thrice times cycle cycles phase divided instead otherwise"
            + " fortnightly q hrly hourly odd alternative alternated cyclic cyclical variable split splits halve halved"
            + " loading intakes intermittent intermittently sometimes occasionally sporadically irregularly qad");

    /** Verbs that change a dose, or something else: {@code taper}, {@code reduce sun exposure}. */
    static final Set<String> CHANGES = words("increase decrease reduce titrate uptitrate taper double adjust wean halve"
            + " split cut vary modify change");

    /** Days that come when something else happens, so nobody can count them: {@code on dialysis days}. */
    static final Set<String> EVENT_DAYS = words("dialysis hemodialysis haemodialysis hd treatment chemo chemotherapy"
            + " infusion clinic work working school odd even sick exercise workout travel");

    /** Words about packing and handing out, addressed to the pharmacy. */
    static final Set<String> PACKING_WORDS = words("dispense dispensing dispensed disp deliver delivered delivery"
            + " blister bubble dosette dossette compliance pack packs packaging pharmacy fill fills pickup qty mitte"
            + " witnessed observed supervised dwi");

    /**
     * What a product is packed in: after a weight or a volume it says how much was handed out, not how much to take.
     */
    static final Set<String> CONTAINERS = words("tube tubes bottle bottles btl jar jars box boxes container containers"
            + " canister canisters bag bags carton cartons inhaler inhalers puffer puffers device devices kit kits");

    /** Words that say how much without a measure: {@code thin layer}, {@code small amount}. */
    static final Set<String> ROUGH_SIZES = words("thin small generous liberal light thick sufficient tiny pea pea-sized"
            + " pea-size");
    static final Set<String> ROUGH_AMOUNTS = words("layer film amount coat coating quantity");

    /** What a tablet or a pen looks like: {@code 1 white tablet}, {@code 1 tab daily (yellow)}. */
    static final Set<String> LOOKS = words("white pink blue yellow green red orange purple brown grey gray beige small"
            + " round oval prefilled");

    /** Words that may stand between an amount and its unit: {@code 1 chewable tablet}. */
    static final Set<String> UNIT_ADJECTIVES = joined(LOOKS, words("chewable whole full entire sublingual coated"
            + " vaginal rectal nasal oral heaping heaped rounded scored dissolvable dispersible orodispersible metered"
            + " level"
            + " of the transdermal effervescent er xr sr cr la xl ec ds micro soft medicated single",
            "extended-release", "enteric-coated", "delayed-release"));

    /** What a dose is given with: {@code using the syringe}, {@code in a prefilled pen}. */
    static final Set<String> HOLDERS = words("syringe syringes pen pens vial vials ampoule ampoules device inhaler"
            + " puffer spacer aerochamber dropper spoon applicator nebulizer nebuliser autoinjector"
            + " bottle tube mask chamber");

    /**
     * Words that number things: {@code every third day}, {@code on the first day}. Digits, as in
     * {@code 3rd}, carry their own value.
     */
    static final Map<String, Integer> ORDINALS = numbered("first second third fourth fifth sixth seventh eighth ninth"
            + " tenth eleventh twelfth");

    /** Dosing words that are worth recognising when a letter is wrong. */
    private static final Set<String> LONG_DOSING_WORDS = words("daily twice thrice every weekly monthly nightly hourly"
            + " weekday weekdays weekend weekends alternate alternating morning mornings evening evenings bedtime"
            + " double divided except monday tuesday wednesday thursday friday saturday sunday");

    /** Hours, as a unit of time. */
    static final Set<String> HOUR_WORDS = words("h hr hrs hour hours");

    /** Minutes and seconds, as units of time. */
    static final Set<String> SHORT_TIME_WORDS = words("min mins minute minutes sec secs second seconds");

    /** How many days each written unit of time counts for; a month is 30 days and a year 365. */
    static final Map<String, Integer> DAYS_IN = counts("d day days day's", 1, "w wk wks week weeks week's", 7,
            "m mo mos mth mths mnth mnths month months month's", 30, "yr yrs year years year's", 365,
            "fortnight fortnights", 14);

    /** Days of the week as written. */
    static final Map<String, DayOfWeek> WEEKDAYS = buildWeekdays();

    /** Months as written in a date. */
    static final Set<String> MONTHS = words("january february march april may june july august september october"
            + " november december jan feb mar apr jun jul aug sep sept oct nov dec");

    /** Named parts of the day as written; a meal stands for its time of day. */
    static final Map<String, DayMoment.Part> DAY_PARTS = buildDayParts();

    /** Parts of the body that come in pairs or more and are not eyes, ears or nostrils. */
    static final Set<String> LIMBS = words("knee knees arm arms hand hands foot feet leg legs elbow elbows shoulder"
            + " shoulders ankle ankles wrist wrists side sides axilla axillae armpit armpits underarm underarms buttock"
            + " buttocks thigh thighs heel heels breast breasts hip hips cheek cheeks nipple nipples toe toes finger"
            + " fingers nail nails toenail toenails joint joints");

    /** Places on the body where a cream goes. */
    static final Set<String> SKIN = words("skin area areas site sites face scalp back chest neck rash lesion lesions"
            + " wound wounds lip lips");

    /** Things that are measured, not taken; a clause about one is monitoring. */
    static final Set<String> MEASUREMENTS = words("bp sbp dbp inr spo2 bg pulse glucose temperature temp a1c hba1c"
            + " egfr crcl tsh ldl lft lfts cbc cbcs creatinine ferritin psa lytes glucometer accucheck accuchecks cbg"
            + " cbgs fingerstick fingersticks fingerprick fingerpricks", "heart rate", "blood pressure",
            "blood glucose", "blood sugar", "blood sugars", "blood work", "blood test", "blood tests", "o2 sat",
            "o2 sats");

    /** Codes and count words that are read by the schedule rules alone. */
    static final Set<String> SCHEDULE_CODES = words("bid bd bds tid tds qid qds od qd daily everyday qhs hs"
            + " nightly qam qpm qod eod qow eow qday qdaily qwk qw weekly qweekly qweek monthly qmonthly qmonth"
            + " biweekly mwf weekday weekdays workday workdays weeknight weeknights weekend weekends tiw biw stat now"
            + " today tonight immediately once twice thrice"
            + " time times prn ac pc po sl im sc sq iv pr pv inh top os ou au needed required meals meal eye eyes ear"
            + " ears nostril nostrils nare nares or no not do then off cycle max maximum exceed more than if when"
            + " unless");

    private static final Set<String> KNOWN = buildKnown();

    /** A refill count is neither a treatment day nor a length. */
    static boolean isRefillCount(SigTokens tokens, int i) {
        return tokens.isNumber(i) && (tokens.in(i + 1, REFILLS) || tokens.is(i + 1, "repeat"));
    }

    private SigVocabulary() {
    }

    /**
     * Whether a word of two or more letters means something to the grammar. The lexer uses this to
     * tell {@code tab2} (a word and a number) from {@code b12} (a name).
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} when the word is in one of the groups
     */
    static boolean isKnown(String word) {
        return word.length() > 1 && KNOWN.contains(word);
    }

    /**
     * Whether a word of any length means something to the grammar.
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} when the word is in one of the groups
     */
    static boolean hasMeaning(String word) {
        return KNOWN.contains(word);
    }

    /**
     * Whether a word names more than one of the {@link #LIMBS}.
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} for {@code knees} and {@code feet}
     */
    static boolean isSeveralLimbs(String word) {
        return LIMBS.contains(word) && (word.endsWith("s") || word.equals("feet") || word.endsWith("ae"));
    }

    /**
     * Whether an unknown word is a dosing word with one or two letters wrong: {@code alternte}, {@code weekdys}. Such a
     * word is reported to the prescriber and never guessed at.
     *
     * @param word String agreed lower-case spelling
     * @return boolean {@code true} when it is nearly a dosing word or a unit
     */
    static boolean isNearlyDosing(String word) {
        return !hasMeaning(word) && (Spelling.isNearly(word, LONG_DOSING_WORDS) || DoseUnit.isNearly(word));
    }

    private static Set<String> joined(Set<String> first, Set<String> second) {
        Set<String> all = new HashSet<>(first);
        all.addAll(second);
        return Set.copyOf(all);
    }

    private static Set<String> words(String spaced, String... phrases) {
        Set<String> all = new HashSet<>(Arrays.asList(spaced.split(" ")));
        all.addAll(Arrays.asList(phrases));
        return Set.copyOf(all);
    }

    private static Map<String, Integer> numbered(String spaced) {
        Map<String, Integer> all = new HashMap<>();
        for (String word : spaced.split(" ")) {
            all.put(word, all.size() + 1);
        }
        return Map.copyOf(all);
    }

    private static Map<String, Integer> counts(Object... wordsAndDays) {
        Map<String, Integer> all = new HashMap<>();
        for (int i = 0; i < wordsAndDays.length; i += 2) {
            for (String word : ((String) wordsAndDays[i]).split(" ")) {
                all.put(word, (Integer) wordsAndDays[i + 1]);
            }
        }
        return Map.copyOf(all);
    }

    private static Map<String, DayOfWeek> buildWeekdays() {
        Map<String, DayOfWeek> map = new HashMap<>();
        weekdays(map, DayOfWeek.MONDAY, "mon monday mondays qmon qmonday");
        weekdays(map, DayOfWeek.TUESDAY, "tue tues tuesday tuesdays qtue qtues qtuesday");
        weekdays(map, DayOfWeek.WEDNESDAY, "wed weds wednesday wednesdays qwed qwednesday");
        weekdays(map, DayOfWeek.THURSDAY, "thu thur thurs thursday thursdays qthu qthur qthurs qthursday");
        weekdays(map, DayOfWeek.FRIDAY, "fri friday fridays qfri qfriday");
        weekdays(map, DayOfWeek.SATURDAY, "sat saturday saturdays qsat qsaturday");
        weekdays(map, DayOfWeek.SUNDAY, "sun sunday sundays qsun qsunday");
        return Map.copyOf(map);
    }

    private static Map<String, DayMoment.Part> buildDayParts() {
        Map<String, DayMoment.Part> map = new HashMap<>();
        dayParts(map, DayMoment.Part.MORNING, "morning mornings morn am breakfast qam mane");
        dayParts(map, DayMoment.Part.NOON, "noon lunch lunchtime midday");
        dayParts(map, DayMoment.Part.AFTERNOON, "afternoon");
        dayParts(map, DayMoment.Part.EVENING, "evening evenings eve pm supper suppertime dinner dinnertime qpm");
        dayParts(map, DayMoment.Part.BEDTIME, "bedtime bed night nights nightly hs qhs nighttime sleep qnight nocte");
        return Map.copyOf(map);
    }

    private static Set<String> buildKnown() {
        Set<String> set = new HashSet<>();
        for (Collection<String> group
                : List.of(METHODS, PREPOSITIONS, TECHNIQUES, EVENTS, REMARKS, LINKING_WORDS, ADVICE,
                OTHER_MEASURES, SCHEDULING_WORDS, CHANGES, PACKING_WORDS, CONTAINERS, ROUGH_SIZES, ROUGH_AMOUNTS,
                UNIT_ADJECTIVES, HOUR_WORDS, SHORT_TIME_WORDS,
                DAYS_IN.keySet(), WEEKDAYS.keySet(), MONTHS, DAY_PARTS.keySet(), LIMBS, MEASUREMENTS, SCHEDULE_CODES)) {
            set.addAll(group);
        }
        DoseUnit.spellings().forEach(set::add);
        return Set.copyOf(set);
    }

    private static void weekdays(Map<String, DayOfWeek> target, DayOfWeek day, String spellings) {
        for (String word : spellings.split(" ")) {
            target.put(word, day);
        }
    }

    private static void dayParts(Map<String, DayMoment.Part> target, DayMoment.Part part, String spellings) {
        for (String word : spellings.split(" ")) {
            target.put(word, part);
        }
    }
}
