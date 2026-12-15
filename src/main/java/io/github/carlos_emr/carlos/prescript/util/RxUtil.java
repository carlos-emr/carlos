/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.prescript.util;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.common.base.Ascii;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.PrescriptionWriteException;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prescript.data.RxCodesData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class RxUtil {

    private static String defaultPattern = "yyyy/MM/dd";
    private static Locale locale = Locale.CANADA;
    private static String defaultQuantity = "30";
    private static final Logger logger = MiscUtils.getLogger();
    private static final String LOG_UTILITY_FAILURE = "Prescription utility operation failed ({})";
    private static final String METHOD_APPLY = "Apply";
    /** The lower-case form of {@link #METHOD_APPLY}, as the topical-word set and the legacy text scan compare it. */
    private static final String APPLY_WORD = "apply";
    private static final String METHOD_RUB_WELL_IN = "Rub well in";
    private static final String FREQ_WEEKLY = "Q1Week";
    private static final String FORM_TABLET = "tablet";
    private static final String FORM_TABLETS = "tablets";
    private static final String FORM_CAPSULE = "capsule";
    private static final String FORM_CAPSULES = "capsules";
    private static final String KEY_INSTRUCTION = "instruction";
    private static final String KEY_SPECIAL_INSTRUCTION = "special_instruction";
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s++");
    private static final Pattern PICKUP_TIME_PATTERN = Pattern.compile("(?:[01]?\\d|2[0-3]):[0-5]\\d");
    private static final Pattern PICKUP_DATE_PATTERN = Pattern.compile("\\d{4}-\\d{1,2}-\\d{1,2}");
    private static final Pattern LEADING_LEGACY_VERB = Pattern.compile("^(?:take|apply|rub)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEGACY_REPEATS_TOKEN = Pattern.compile("Repeats:\\s*+(?:[0-9]++(?:\\.[0-9]*+)?|\\.[0-9]*+)?\\s*+");
    private static final Pattern LEGACY_QTY_TOKEN = Pattern.compile("Qty:\\s*+(?:[0-9]++(?:\\.[0-9]*+)?|\\.[0-9]*+)?\\s*+\\w*+");
    private static final Pattern LEGACY_MITTE_TOKEN = Pattern.compile("Mitte:\\s*+(?:[0-9]++(?:\\.[0-9]*+)?|\\.[0-9]*+)?\\s*+\\w*+");
    @SuppressWarnings("java:S5843") // a vocabulary of unit spellings: the metric counts every spelling, and the match is linear
    private static final Pattern STRENGTH_UNIT = Pattern.compile(
            "(?:mc?gs?|[µμu]g|g(?:rams?|ms?)?|iu|meq|mmol|milligrams?|micrograms?"
                    + "|milliequivalents?|millimoles?|international\\s++units?)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DOSE_UNIT = Pattern.compile("(?:ml|units?|grams?|gms?|g|iu)\\b", Pattern.CASE_INSENSITIVE);
    /** Every spelling of a gram unit; "2 grams" and "2 gm" are classified exactly as "2 g". */
    private static final Set<String> GRAM_WORDS = Set.of("g", "gm", "gms", "gram", "grams");
    /** Dosage forms that are counted out one by one; a count written with one is an explicit administered count. */
    private static final Set<String> COUNTED_FORMS = Set.of("tab", "tabs", FORM_TABLET, FORM_TABLETS, "cap", "caps",
            FORM_CAPSULE, FORM_CAPSULES, "pill", "pills", "puff", "puffs", "spray", "sprays", "drop", "drops", "gtt", "gtts",
            "patch", "patches", "supp", "supps", "suppository", "suppositories", "sachet", "sachets", "packet",
            "packets", "lozenge", "lozenges", "vial", "vials", "amp", "amps", "ampoule", "ampoules", "inhalation",
            "inhalations");
    /** Units an administered volume or unit count is written in ("5 mL", "10 units"). */
    private static final Set<String> MEASURED_DOSE_UNITS = Set.of("ml", "unit", "units");
    /** A number or a fraction ("2", "0.5", "1/2") that is not part of a larger token. */
    private static final Pattern AMOUNT_TOKEN = Pattern.compile("(?<![\\w.#/-])(\\d++(?:\\.\\d++)?(?:/\\d++)?)");
    /** Wording that gives a product by mouth when no route token was parsed ("by mouth", "orally"). */
    private static final Pattern ORAL_CONTEXT = Pattern.compile(
            "\\b(?:by\\s++mouth|orally|per\\s++os|p\\.o\\.)(?!\\w)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PER_OS_ROUTE = Pattern.compile("\\bper\\s++os\\b", Pattern.CASE_INSENSITIVE);
    /** Route words the route list does not parse that give the product other than by mouth ("IV", "sq"). */
    private static final Set<String> NON_ORAL_WORDS = Set.of("iv", "im", "sc", "sq", "subq");
    /** Beginnings of words for routes other than by mouth ("subcutaneously", "injection", "inhaled"). */
    private static final List<String> NON_ORAL_WORD_STARTS = List.of("subcut", "intramuscular", "intravenous", "inject", "inh");
    /**
     * Written routes that no dose rule reads but that still say how a taper segment is given, so it
     * does not take the first segment's route ("then 1 supp rectally qhs").
     */
    private static final Set<String> OTHER_ROUTE_WORDS = Set.of("pr", "rectal", "rectally", "rectum", "vagina",
            "nasal", "nasally", "intranasal", "intranasally", "buccal", "buccally", "sublingual", "sublingually",
            "ophthalmic", "otic", "ear", "ears", "nostril", "nostrils", "transdermal", "transdermally");
    /**
     * Words after which an amount is not the dose: a vehicle or diluent ("in 100 mL", "with 250 mL"),
     * a ceiling ("max 8 tabs") or an amount to dispense ("dispense 30", "qty 30").
     */
    private static final Set<String> NOT_A_DOSE_WORDS = Set.of("in", "into", "with", "of", "mixed", "dissolved",
            "diluted", "over", "plus", "via", "max", "maximum", "limit", "upto", "dispense", "disp", "mitte", "qty",
            "quantity", "supply", "total");
    /** Phrases with the same meaning as {@link #NOT_A_DOSE_WORDS} ("up to 4 sachets", "no more than 8 tabs"). */
    private static final Set<String> NOT_A_DOSE_PHRASES = Set.of("up to", "no more than", "not more than",
            "not to exceed", "not exceeding");
    /**
     * Words that put a gram amount on the skin or the vaginal mucosa, where the grams are what is
     * applied. Rectal words are left out on purpose: a rectal gram amount is usually the strength of
     * one suppository or enema (mesalamine 1 g, 4 g/60 mL), not grams of cream.
     */
    private static final Set<String> TOPICAL_WORDS = Set.of("top", "topical", "topically", "externally", "pv",
            "vaginal", "vaginally", "intravaginal", "intravaginally", APPLY_WORD, "applied");
    /** Application sites that, after "to" or "to the", mark a topical instruction ("to knees", "to the scalp"). */
    private static final Set<String> APPLICATION_SITES = Set.of("skin", "face", "scalp", "hand", "hands", "feet",
            "foot", "knee", "knees", "elbow", "elbows", "back", "leg", "legs", "arm", "arms", "chest", "neck", "rash",
            "lesion", "lesions", "wound", "wounds", "nail", "nails", "lip", "lips");
    /** What follows "affected" in a topical instruction ("affected area", "affected skin"). */
    private static final Set<String> AFFECTED_SITES = Set.of("area", "areas", "skin", "site", "sites");
    /** A dose per kilogram or per square metre of body size, which states no fixed administered amount. */
    private static final Pattern BODY_SIZE_BASIS = Pattern.compile("(?:kg|m2|m²|m\\^2)(?!\\w)", Pattern.CASE_INSENSITIVE);
    /**
     * A number and the word after it in a product's dosage text, as the Rx page stages a strength
     * ("500.0mg") or the legacy drug-choice page does ("500.0 mg"). A match starts only where a
     * number starts and never backtracks, so a long run of digits in a stored dosage costs linear time.
     */
    @SuppressWarnings("java:S8786") // linear: the lookbehind and possessive quantifiers never backtrack (60,000 digits parse in under 1 s)
    private static final Pattern PRODUCT_STRENGTH = Pattern.compile(
            "(?<![\\d.,])(\\d++(?:\\.\\d++)?+|\\.\\d++)\\s*+([a-zµμ]++)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Runs of ASCII letters, digits and underscores: the words of an instruction, as {@code \\b} sees them. */
    private static final Pattern WORD = Pattern.compile("\\w++");
    /** A tablet form, the only dosage form a strength may be divided into halves or quarters of. */
    private static final Pattern TABLET_FORM = Pattern.compile("tab", Pattern.CASE_INSENSITIVE);
    /**
     * Tablet forms that must not be split ("TABLET (EXTENDED-RELEASE)", "TABLET (ENTERIC-COATED)"):
     * modified-release, enteric-coated, orally disintegrating, sublingual, buccal and effervescent.
     */
    private static final Pattern UNSPLITTABLE_TABLET = Pattern.compile(
            "release|enteric|disintegrat|sublingual|buccal|effervescent|\\b(?:XR|XL|ER|SR|CR|MR|DR|EC)\\b", Pattern.CASE_INSENSITIVE);
    /** A tablet, caplet or capsule form: a product counted out one by one. */
    private static final Pattern TABLET_OR_CAPSULE_FORM = Pattern.compile("tab|cap", Pattern.CASE_INSENSITIVE);
    /** A semi-solid form applied by the gram. */
    private static final Pattern TOPICAL_FORM = Pattern.compile(
            "\\b(?:cream|ointment|gel|lotion|paste|foam)\\b", Pattern.CASE_INSENSITIVE);
    /** A liquid dosage form, measured by volume rather than counted. */
    private static final Pattern LIQUID_FORM = Pattern.compile(
            "\\b(?:solution|suspension|syrup|elixir|liquid|emulsion|tincture)\\b", Pattern.CASE_INSENSITIVE);
    /**
     * The denominators of a metered product's strength ("50 mcg/act", "50 mcg/spray", "200 mcg/dose",
     * "100 mcg/metered dose"): what one actuation delivers, so the strength counts units like a
     * tablet's does. DrugRef stores it as the component's dosage unit (ACT, SPRAY, DOSE, BLISTER,
     * METERED DOSE); a volume, mass or time denominator is a concentration or a rate instead.
     */
    private static final Set<String> METERED_UNITS = Set.of("act", "actuation", "actuations", "dose", "doses", "puff",
            "puffs", "spray", "sprays", "inh", "inhalation", "inhalations", "blister", "blisters", "metered dose");
    /** More units than this per administration means the strength and the product do not match. */
    private static final BigDecimal MAX_UNITS_PER_DOSE = BigDecimal.valueOf(20);
    // A volume or time denominator is a concentration or rate even with spaces around the slash.
    private static final Pattern VOLUME_OR_RATE = Pattern.compile(
            "(?:/|per\\b)\\s*+(?:(?:[0-9]++(?:\\.[0-9]++)?+|\\.[0-9]++)\\s*+)?(?:ml|millilit(?:re|er)s?|lit(?:re|er)s?|l|h|hrs?|hours?|days?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CONCENTRATION_SEPARATOR = Pattern.compile("(?:/|per\\b)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final String COUNT = "(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|[0-9]++(?:\\.[0-9]++)?)";
    private static final Map<String, String> WORD_NUMBERS = Map.ofEntries(
            Map.entry("zero", "0"), Map.entry("one", "1"), Map.entry("two", "2"), Map.entry("three", "3"),
            Map.entry("four", "4"), Map.entry("five", "5"), Map.entry("six", "6"), Map.entry("seven", "7"),
            Map.entry("eight", "8"), Map.entry("nine", "9"), Map.entry("ten", "10"));
    // A comma between digits may be a decimal or a thousands separator. Never use only one side.
    private static final Pattern NUMERIC_COMMA = Pattern.compile("[0-9],[0-9]");
    private static final Pattern MIXED_HALF = Pattern.compile(
            "\\b(" + COUNT + ")\\s++and\\s++(?:a\\s++|one\\s++)?half\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MIXED_FRACTION = Pattern.compile(
            "\\b" + COUNT + "\\h++and\\h++[0-9]++/[0-9]++\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WRITTEN_FRACTION = Pattern.compile(
            "\\b(?:one\\s++|a\\s++)?(half|quarter)\\b(?=\\s++(?:(?:of\\s++)?a\\s++)?(?:tab(?:let)?s?|capsules?|ml)\\b)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MIXED_JOIN = Pattern.compile("and\\s++", Pattern.CASE_INSENSITIVE);
    private static final Pattern RANGE_BOUND = Pattern.compile(COUNT + "|\\.[0-9]++", Pattern.CASE_INSENSITIVE);
    private static final Pattern RANGE_SEPARATOR = Pattern.compile("\\s*+(?:[-–—]|\\b(?:to|or)\\b)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern AS_NEEDED = Pattern.compile(
            "\\b(?:p\\.?r\\.?n|as\\s++(?:needed|required)|when\\s++needed)\\b", Pattern.CASE_INSENSITIVE);
    private static final String PERIOD = "\\s*+(?:(?:/|per|a|each|every|-)\\s*+)?(daily|day|weekly|wkly|week|monthly|month)(?![a-z])";
    // Consume the entire phrase before matching its last word ("twice weekly" is two doses per week).
    private static final Pattern WRITTEN_FREQUENCY = Pattern.compile(
            "(?:(once|twice|thrice)|(" + COUNT + ")\\s*+(?:x|times?|doses?))" + PERIOD, Pattern.CASE_INSENSITIVE);
    private static final Pattern DOSE_COUNT = Pattern.compile("[1-9][0-9]?");
    // Keep the interval and its unit together, so "once every 2 weeks" cannot mean twice weekly.
    private static final Pattern INTERVAL = Pattern.compile(
            "(?:(once|twice|thrice|" + COUNT + "\\s*+(?:x|times?|doses?))\\s++)?every\\s++(?:(" + COUNT + "|twelve|twenty-four)\\s*+)?(hours?|hrs?|h|days?|weeks?|wks?|months?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final String SHORT_FREQUENCY =
            "(?:[BTQ](?:ID|\\.I\\.D\\.?)|Q(?:1|2|1-2|3-4|4|4-6|6|8|12)H|QAM|QPM|QHS|Q[12]Week|Q[13]Month"
            + "|weekly|monthly|daily)";
    private static final String RANGE_JOIN = "\\s*+(?:[-–—/]|to|or)\\s*+";
    // A range can share its unit ("2 or 3 times daily") or use adverbs ("once or twice a week").
    // Check both ends before a search for a single frequency can consume just the last one.
    private static final Pattern FREQUENCY_RANGE = Pattern.compile(
            "\\b(?:(?:once|twice|thrice|" + COUNT + "(?:\\s*+(?:x|times?))?)"
            + RANGE_JOIN + WRITTEN_FREQUENCY.pattern() + "|"
            + SHORT_FREQUENCY + RANGE_JOIN + SHORT_FREQUENCY + "(?![a-z]))", Pattern.CASE_INSENSITIVE);
    // A maximum can qualify an interval, but is not itself another daily schedule.
    // Keep the marker even when we cannot parse the full limit. A partial match needs manual review.
    private static final Pattern DAILY_LIMIT = Pattern.compile(
            "\\b(?:(?:max(?:imum)?|limit)\\b[.:]?(?:\\s++(?:of|to))?|(?:not\\s++to|do\\s++not)\\s++exceed\\b"
            + "|(?:no|(?:not|never)(?:\\s++(?:take|use|give))?)\\s++more\\s++than\\b|up\\s++to\\b)"
            + "(?:\\s++(" + COUNT + ")(?:\\s*+([a-z]++))?\\s*+"
            + "(?:daily|(?:per|a|each|/|in\\s++(?:a|one|any))\\s*+day|(?:in|per|/)\\s*+(?:(?:any|a)\\s++)?24[\\s-]*+(?:hours?|hrs?|h))\\b)?",
            Pattern.CASE_INSENSITIVE);
    // The first endpoint can omit AM or PM. Two fixed times joined by "and" only form a window after "between".
    private static final String CLOCK_TIME =
            "(?:[0-9]{1,2}(?::[0-9]{2})?\\h*+[ap]\\.?m\\.?|[0-9]{1,2}:[0-9]{2}|[0-2][0-9][0-5][0-9])";
    private static final String CLOCK_START = "(?:" + CLOCK_TIME + "|[0-9]{1,2})";
    private static final String CLOCK_WINDOW = CLOCK_START + "\\h*+(?:[-–—]|to|until|through)\\h*+" + CLOCK_TIME
            + "|between\\h++" + CLOCK_START + "\\h*+(?:and|&)\\h*+" + CLOCK_TIME
            + "|(?:from|between)\\h++[0-9]{1,2}\\h++(?:to|and)\\h++(?:1[3-9]|2[0-4])";
    private static final String WEEKDAY = "(?:(?:mon|tues|wednes|thurs|fri|satur|sun)day|mon|tues?|weds?|thu(?:rs?)?|fri|sat|sun)";
    // A course start and a precaution about sunlight do not restrict the days of administration.
    private static final Pattern NON_SCHEDULE_DAY = Pattern.compile(
            "\\b(?:(?:start(?:s|ing)?|begin(?:s|ning)?)(?:\\h++on)?\\h++" + WEEKDAY
            + "|(?:avoid|the)\\h++sun|sun\\h++exposure)\\b", Pattern.CASE_INSENSITIVE);
    // A uniform interval like Q2H counts the entire day and cannot express a time window.
    private static final Pattern VARIABLE_SCHEDULE = Pattern.compile(
            "\\b(?:(?:while|when)\\s++awake|waking\\s++hours|except|weekdays?|weekends?"
            + "|" + WEEKDAY + "s?|m\\h*+[-–—]\\h*+f|m/?w/?f"
            + "|" + CLOCK_WINDOW
            + "|(?:alternate|alternating|odd|even)[\\s-]++(?:days|weeks)|on\\s++days?\\s++[0-9]++"
            + "|every[\\s-]++(?:other|second|third|fourth|fifth|sixth|seventh|[0-9]++(?:st|nd|rd|th))[\\s-]++(?:day|week)"
            + "|(?:and|plus)\\s++(?:take\\s++)?(?:an?\\s++extra\\s++|(?:" + COUNT + "|1/2|half)\\s*+)"
            + "(?:tab(?:let)?s?|caps?(?:ules?)?|puffs?|ml|units?|at\\s++(?:night|bedtime)))\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DAYTIME_RESTRICTION = Pattern.compile(
            "\\b(?:during\\s++(?:the\\s++)?day(?:time)?|daytime(?:\\s++(?:hours|only))?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOURLY_FREQUENCY_CODE = Pattern.compile("^Q[0-9]+(?:-[0-9]+)?H$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NON_EYE_PAIR = Pattern.compile("\\b(?:per|each)\\s++(?:ear|nostril)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ALTERNATE_DURATION = Pattern.compile(
            "\\b[0-9]++(?:\\s*+(?:days?|weeks?|months?|[dwm]))?\\s*+(?:to|or|[-–—])\\s*+[0-9]++\\s*+(?:days?|weeks?|months?|[dwm])\\b",
            Pattern.CASE_INSENSITIVE);
    private static final String TWICE_WEEKLY = "twice weekly";
    // A count of treatment days in each week is not the length of the course.
    private static final String WEEKLY_DAY_UNIT = "(?:days?|d)\\h*+(?:(?:a|each|per|every)\\h++|/\\h*+)(?:week|wk)";
    private static final Pattern DAYS_PER_WEEK = Pattern.compile("(?<![a-z])" + WEEKLY_DAY_UNIT + "\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WEEKLY_COURSE = Pattern.compile(
            "\\s*+[,;]?\\s*+(?:for\\s++)?([1-7]|one|two|three|four|five|six|seven)\\h*+" + WEEKLY_DAY_UNIT
            + "\\s++(?:for\\s++|[x×]\\s*+)([1-9][0-9]*+)\\h*+(weeks?|w)[.,;\\s]*+", Pattern.CASE_INSENSITIVE);
    private static final String CYCLE_AMOUNT = "(?:[0-9]++|one|two|three|four|five|six|seven|eight|nine|ten)";
    private static final Pattern ON_OFF_MARKER = Pattern.compile(
            "\\b" + CYCLE_AMOUNT + "\\h*+(?:days?|d|weeks?|wks?|w)\\h++on\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ON_OFF_COURSE = Pattern.compile(
            "\\s*+[,;]?\\s*+(?:for\\s++)?(" + CYCLE_AMOUNT + ")\\h*+(days?|d|weeks?|wks?|w)\\h++on"
            + "\\h*+(?:[,;/]|\\band\\b)?\\h*+(" + CYCLE_AMOUNT + ")\\h*+(days?|d|weeks?|wks?|w)\\h++off"
            + "(?:\\s*+[,;]?\\s*+(?:for\\s++|[x×]\\s*+)([1-9][0-9]*+)\\h*+(days?|weeks?|months?|mo|[dwm]))[.,;\\s]*+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EVERY_OTHER_WEEK_MARKER = Pattern.compile(
            "\\b(?:every[\\s-]++other[\\s-]++week|(?:alternate|alternating)[\\s-]++weeks)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EVERY_OTHER_WEEK_COURSE = Pattern.compile(
            "\\s*+[,;]?\\s*+(?:on\\s++)?(?:every[\\s-]++other[\\s-]++week|(?:alternate|alternating)[\\s-]++weeks)"
            + "(?:\\s++|[,;]\\s*+)(?:for\\s++|[x×]\\s*+)([1-9][0-9]*+)\\h*+(days?|weeks?|w|d)[.,;\\s]*+", Pattern.CASE_INSENSITIVE);
    /** OD is resolved separately because it can also name the eye. */
    private static final Pattern OD_ABBREVIATION = Pattern.compile("(?<![\\w.])O\\.?D\\.?(?![\\w.])", Pattern.CASE_INSENSITIVE);
    private static final String FREQUENCY_PHRASE = "(?:" + WRITTEN_FREQUENCY.pattern()
            + "|" + INTERVAL.pattern() + "|" + SHORT_FREQUENCY + "(?=$|[\\s,.;:]))";
    private static final Pattern EXPLICIT_FREQUENCY = Pattern.compile("(?:^|\\s|(?<=[,;:]))" + FREQUENCY_PHRASE, Pattern.CASE_INSENSITIVE);
    /** Monitoring, follow-up and supply instructions can have their own frequency. */
    private static final String FOLLOW_UP = "(?:recheck|checks?|review|reassess|monitor(?:ing)?|measure|weigh|record|test(?!\\h++strips?\\b)|follow[ -]?up|f/u|rtc"
            + "|repeat\\h++labs?|testing\\h++(?:blood|glucose|INR)"
            + "|return\\h++(?:in|to\\h++clinic|for)|discard|dispose|refrigerate|store|keep\\h++refrigerated"
            + "|replace\\h++(?:the\\h++)?bottle|use\\h++within|do\\h++not\\h++(?:keep|use\\h++after))\\b";
    private static final String STEP_JOIN = "\\b(?:then|followed by)\\b";
    private static final String SUPPLY = "(?:dispensed?|disp|qty|quantity|supply|mitte)\\b";
    private static final String MEASUREMENT = "(?:BP|INR|SpO2|O2\\h++sats?|temperature|glucose|blood\\h++(?:pressure|glucose|sugars?|work|tests?))\\b";
    private static final String CONDITION_MEASUREMENT_TEXT = "(?:BP|SBP|DBP|INR|SpO2|O2\\h++sats?|HR|heart\\h++rate|pulse|BG|temperature|glucose|blood\\h++(?:pressure|glucose|sugars?|work|tests?))\\b";
    // Require a check or a rate even after punctuation or "and". A threshold such as
    // "and BP >100" can introduce further restrictions on the dose.
    private static final String MEASUREMENT_CHECK = "(?:checks?|readings?|measurements?|monitoring|testing|in\\h++[0-9]++"
            + "|every\\h++(?:morning|evening|night)|(?:is\\h++)?(?:(?:to|should|must|will)\\h++be\\h++)?"
            + "(?:(?:re-?)?checked|monitored|measured|tested|repeated|drawn|recorded|taken|done))\\b";
    private static final String CHECK_QUALIFIER = "(?:at\\h++(?:home|(?:the\\h++)?lab)|in\\h++clinic"
            + "|\\(?(?:sitting|standing)(?:\\h++and\\h++standing)?\\)?|and\\h++(?:pulse|CBC|HR))\\s++";
    private static final String MEASUREMENT_RANGE = "[\\d.]++\\h*+[-–]\\h*+[\\d.]++\\s++";
    // A line wrap between the observation and its rate must not move its course to the medication.
    private static final Pattern MEASUREMENT_SCHEDULE = Pattern.compile(
            "\\b" + MEASUREMENT + "(?=(?:\\h*+[:,–—-]\\s*+|\\s++)(?:" + MEASUREMENT_CHECK
            + "|(?:(?<range>" + MEASUREMENT_RANGE + ")|" + CHECK_QUALIFIER + "|x\\h*+)?\\(?"
            + "(?<rate>" + FREQUENCY_PHRASE + "|" + OD_ABBREVIATION.pattern() + ")))",
            Pattern.CASE_INSENSITIVE);
    private static final String DETERMINER = "(?:(?:your|the)\\h++)?";
    private static final Pattern LAB_ORDER_MEASUREMENT = Pattern.compile(
            "\\bblood\\h++(?:work|tests?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SENTENCE_PUNCTUATION = Pattern.compile("[;!?\\r\\n]|\\.(?=\\s|\\z)");
    private static final Pattern DOSING_ABBREVIATION = Pattern.compile(
            "\\b(?:p\\.o|s\\.l|i\\.m|s\\.c|tabs?|caps?)\\z", Pattern.CASE_INSENSITIVE);
    private static final Set<String> NON_INDICATION_PRIOR_WORDS = Set.of(
            "go", "come", "return", "report", "book", "schedule", "attend", "send", "order", "arrange", "visit", "call",
            "strip", "strips", "lancet", "lancets", "meter", "glucometer", "sensor", "sensors", "cuff", "monitor", "monitors");
    private static final Set<String> MONITORING_CLAUSE_VERBS = Set.of(
            "use", "test", "check", "monitor", "measure", "record", "go", "return", "visit", "book", "schedule");
    private static final Pattern INDICATION_QUALIFIER = Pattern.compile(
            DETERMINER + "(?:(?:high|low|elevated)\\h++)?\\z", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOSE_INDICATION = Pattern.compile(
            "\\b(?:for|to\\h++(?:control|lower|manage|reduce|treat))\\h++\\z", Pattern.CASE_INSENSITIVE);
    private static final Pattern HORIZONTAL_WORD_END = Pattern.compile(
            "\\b([a-z]++)\\h{1,3}\\z", Pattern.CASE_INSENSITIVE);
    private static final Set<String> CONDITION_WORDS = Set.of("if", "when", "unless");
    private static final String CONDITION_PREFIX = "(?:if|when|unless)\\h++" + DETERMINER
            + "(?:(?:home|systolic|diastolic|fasting)\\h++)?";
    private static final Pattern DOSE_CONDITION = Pattern.compile(
            "\\b" + CONDITION_PREFIX + "\\z", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_LEAD = Pattern.compile(
            "\\b" + CONDITION_PREFIX, Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_MEASUREMENT_TOKEN = Pattern.compile(
            "\\b" + CONDITION_MEASUREMENT_TEXT, Pattern.CASE_INSENSITIVE);
    private static final String HORIZONTAL_GAP = "\\h++";
    private static final Pattern MEASUREMENT_PREFIX = Pattern.compile(
            "\\b" + MEASUREMENT + HORIZONTAL_GAP, Pattern.CASE_INSENSITIVE);
    private static final Pattern CONDITION_LEVEL = Pattern.compile(
            "(?:high|low)(?:er)?\\b", Pattern.CASE_INSENSITIVE);
    private static final String THRESHOLD_QUALIFIER =
            "(?:\\h++(?:at\\h++(?:home|(?:the\\h++)?lab)|in\\h++clinic|\\(?(?:sitting|standing)(?:\\h++and\\h++standing)?\\)?|readings?))*+";
    private static final String THRESHOLD_VERB =
            "(?:\\h++(?:is|are|remains?|stays?|drops?|falls?|rises?|goes?|exceeds?))?";
    private static final Pattern THRESHOLD_AFTER = Pattern.compile(
            THRESHOLD_QUALIFIER + THRESHOLD_VERB
            + "\\h*+(?:[<>=≤≥]|(?:above|below|over|under|high(?:er)?|low(?:er)?|(?:greater|more|less|fewer|higher|lower)\\h++than)\\b)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MEASUREMENT_INTERVAL = Pattern.compile(
            "(\\b" + MEASUREMENT + "\\h++in\\h++[0-9]++\\h++(?:hours?|days?|weeks?))\\h++then(?="
            + EXPLICIT_FREQUENCY.pattern() + ")", Pattern.CASE_INSENSITIVE);
    private static final Pattern MONITORING_ASIDE_START = Pattern.compile(
            "\\(\\h*+(?:" + FOLLOW_UP + "|" + MEASUREMENT + ")", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_NOTE = Pattern.compile(
            "(?:^|[,;.])\\h*+(?:" + MEASUREMENT + "|" + FOLLOW_UP + "|" + SUPPLY + ")", Pattern.CASE_INSENSITIVE);
    private static final String ADMINISTRATION_VERB = "(?:take|use|apply|instill|inhale|inject|insert|give)";
    private static final String SINGLE_DOSE_AMOUNT = "(?:" + COUNT + "(?:/[0-9]++)?|[¼½¾]|\\.[0-9]++|half|quarter)";
    private static final String DOSE_AMOUNT = SINGLE_DOSE_AMOUNT + "(?:\\h*+[-–—]\\h*+" + SINGLE_DOSE_AMOUNT + ")?"
            + "(?![0-9./]|\\h*+[-–—]\\h*+[0-9]|\\h*+(?:hours?|hrs?|h|days?|weeks?|wks?|months?|mos?|minutes?|mins?|seconds?|secs?|glass(?:es)?|cups?|oz)\\b)";
    // The glucose check is the use of the strip or lancet only when that supply is the dispensed item.
    private static final Pattern LEADING_SPACE = Pattern.compile("\\s*+");
    private static final Pattern LEADING_ADMIN_VERB = Pattern.compile(
            ADMINISTRATION_VERB + HORIZONTAL_GAP, Pattern.CASE_INSENSITIVE);
    private static final Pattern SUPPLY_NUMBER = Pattern.compile("[¼½¾]|\\d++(?:\\.\\d++)?|\\.\\d++");
    private static final Pattern SUPPLY_WORD_AMOUNT = Pattern.compile(
            "(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|half|quarter)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SUPPLY_RANGE_SEPARATOR = Pattern.compile(
            "\\h*+(?:[-–—]|\\b(?:to|or)\\b)\\h*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern HORIZONTAL_SPACE = Pattern.compile(HORIZONTAL_GAP);
    private static final String TEST_SUPPLY_MODIFIER_TEXT = "(?:blood\\h++(?:glucose|sugar)|glucose|ketone|urine|test)";
    private static final Pattern TEST_SUPPLY_MODIFIER = Pattern.compile(
            TEST_SUPPLY_MODIFIER_TEXT + "\\h++", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_ITEM = Pattern.compile(
            "\\b(?:strips?|lancets?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_LEAD = Pattern.compile(
            "\\h*+(?:[,;:–—-]\\h*+)?(?:(?:to|for|and)\\h++)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern DETERMINER_TOKEN = Pattern.compile(DETERMINER, Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_QUALIFIER = Pattern.compile(
            "(?:(?:fasting|post-?prandial)\\h++)?(?:(?:capillary|urine)\\h++)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEST_SUPPLY_ACTION = Pattern.compile(
            "(?:test(?:ing)?|check(?:ing)?|monitor(?:ing)?|measur(?:e|ing))\\b", Pattern.CASE_INSENSITIVE);
    private static final String ATTACHED_TEST_SUPPLY =
            "use\\h++(?:" + COUNT + "\\h++)?(?:" + TEST_SUPPLY_MODIFIER_TEXT + "\\h++)*+(?:strips?|lancets?|glucometer|meter|cuff)\\b";
    private static final Pattern ATTACHED_TEST_SUPPLY_PATTERN = Pattern.compile(
            ATTACHED_TEST_SUPPLY, Pattern.CASE_INSENSITIVE);
    private static final Pattern NOTE_SEPARATOR = Pattern.compile("(?:[,;\\r\\n]|\\.(?=\\s)|\\band\\b)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOSE_AFTER_NOTE = Pattern.compile(
            "(?:" + ADMINISTRATION_VERB + "\\h++)?" + DOSE_AMOUNT, Pattern.CASE_INSENSITIVE);
    // Dose hold detection uses small linear helpers rather than bounded lookbehinds.
    private static final Pattern HOLD_VERB = Pattern.compile("\\b(?:withhold|hold|skip|omit)\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> HOLD_NEGATION_WORDS = Set.of("not", "never", "avoid", "don't", "dont", "can't", "cant", "cannot");
    private static final Set<String> MODIFICATION_BRIDGE_VERBS = Set.of("take", "use", "give", "administer");
    private static final Pattern HOLD_TERMINAL = Pattern.compile("\\h*+(?:[.,;!)\\r\\n]|\\z)");
    private static final Pattern HOLD_NON_DOSE_OBJECT = Pattern.compile(
            "\\h++(?:(?:your\\h++)?breath|bottle|inhaler|dropper|pressure|under|in\\h++mouth|upright|meals?|breakfast|lunch|dinner|food)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HOLD_NON_DOSE_UNTIL = Pattern.compile(
            "\\h++until\\h++(?:dissolved|melted|absorbed|dry|clear|empty)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOLD_SHORT_DURATION = Pattern.compile(
            "\\h++(?:for\\h++)?(?:(?:a|an)\\h++|" + COUNT + "(?:\\h*+[-–—]\\h*+" + COUNT + ")?\\h*+)(?:seconds?|secs?|minutes?|mins?)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HOLD_DOSE_FOLLOW = Pattern.compile(
            "\\h++(?:(?:(?:the|a|an|this|that|your|next|morning|evening|night|bedtime|afternoon|noon|am|pm|hs|missed|daily|weekly|regular|scheduled|usual|subsequent|remaining|following|first|second|"
            + DOSE_AMOUNT + ")\\h++)*+(?:doses?|tab(?:let)?s?|caps?(?:ules?)?|med(?:ication|icine)?s?|drugs?|pills?|puffs?|drops?|gtts?|injections?|therapy|treatment|it)\\b"
            + "|for\\h++(?:(?:a|an)\\h++|" + COUNT + "(?![0-9.])|low\\b|high\\b|elevated\\b|bp\\b|hr\\b|inr\\b|pulse\\b|bleeding\\b|dizziness\\b|hypotension\\b|bradycardia\\b|nausea\\b|rash\\b|surgery\\b|procedure\\b)"
            + "|(?:x\\h*+)?" + COUNT + "\\h*+(?:hours?|hrs?|h|days?|d|weeks?|wks?|w)\\b"
            + "|in\\h++(?:the\\h++)?(?:morning|evening|afternoon)\\b|at\\h++(?:night|bedtime|noon)\\b"
            + "|(?:on|if|when|unless|before|after|during|until|today|tomorrow|tonight|weekends?|weekdays?|every|alternate|" + WEEKDAY + "s?)\\b)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DOSE_MODIFICATION = Pattern.compile(
            "\\b(?:increase|decrease|reduce|change|switch|titrate)(?:\\h++(?:the\\h++)?dose)?\\h++to\\h++"
            + "(?:" + DOSE_AMOUNT + "|an?\\h++extra\\b|" + FREQUENCY_PHRASE + "|" + OD_ABBREVIATION.pattern() + ")"
            + "|\\b(?:increase|decrease|reduce)(?:\\h++(?:the\\h++)?dose)?\\h++by\\h++" + DOSE_AMOUNT
            + "|\\b(?:double|halve)\\h++(?:the\\h++)?dose\\b"
            + "|\\b(?:cut|split)\\h++(?:the\\h++)?dose\\h++in\\h++half\\b"
            + "|\\b(?:extra|additional)\\h++(?:tab(?:let)?s?|caps?(?:ules?)?|puffs?|drops?|gtts?|units?|doses?)\\b"
            + "|\\b" + ADMINISTRATION_VERB + "\\h++an?\\h++extra\\b",
            Pattern.CASE_INSENSITIVE);
    // "Take with food" and "take your blood pressure" do not introduce another dose.
    private static final Pattern ADDITIONAL_DOSE = Pattern.compile(
            "\\b" + ADMINISTRATION_VERB + "\\h++(?:" + DOSE_AMOUNT + "|an?\\h++extra\\b)"
            + "|" + STEP_JOIN + "\\s*+" + DOSE_AMOUNT + "(?!\\h*+(?:times?|x)\\b)"
            + "|(?:[,;:.\\r\\n]|\\b(?:and|plus|or|otherwise)\\b)\\s*+" + DOSE_AMOUNT
            + "\\h++(?:extra\\h++)?(?:tab(?:let)?s?|caps?(?:ules?)?|puffs?|drops?|gtts?|units?|mg|ml)\\b"
            + "|" + EXPLICIT_FREQUENCY.pattern() + "\\h++(?:instead|otherwise)\\b",
            Pattern.CASE_INSENSITIVE);
    // A dispensing cadence may share an explicit course with the administration.
    private static final String COUNTED_UNIT = "(?:tab(?:let)?s?|caps?(?:ules?)?)";
    private static final Pattern DISPENSING_UNIT = Pattern.compile(COUNTED_UNIT, Pattern.CASE_INSENSITIVE);
    private static final String DISPENSE_COUNT = "([0-9]++)\\h++" + COUNTED_UNIT;
    private static final Pattern DISPENSING_SCHEDULE = Pattern.compile(
            "\\bdispensed?\\h++(?:" + WRITTEN_FREQUENCY.pattern() + "|weekly|monthly|daily|" + DISPENSE_COUNT + ")"
            + "(?=\\h++for\\h++[0-9])", Pattern.CASE_INSENSITIVE);
    private static final Pattern WRITTEN_DISPENSE_COUNT = Pattern.compile(
            "\\bdispensed?\\h++" + DISPENSE_COUNT + "(?=\\h++for\\h++[0-9]|\\h*+(?:[).;\\r\\n]|$"
            + "|,\\h*+(?:no|[0-9]++)\\h++(?:repeats?|refills?)\\b))", Pattern.CASE_INSENSITIVE);
    private static final String CLARIFY_DISPENSING = "Check the written dispensing quantity against the dose and course duration.";
    // In "dispense 30 tabs PO TID" the count precedes the administration route and schedule.
    private static final String INLINE_SUPPLY = "\\h++[0-9]++\\h++[a-z]++\\h++(?:po|sl|by\\h++mouth|orally)\\b";
    private static final Pattern NON_DOSING_CLAUSE = Pattern.compile(
            "(?:[,;.\\r\\n]\\h*+|\\band\\h++|" + STEP_JOIN + "\\s++|(?<=\\s))"
            + "(?:" + FOLLOW_UP + "|" + SUPPLY + "(?!" + INLINE_SUPPLY + "))"
            + "|(?:[,;.\\r\\n]\\h*+|\\band\\h++|" + STEP_JOIN + "\\s++)" + ATTACHED_TEST_SUPPLY
            + "|" + MONITORING_ASIDE_START.pattern(), Pattern.CASE_INSENSITIVE);
    private static final Pattern NOTE_TEXT = Pattern.compile("(?:" + NON_DOSING_CLAUSE.pattern() + ")[^.,;()\\r\\n]*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOTE_BOUND = Pattern.compile(
            "\\bup\\h++to\\h++(?:once|twice|thrice|" + COUNT + "\\h*+(?:times?|hours?|days?|weeks?|months?))\\b",
            Pattern.CASE_INSENSITIVE);
    // Ignore parenthesized dispensing notes without losing the dose or route after them.
    private static final Pattern PARENTHETICAL_SUPPLY = Pattern.compile("\\(\\h*+" + SUPPLY + "[^()]*+\\)", Pattern.CASE_INSENSITIVE);
    // Do not start inside a decimal, fraction, range, or frequency code such as Q2Week.
    private static final Pattern COURSE = Pattern.compile(
            "(?<![\\w.,/–—-])x?([0-9]++(?:\\.[0-9]++)?|\\.[0-9]++)\\s*+(days?|weeks?|months?|mo|[dwm])(?![a-z/])",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> INTERVAL_WORDS = Set.of("in", "every", "after", "within");

    /**
     * The shorthand n/7, n/52 and n/12: a duration in days, weeks or months, optionally introduced by
     * "x" or "for" ("BID x 5/7", "daily for 3/12", "bid 5/7").
     */
    private static final Pattern SHORTHAND_DURATION = Pattern.compile(
            "(?:^|\\s)(?:(x|for)\\s*+)?(\\d++)\\s*+/\\s*+(7|52|12)(?![0-9/])", Pattern.CASE_INSENSITIVE);
    /**
     * The word that joins the segments of a tapering course: "then", ", then", "followed by". Only
     * the word is matched; the spaces and comma around it stay on the segments and are trimmed
     * there, so that scanning a long run of spaces costs one step per character.
     */
    private static final Pattern TAPER_SEPARATOR = Pattern.compile(
            STEP_JOIN + "(?!\\s++(?:" + FOLLOW_UP + "|(?:spit|rinse|gargle)\\b))", Pattern.CASE_INSENSITIVE);
    private static final Pattern PER_DOSE = Pattern.compile("(?:/|per\\b)\\s*+dose\\b", Pattern.CASE_INSENSITIVE);
    /** A figure or a number word: anything in the directions that could be the dose. */
    private static final Pattern DOSE_NUMBER = Pattern.compile(
            "\\d|\\b(?:zero|one|two|three|four|five|six|seven|eight|nine|ten)\\b", Pattern.CASE_INSENSITIVE);
    /** Precompiled route token patterns (end-of-text prioritized ahead of space-delimited tokens). */
    private static final String ROUTE_TOKEN_LIST = "PO|SL|IM|SC|PATCH|TOP\\.|INH|SUPP|O\\.D\\.|O\\.S\\.|O\\.U\\.|OD|OS|OU";
    private static final Pattern ROUTE_END_PATTERN = Pattern.compile("\\s(" + ROUTE_TOKEN_LIST + ")$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ROUTE_SPACE_PATTERN = Pattern.compile("\\s(" + ROUTE_TOKEN_LIST + ")(?=\\s)", Pattern.CASE_INSENSITIVE);
    private static final Pattern OTHER_EYE_ABBREVIATION = Pattern.compile("(?<![\\w.])O\\.?[SU]\\.?(?![\\w.])", Pattern.CASE_INSENSITIVE);
    private static final Pattern FRENCH_NUMERIC_OU = Pattern.compile("\\d\\h++ou\\h++\\d");
    private static final Pattern EYE_DIRECTION = Pattern.compile("\\b(?:eyes?|ophthalmic|ocular|drops?|gtts?|instill)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern WRITTEN_EYE = Pattern.compile(
            "\\b(right|left|both|each|per|r(?:t)?\\.?|l(?:t)?\\.?)\\s++eyes?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSPECIFIED_EYE = Pattern.compile(
            "\\b(?:one|other|affected|either|single|operated|treated)\\s++eye\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern OMITTED_EYE_NOUN = Pattern.compile(
            "\\b(?:in|into|to)\\s++(?:the\\s++)?(right|left|[rl]t?\\.?)\\b(?=\\s|[,;.]|$)", Pattern.CASE_INSENSITIVE);
    // OU and O.U. name both eyes. An explicit total still takes precedence over the site count.
    private static final String BOTH_EYES = "(?:both\\s++eyes\\b|o\\.?u\\b\\.?)";
    private static final String PER_EYE_SITE = "(?:(?:each|per)\\s++eye\\b|" + BOTH_EYES + ")";
    private static final Pattern PER_EYE = Pattern.compile("\\b" + PER_EYE_SITE, Pattern.CASE_INSENSITIVE);
    private static final String DROP_COUNT = "(?:[\\d./-]++|one|two|three|four|five|six|seven|eight|nine|ten)\\s*+(?:drops?|gtts?)\\b";
    private static final String DROP_TOTAL_PREFIX = "(?:a\\s++)?total(?:\\s++of)?\\s++";
    private static final Pattern SUPPLY_LABEL = Pattern.compile(
            "(?:\\b" + SUPPLY + "|#)\\h*+(?:" + DROP_TOTAL_PREFIX + ")?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_DROP_TOTAL = Pattern.compile(
            DROP_TOTAL_PREFIX + "(?=" + DROP_COUNT + ")", Pattern.CASE_INSENSITIVE);
    private static final String ALLOCATION_SEPARATOR = "[\\s,(:;–—-]*+";
    private static final String SHARED_DOSE = "(?:in\\s++)?total"
            + "|(?:(?:to\\s++be\\s++)?(?:split|divided)(?:\\s++(?:evenly|equally))?\\s++)?(?:between|across)"
            + "|(?:split|divided)\\s++(?:(?:evenly|equally)\\s++)?(?:into|to|for)\\s++" + BOTH_EYES
            + "|(?:(?:in|into|for|to)\\s++)?" + BOTH_EYES + ALLOCATION_SEPARATOR + "(?:(?:in\\s++)?total|combined)";
    private static final Pattern TOTAL_DROPS = Pattern.compile("(?<![\\w./-])(?:" + DROP_COUNT
            + ALLOCATION_SEPARATOR + "(?:" + SHARED_DOSE + ")\\b"
            + "|total(?:\\s++of)?\\s++" + DROP_COUNT + ")", Pattern.CASE_INSENSITIVE);
    private static final String CLARIFY_OD = "OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity.";
    // The first count is an administered total when the second allocates it across both eyes.
    private static final String ALLOCATION_WORDS = "(?:(?:split|divided)(?:\\s++(?:evenly|equally))?"
            + "(?:\\s++(?:as|into|between\\s++(?:the\\s++)?eyes))?|giving|with|as)\\b";
    private static final Pattern ALLOCATED_DROPS = Pattern.compile(
            "(?<![\\w./-])(?:" + DROP_TOTAL_PREFIX + ")?(" + COUNT + ")\\s*+(?:drops?|gtts?)\\b(?:\\s++(?:in\\s++)?total)?"
            + ALLOCATION_SEPARATOR + "(?:" + ALLOCATION_WORDS + ALLOCATION_SEPARATOR + ")?"
            + "(" + COUNT + ")\\b(?:\\s++(?:drops?|gtts?))?(?:\\s++(?:in|into|to|for))?\\s++" + PER_EYE_SITE,
            Pattern.CASE_INSENSITIVE);
    // Only an adjacent dose total qualifies. A subsequent dispense instruction is a supply count.
    private static final Pattern PER_EYE_WITH_TOTAL = Pattern.compile(
            "(?<![\\w./-])(" + COUNT + ")\\s*+(?:drops?|gtts?)\\b(?:\\s++(?:in|into|to|for))?\\s++"
            + PER_EYE_SITE + ALLOCATION_SEPARATOR + "(?:" + DROP_TOTAL_PREFIX + "(" + COUNT + ")\\s*+(?:drops?|gtts?)\\b"
            + "|(" + COUNT + ")\\s*+(?:drops?|gtts?)\\s++(?:in\\s++)?total\\b)", Pattern.CASE_INSENSITIVE);
    // A warning at the end of the directions can name the untreated eye.
    private static final Pattern EXCLUDED_EYE_CODE = Pattern.compile(
            "\\bdo\\s++not\\s++(?:use|instill|apply)\\s++(?:in|into|to)\\s++(?:the\\s++)?o\\.?[dsu]\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXCLUDED_EYE = Pattern.compile(
            "\\bdo\\s++not\\s++(?:use|instill|apply)\\s++(?:in|into|to)\\s++(?:the\\s++)?(right|left)\\s++eye[.\\s]*+$",
            Pattern.CASE_INSENSITIVE);
    // A count after the course duration can summarize the whole course, never a second dose.
    private static final Pattern COURSE_DROP_COUNT = Pattern.compile(
            "\\bx?[0-9]++\\s*+(?:days?|weeks?|months?|mo|[dwm]|/\\s*+(?:7|52|12))\\s*+"
            + "(\\(\\s*+(?:" + DROP_TOTAL_PREFIX + ")?([0-9]++)\\s*+(?:drops?|gtts?)\\b"
            + "(?:\\s++(?:in\\s++)?total)?\\s*+\\))[.\\s]*+$", Pattern.CASE_INSENSITIVE);
    private static final String CLARIFY_COURSE = "Check that the total drop count agrees with the dose and course duration.";
    // Site mentions are independent of the shared noun in "right eye and ... left" or its reverse.
    private static final Pattern EYE_SITE_MENTION = Pattern.compile(
            "\\b(?:right|left|rt|lt|re|le|[rl]|(?:both|each|per)\\s++eyes?)\\b", Pattern.CASE_INSENSITIVE);
    // The two sides can share the noun after the schedule ("BID in the right and left eyes").
    private static final Pattern PAIRED_SIDES = Pattern.compile(
            "\\b(?:right|left)(?:\\s++eyes?)?\\s*+(?:and\\b|[&/])\\s*+(?:the\\s++)?(?:right|left)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMED_EYE_DOSE = Pattern.compile(
            "(?:instill\\s++)?(" + COUNT + ")(?:\\s*+(drops?|gtts?))?\\s++(?:(?:in|into|to|for)\\s++)?"
            + "(?:the\\s++)?(right|left)\\b(?:\\s++(eye)\\b)?", Pattern.CASE_INSENSITIVE);
    // Count a second amount only when it names a dose or site. "OS OD, 7 days" has just one dose.
    private static final Pattern EYE_AMOUNT = Pattern.compile(
            "(?<![\\w./-])" + COUNT + "\\s*+(?:drops?|gtts?|(?:(?:in|into|to|for)\\s++)?"
            + "(?:the\\s++)?(?:right|left|other|rt|lt|re|le|[rl]|o\\.?[dsu]|(?:each|per)\\s++eye))\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EYE_DOSE_JOIN = Pattern.compile("\\s*+(?:and\\b|,|&)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern DROP_UNIT = Pattern.compile("(?<![a-z])(?:drops?|gtts?)\\b", Pattern.CASE_INSENSITIVE);
    private static final String CLARIFY_SEPARATE_EYES =
            "Enter separate directions for different doses or sites. For equal eye doses, write the number of drops per eye.";
    private static final String CLARIFY_ALLOCATION = "Check that the total drop count equals the sum of the doses for both eyes.";
    private static final String CLARIFY_FREQUENCY = "Write one supported administration frequency for each dosing step.";
    private static final String CLARIFY_TAPER = "Write the dose, frequency and duration for every dosing step before calculating the quantity.";
    private static final Pattern INSTILL_METHOD = Pattern.compile("\\binstill(?![a-z])", Pattern.CASE_INSENSITIVE);
    // Only recognize these verbs where a counted administration follows. "Use within 30 days"
    // and "use 1 bottle" are not dose instructions.
    private static final Pattern COUNTED_METHOD_PATTERN = Pattern.compile(
            "\\b(?:inhale|insert|use|inject)\\b(?=\\s++" + COUNT
            + "(?:" + RANGE_SEPARATOR.pattern() + COUNT + ")?\\s*+(?:puffs?|inhalations?|suppositories|suppository"
            + "|(?:" + TEST_SUPPLY_MODIFIER_TEXT + "\\s++)*+strips?|lancets?|sprays?|vials?|amp(?:oule)?s?|sachets?|packets?|patches?|units?|iu|ml|mc?g)\\b)",
            Pattern.CASE_INSENSITIVE);
    /** Precompiled method patterns, as whole words ("intake" and "mistake" are not "take"; "Take1" still is). */
    private static final Pattern[] METHOD_PATTERNS = {
            Pattern.compile("\\btake(?![a-z])", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b" + METHOD_APPLY + "(?![a-z])", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b" + METHOD_RUB_WELL_IN + "\\b", Pattern.CASE_INSENSITIVE),
            INSTILL_METHOD,
            COUNTED_METHOD_PATTERN};
    /** Words before an n/7, n/52 or n/12 token or a fraction that make it a date, not a duration or a dose ("until 11/12", "starting 3/15"). */
    private static final Set<String> DATE_WORDS = Set.of("until", "till", "on", "by", "from", "starting", "after",
            "before", "since");
    /** Units of time after an amount ("1 1/2 hr before meals"): the amount measures a time, not a dose. */
    private static final Set<String> TIME_WORDS = Set.of("h", "hr", "hrs", "hour", "hours", "min", "mins", "minute",
            "minutes");
    /**
     * Characters of a comparison before an amount ("if BP > 90/140", "if SBP > 140"), which is then a
     * threshold, not a dose. "=" is one only after them ("SBP >= 140"): on its own it introduces a
     * product count, as in "1000 mg = 2 tabs".
     */
    private static final String COMPARISON_CHARACTERS = "<>\u2264\u2265";
    /** Words that write a threshold ("if SBP greater than 140", "if BP over 140"): the amount after them is not a dose. */
    private static final Set<String> THRESHOLD_WORDS = Set.of("than", "over", "above", "below", "under");
    /** The largest denominator of a fraction read as a dose on its own: halves to eighths, including sixths. */
    private static final BigDecimal LARGEST_DOSE_FRACTION_DENOMINATOR = BigDecimal.valueOf(8);

    public static void setDefaultQuantity(String quantity) {
        defaultQuantity = quantity;
    }

    public static String getDefaultQuantity() {
        return defaultQuantity;
    }

    public static Date StringToDate(String Expression) {
        return StringToDate(Expression, defaultPattern);
    }

    public static Date StringToDate(String Expression, String pattern) {
        try {
            SimpleDateFormat df = new SimpleDateFormat(pattern, locale);

            return df.parse(Expression);
        } catch (Exception _) {
            return null;
        }
    }

    /**
     * Reads a prescription's pick-up time as the card's Pick Up Time box gives it: a 24-hour {@code H:mm}
     * or {@code HH:mm}, which is also how the card shows it again (issue #4799). It was read with the
     * 12-hour {@code hh:mm}, which turned 12:00 to 12:59 into 00:00 to 00:59.
     *
     * @param value the posted time
     * @return the time of day, or {@code null} if it cannot be read
     */
    public static Date parsePickupTime(String value) {
        if (value == null || !PICKUP_TIME_PATTERN.matcher(value.trim()).matches()) {
            return null;
        }
        return StringToDate(value.trim(), "HH:mm");
    }

    /** Reads a real pick-up day without allowing the lenient date parser to roll it into another day. */
    public static Date parsePickupDate(String value) {
        if (value == null || !PICKUP_DATE_PATTERN.matcher(value.trim()).matches()) {
            return null;
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", locale);
            format.setLenient(false);
            return format.parse(value.trim());
        } catch (java.text.ParseException _) {
            return null;
        }
    }

    public static String DateToString(Date Expression) {
        return DateToString(Expression, defaultPattern);
    }

    public static String DateToString(Calendar Expression) {
        if (Expression == null) return DateToString(null, defaultPattern);
        return DateToString(Expression.getTime(), defaultPattern);
    }

    public static String DateToString(Date Expression, String pattern) {
        if (Expression != null) {
            SimpleDateFormat df = new SimpleDateFormat(pattern, locale);

            return df.format(Expression);
        } else {
            return "";
        }
    }

    public static String DateToString(Date Expression, String pattern, Locale locale2) {
        if (Expression != null) {
            SimpleDateFormat df = new SimpleDateFormat(pattern, locale2);

            return df.format(Expression);
        } else {
            return "";
        }
    }

    public static Date Today() {
        return (java.util.GregorianCalendar.getInstance().getTime());
    }

    public static int BoolToInt(boolean Expression) {
        if (Expression == true) {
            return 1;
        } else {
            return 0;
        }
    }

    public static boolean IntToBool(int Expression) {
        return (Expression != 0);
    }

    /**
     * Renders a structured dose as text: the exact plain decimal of {@link DoseText#of(float)}, with
     * no trailing zero, no exponent and no rounding.
     *
     * <p>The Rx page and the quantity callback parse this text back with {@code Double.parseDouble},
     * and the Rx page posts it back as the dose, so the digits are never grouped (a 1000-unit dose
     * rendered as "1,000" made that parse throw), the decimal separator is the dot whatever the
     * server's default locale is, and the text reads back to the same stored float. It was rounded
     * to three decimal places until #6185: a stored 0.0625 was shown as "0.062", and saving the
     * page stored 0.062.
     */
    public static String FloatToString(float value) {
        return DoseText.of(value);
    }

    public static float StringToFloat(String value) {
        return Float.parseFloat(value);
    }

    /** Legacy records use zero or -1 for an unknown dose bound. A positive opposite bound is evidence on its own. */
    public static boolean isOnlyRecordedDoseBound(float bound, float oppositeBound) {
        return Float.isFinite(bound) && bound > 0 && (oppositeBound == 0 || oppositeBound == -1);
    }

    /** A recorded dose unit when the record distinguishes it from the product and the dispense unit. */
    public static String recordedDoseUnit(String unit, String form, String strength, String explicitDose) {
        if (org.apache.commons.lang3.StringUtils.isBlank(unit)
                || org.apache.commons.lang3.Strings.CI.equals("null", unit.strip())) return null;
        if (org.apache.commons.lang3.StringUtils.isNotBlank(explicitDose)
                || org.apache.commons.lang3.StringUtils.isBlank(strength)
                || org.apache.commons.lang3.Strings.CI.equals(unit.strip(), org.apache.commons.lang3.StringUtils.trimToNull(form))
                || isCountedForm(unit.strip())) return unit;
        return null;
    }

    private static final Pattern DOSE_WORD_OR_PERCENT = Pattern.compile("\\p{L}++|%");
    private static final Set<String> AMOUNT_WORDS = Set.of("up", "to", "or", "and", "a", "one", "two", "three",
            "four", "five", "six", "seven", "eight", "nine", "ten", "half", "halves", "quarter", "quarters", "\u00e0");

    /** Adds the recorded dose unit to a bare amount or written range. An already worded dose keeps its own units. */
    public static String recordedDoseText(String dose, String unit) {
        if (!hasUnitName(dose) || !hasUnitName(unit)) return dose;
        String amount = dose.strip();
        if (DoseText.numberEnd(amount, 0) == amount.length()) return recordedDispenseText(dose, unit);
        Matcher words = DOSE_WORD_OR_PERCENT.matcher(dose);
        while (words.find()) {
            if (!AMOUNT_WORDS.contains(lowerCase(words.group()))) return dose;
        }
        return recordedDispenseText(dose, unit);
    }

    public static Object IIf(boolean Expression, Object TruePart, Object FalsePart) {
        if (Expression == true) {
            return TruePart;
        } else {
            return FalsePart;
        }
    }

    public static String joinArray(Object[] array) {
        String ret = "";
        int i;
        for (i = 0; i < array.length; i++) {
            ret += "'" + String.valueOf(array[i]) + "'";
            if (i < array.length - 1) {
                ret += ", ";
            }
        }

        return ret;
    }

    public static String replace(String expression, String searchFor, String replaceWith) {
        if (expression != null) {
            StringBuilder buf = new StringBuilder(expression);

            int pos = -1;

            while (true) {
                pos = buf.indexOf(searchFor, pos);

                if (pos > -1) {
                    buf.delete(pos, pos + searchFor.length());
                    buf.insert(pos, replaceWith);

                    pos += replaceWith.length();
                } else {
                    break;
                }
            }

            return buf.toString();
        } else {
            return null;
        }
    }

    /**
     * Method for calculating creatinine clearance takes age, weight in kg and CREATININE values an returns Clcr
     * age must be greater than zero.
     * weight must be greater than zero
     */
    public static int getClcr(int age, double weight, double sCr, boolean female) throws Exception {
        return (int) Math.round(getClcrUnrounded(age, weight, sCr, female));
    }

    /** Classify renal guidance using the actual value, before presentation rounding. */
    public static double getClcrUnrounded(int age, double weight, double sCr, boolean female) throws Exception {
        if (age < 0) {
            throw new Exception("age must be greater than 0");
        }
        if (weight < 0) {
            throw new Exception("weight must be greater than 0");
        }
        if (sCr < 0) {
            throw new Exception("sCr must be greater than 0");
        }

        double Clcr = (140 - age) * weight / (sCr * 0.8);
        if (female) {
            Clcr = Clcr * 0.85;
        }

        return Clcr;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static double findNDays(String durationUnit) {
        durationUnit = Objects.toString(durationUnit, "").strip();
        double nDays = 0d;
        if (durationUnit.equalsIgnoreCase("D")) {
            nDays = 1;
        } else if (durationUnit.equalsIgnoreCase("W")) {
            nDays = 7;
        } else if (durationUnit.equalsIgnoreCase("M")) {
            nDays = 30;
        }
        return nDays;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static Double findNPerDay(String frequency) {
        frequency = Objects.toString(frequency, "").strip();
        double nPerDay = 0d;
        if (frequency.equalsIgnoreCase("od")) {
            nPerDay = 1;
        } else if (frequency.equalsIgnoreCase("bid")) {
            nPerDay = 2;
        } else if (frequency.equalsIgnoreCase("tid")) {
            nPerDay = 3;
        } else if (frequency.equalsIgnoreCase("qid")) {
            nPerDay = 4;
        } else if (frequency.equalsIgnoreCase("Q1H")) {
            nPerDay = 24;
        } else if (frequency.equalsIgnoreCase("Q2H")) {
            nPerDay = 12;
        } else if (frequency.equalsIgnoreCase("Q1-2H")) {
            nPerDay = 24;
        } else if (frequency.equalsIgnoreCase("Q3-4H")) {
            nPerDay = 8;
        } else if (frequency.equalsIgnoreCase("Q4H")) {
            nPerDay = 6;
        } else if (frequency.equalsIgnoreCase("Q4-6H")) {
            nPerDay = 6;
        } else if (frequency.equalsIgnoreCase("Q6H")) {
            nPerDay = 4;
        } else if (frequency.equalsIgnoreCase("Q8H")) {
            nPerDay = 3;
        } else if (frequency.equalsIgnoreCase("Q12H")) {
            nPerDay = 2;
        } else if (frequency.equalsIgnoreCase("QAM")) {
            nPerDay = 1;
        } else if (frequency.equalsIgnoreCase("QPM")) {
            nPerDay = 1;
        } else if (frequency.equalsIgnoreCase("QHS")) {
            nPerDay = 1;
        } else {
            Matcher counted = WRITTEN_FREQUENCY.matcher(frequency);
            if (counted.matches() && periodUnit(counted) == 'D') return (double) doseCount(counted);
            PeriodicFrequency period = periodicFrequency(frequency);
            if (period != null) return (double) period.doses() / period.days();
        }
        return nPerDay;
    }

    /**
     * The unit of a quantity typed with one ("2.5 mL" gives "mL"): the text with its amount taken
     * out.
     *
     * <p>Only the amount itself is removed. The amount used to be the first run of digits and every
     * copy of those digits was deleted, so "2.5 mL" left the unit ".5 mL" and was printed as
     * {@code Qty:2 .5 mL} (#6185), and "1 bottle (120 mL)" left "bottle (20 mL)".
     *
     * @param qStr the quantity as typed or stored, which may be {@code null}
     * @return the unit, or {@code null} when the text has no amount or nothing besides it
     */
    public static String getUnitNameFromQuantityText(String qStr) {
        if (qStr == null) {
            return null;
        }
        NumberToken amount = findFirstQuantityAmount(qStr);
        if (amount == null) {
            return null;
        }
        String unit = (qStr.substring(0, amount.start) + qStr.substring(amount.end)).trim();
        return unit.isEmpty() ? null : unit;
    }

    /** Returns the first numeric amount available for legacy quantity displays. */
    public static String getQuantityFromQuantityText(String qStr) {
        if (qStr == null) {
            return null;
        }
        NumberToken amount = findFirstQuantityAmount(qStr);
        return amount == null ? null : DoseText.ofNumericText(amount.value);
    }

    private record DispenseQuantity(String text, String unit, BigDecimal amount) {}

    private static DispenseQuantity parseDispenseQuantity(String input) {
        if (input == null || input.isBlank()) {
            return new DispenseQuantity(null, null, null);
        }
        String trimmed = input.strip();
        NumberToken token = findDecimalAt(trimmed, 0);
        if (token == null) {
            return new DispenseQuantity(input, null, null);
        }
        String unit = trimmed.substring(skipDispenseSpace(trimmed, token.end)).stripTrailing();
        // In "1 bottle (120 mL)" the parenthesis qualifies the package. A
        // second number outside it may be a range, fraction, or grouped amount.
        if (!unit.isEmpty() && !isDispenseUnit(unit)) {
            return new DispenseQuantity(input, null, null);
        }
        BigDecimal amount = new BigDecimal(token.value);
        return new DispenseQuantity(amount.stripTrailingZeros().toPlainString(),
                unit.isEmpty() ? null : unit, amount);
    }

    /** Recognizes a complete dispensing unit or measured package without interpreting free-text directions. */
    public static boolean isDispenseUnit(String unit) {
        return StringUtils.isNotBlank(unit) && PrescriptionDispensingFooter.isDispenseUnit(unit.strip());
    }

    /** Comparison spelling for dispense fields copied from printed or localized prescription text. */
    public static String normalizeDispenseSpacing(String text) {
        return text.replace('\u00a0', ' ').replace('\u2007', ' ').replace('\u202f', ' ');
    }

    /** Skips the separator after a dispensing amount, leaving the following unit exactly as written. */
    public static int skipDispenseSpace(String text, int index) {
        while (index < text.length()) {
            char c = text.charAt(index);
            if (!Character.isWhitespace(c) && Character.getType(c) != Character.SPACE_SEPARATOR) break;
            index++;
        }
        return index;
    }

    /** Returns the dispensing unit recorded with the quantity, including an explicitly matching dose unit. */
    public static String recordedDispenseUnit(String unitName) {
        return hasUnitName(unitName) ? unitName.strip() : null;
    }

    /** Combines recorded dispense fields for text exports while preserving the authored quantity. */
    public static String recordedDispenseText(String quantity, String unit) {
        if (!hasUnitName(quantity)) return null;
        if (!hasUnitName(unit)) return quantity;
        String amount = quantity.stripTrailing();
        String suffix = unit.strip();
        return hasDispensingSuffix(amount, suffix) ? quantity : amount + " " + suffix;
    }

    static boolean hasDispensingSuffix(String amount, String unit) {
        String shown = PrescriptionDispensingFooter.dispenseUnitKey(amount);
        String suffix = PrescriptionDispensingFooter.dispenseUnitKey(unit);
        int start = shown.length() - suffix.length();
        return shown.endsWith(suffix)
                && (start == 0 || !Character.isLetter(shown.codePointBefore(start)));
    }

    /** Extends an integer token across a simple fraction ("1/2") when no further "/" or "." follows. */
    private static int fractionEnd(String text, int start, int numeratorEnd) {
        if (numeratorEnd + 1 >= text.length() || text.charAt(numeratorEnd) != '/') {
            return numeratorEnd;
        }
        for (int i = start; i < numeratorEnd; i++) {
            if (!isDigit(text.charAt(i))) {
                return numeratorEnd;
            }
        }
        int denomEnd = numeratorEnd + 1;
        while (denomEnd < text.length() && isDigit(text.charAt(denomEnd))) {
            denomEnd++;
        }
        if (denomEnd == numeratorEnd + 1) {
            return numeratorEnd;
        }
        if (denomEnd < text.length() && (text.charAt(denomEnd) == '/' || text.charAt(denomEnd) == '.')) {
            return numeratorEnd;
        }
        return denomEnd;
    }

    /**
     * Applies the duration named by a staged Mitte quantity, such as seven days. The legacy
     * duration fields represent whole days, weeks or months. If a fractional amount equals a
     * whole number of days, use that duration. Otherwise use the original quantity to calculate
     * the end date and leave the structured duration empty.
     *
     * @param rx staged prescription with its dispense amount and unit separated
     * @return whether the dispense unit represents a Mitte duration
     */
    public static boolean applyMitteDuration(RxPrescriptionData.Prescription rx) {
        if (!rx.isMitte()) {
            return false;
        }
        if (rx.isDurationSpecifiedByUser() && (courseDays(rx).signum() > 0 || rx.isFavoriteCourse() && rx.hasRecordedDuration())) {
            return true;
        }
        rx.setDurationSpecifiedByUser(false);
        String unit = mitteDurationUnit(rx);
        Integer duration = Drug.wholeQuantity(rx.getQuantity());
        if (duration == null) {
            ExactAmount days = mitteDurationInDays(rx, unit);
            if (days.numerator().signum() > 0) {
                try {
                    duration = days.numerator().divide(days.denominator(), 0, RoundingMode.UNNECESSARY).intValueExact();
                    unit = "D";
                } catch (ArithmeticException _) {
                    // The structured fields cannot represent this number of days exactly.
                }
            }
        }
        if (duration != null && duration <= 0) duration = null;
        rx.setDuration(Objects.toString(duration, null));
        rx.setDurationUnit(duration == null ? null : unit);
        return true;
    }

    /**
     * Calculates the period covered by a time-based supply and all authorized repeats.
     * Round up once because the stored end date has day precision.
     *
     * @param rx prescription with its dispense amount and unit separated
     * @return days covered, or zero if the dispense quantity does not state a positive duration
     */
    public static int mitteEndDateDays(RxPrescriptionData.Prescription rx) {
        if (!rx.isMitte()) {
            return 0;
        }
        ExactAmount days = mitteDurationInDays(rx, mitteDurationUnit(rx));
        long fills = 1L + Math.max(0, rx.getRepeat());
        return new ExactAmount(days.numerator().multiply(BigDecimal.valueOf(fills)), days.denominator()).ceilingUnits();
    }

    private static BigDecimal courseDays(RxPrescriptionData.Prescription rx) {
        String duration = StringUtils.trimToEmpty(rx.getDuration());
        if (!isStringToNumber(duration)) return BigDecimal.ZERO;
        int daysPerUnit = (int) findNDays(StringUtils.defaultString(rx.getDurationUnit()));
        return new BigDecimal(duration).multiply(BigDecimal.valueOf(daysPerUnit));
    }

    private static String mitteDurationUnit(RxPrescriptionData.Prescription rx) {
        // isMitte recognizes day, week and month spellings and abbreviations.
        return String.valueOf(Character.toUpperCase(rx.getUnitName().charAt(0)));
    }

    private static ExactAmount mitteDurationInDays(RxPrescriptionData.Prescription rx, String unit) {
        String quantity = DoseText.ofNumericText(rx.getQuantity());
        // The formatter leaves exponents that exceed its plain-decimal limit untouched.
        if (!isBareQuantity(quantity) || quantity.indexOf('e') >= 0 || quantity.indexOf('E') >= 0) {
            return ExactAmount.ZERO;
        }
        ExactAmount amount = ExactAmount.parse(quantity);
        if (amount.numerator().signum() <= 0) {
            return ExactAmount.ZERO;
        }
        return new ExactAmount(amount.numerator().multiply(BigDecimal.valueOf((int) findNDays(unit))), amount.denominator());
    }

    /**
     * Derives the duration from the quantity when the directions state none: the quantity divided
     * by the units taken per duration unit (dose per administration, administrations per day, days
     * per unit). A duration the directions state is returned as parsed. The parser resets the
     * quantity before reading the directions, so the typed quantity is captured first and restored
     * when the parser calculated none.
     *
     * @return the duration in the parsed duration unit, or null when a quantity unit (a Mitte
     *         quantity), a missing quantity or a zero dose leaves it incalculable
     */
    public static String findDuration(RxPrescriptionData.Prescription rx) {
        String typedQuantity = rx.getQuantity();
        String typedUnit = rx.getUnitName();
        DispenseQuantity quantity = parseDispenseQuantity(typedQuantity);
        instrucParser(rx);
        boolean hasTypedUnit = hasUnitName(typedUnit);
        if (quantity.text() != null && (calculatedNoQuantity(rx) || quantity.amount() == null
                || quantity.unit() != null || hasTypedUnit)) {
            if (hasTypedUnit) {
                rx.setQuantity(typedQuantity);
                rx.setUnitName(typedUnit);
            } else {
                applyQuantityText(rx, typedQuantity);
            }
        }
        if (rx.isDurationSpecifiedByUser()) {
            return rx.getDuration();
        }
        if (quantity.amount() == null || quantity.unit() != null || hasTypedUnit || rx.getPrn()) {
            return null;
        }
        return wholeDurationUnits(typedQuantity, rx, rx.getDurationUnit());
    }

    /** Finds the first numeric amount, including a decimal or simple fraction, in recorded quantity text. */
    private static NumberToken findFirstQuantityAmount(String text) {
        for (int index = 0; index < text.length(); index++) {
            NumberToken token = findDecimalAt(text, index);
            if (token != null) {
                int end = fractionEnd(text, token.start, token.end);
                return end == token.end ? token : new NumberToken(text, token.start, end);
            }
        }
        return null;
    }

    public static String wholeDurationUnits(RxPrescriptionData.Prescription rx, String durationUnit) {
        return wholeDurationUnits(rx.getQuantity(), rx, durationUnit);
    }

    private static String durationCoveredBy(String quantity, ExactAmount dose, String frequency, String durationUnit) {
        if (frequency == null || durationUnit == null) {
            return null;
        }
        if (periodicFrequency(frequency) != null) {
            return wholeDurationUnits(new BigDecimal(quantity), dose.numerator(), dose.denominator(), frequency, durationUnit);
        }
        ExactAmount required = exactDispenseTotal(dose, "1", durationUnit, frequency);
        if (required.numerator().signum() <= 0) {
            return null;
        }
        BigDecimal available = new BigDecimal(quantity).multiply(required.denominator());
        BigDecimal duration = available.divide(required.numerator(), 0, RoundingMode.FLOOR);
        return duration.min(BigDecimal.valueOf(Integer.MAX_VALUE)).toPlainString();
    }

    /** True when the unit name is non-blank and not the legacy placeholder string {@code "null"}. */
    public static boolean hasUnitName(String unitName) {
        return unitName != null && !unitName.isBlank()
                && !org.apache.commons.lang3.Strings.CI.equals("null", unitName.strip());
    }

    /**
     * Parsed leading decimal or simple fraction amount (normalized via {@link DoseText#ofNumericText})
     * and recognized dispense unit split from a single quantity string.
     *
     * @param amount String normalized leading numeric or fractional amount
     * @param unit String recognized dispense unit
     * @since 2026-11-28
     */
    public record QuantityParts(String amount, String unit) {
    }

    /**
     * Reports whether quantity text gives an amount alone, such as {@code 2.5} or {@code 1/2}.
     *
     * @param text quantity text, which can be null
     * @return whether the full text is a decimal or simple fraction
     */
    public static boolean isBareQuantity(String text) {
        if (StringUtils.isBlank(text)) {
            return false;
        }
        String trimmed = text.strip();
        int start = trimmed.startsWith("+") || trimmed.startsWith("-") ? 1 : 0;
        int end = DoseText.numberEnd(trimmed, start);
        return end > start && fractionEnd(trimmed, start, end) == trimmed.length();
    }

    /**
     * Splits a leading decimal or simple fraction amount and clean dispense unit (such as
     * {@code "2.5 mL"}, {@code "1/2 bottle"}, or {@code "1 bottle (120 mL)"}) when the suffix passes
     * {@link Drug#isEmbeddedDispenseUnit}.
     *
     * @param text String quantity text to inspect, which may be {@code null}
     * @return QuantityParts when {@code text} splits cleanly into amount and dispense unit, otherwise {@code null}
     */
    public static QuantityParts splitLeadingQuantityAndUnit(String text) {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        String trimmed = text.strip();
        int end = DoseText.numberEnd(trimmed, 0);
        if (end == 0) {
            return null;
        }
        end = fractionEnd(trimmed, 0, end);
        if (end == trimmed.length()) {
            return null;
        }
        String unit = trimmed.substring(skipDispenseSpace(trimmed, end));
        if (!Drug.isEmbeddedDispenseUnit(unit) || !isDispenseUnit(unit)) {
            return null;
        }
        return new QuantityParts(DoseText.ofNumericText(trimmed.substring(0, end)), unit);
    }

    /**
     * Applies submitted quantity text onto a staged prescription, splitting a clean leading decimal
     * or simple fraction amount and dispense unit while preserving ambiguous ranges
     * ({@code "1 to 2 bottles"}) or word-only quantities ({@code "one bottle"}) unsplit.
     *
     * @param rx RxPrescriptionData.Prescription staged prescription to update
     * @param quantityText String submitted quantity text
     */
    public static void applyQuantityText(RxPrescriptionData.Prescription rx, String quantityText) {
        String trimmed = StringUtils.trimToEmpty(quantityText);
        if (trimmed.isEmpty()) {
            rx.setQuantity("0");
            rx.setUnitName(null);
            return;
        }
        QuantityParts split = splitLeadingQuantityAndUnit(trimmed);
        if (split != null) {
            rx.setQuantity(split.amount());
            rx.setUnitName(split.unit());
            applyMitteDuration(rx);
            return;
        }
        rx.setQuantity(DoseText.ofNumericText(trimmed));
        rx.setUnitName(null);
    }

    /**
     * Normalizes a carried-over prescription's stored quantity and unit before staging: splits a
     * clean embedded unit when {@code sourceUnitName} is blank (or matches the embedded unit),
     * normalizes pure numeric quantities with {@link DoseText#ofNumericText}, and preserves
     * non-numeric/fractional quantities together with any existing {@code sourceUnitName}.
     *
     * @param rx RxPrescriptionData.Prescription target staged prescription
     * @param sourceQuantity String stored quantity value, which may be {@code null}
     * @param sourceUnitName String stored dispense unit, which may be {@code null}
     */
    public static void normalizeCarriedQuantity(RxPrescriptionData.Prescription rx,
                                                String sourceQuantity,
                                                String sourceUnitName) {
        String unitName = sourceUnitName == null ? null : sourceUnitName.strip();
        String quantity = sourceQuantity;
        QuantityParts split = splitLeadingQuantityAndUnit(quantity);
        if (split != null) {
            if (StringUtils.isBlank(unitName)) {
                quantity = split.amount();
                unitName = split.unit();
            } else if (PrescriptionDispensingFooter.dispenseUnitKey(split.unit())
                    .equals(PrescriptionDispensingFooter.dispenseUnitKey(unitName.strip()))) {
                quantity = split.amount();
                unitName = unitName.strip();
            }
        }
        String normalized = DoseText.ofNumericText(quantity);
        rx.setCarriedDispenseDisplay(normalized, unitName, PrescriptionDispensingFooter.writtenPackageUnit(
                rx.getSpecial(), sourceQuantity, sourceUnitName, rx.getRecordedRepeat()));
        // Historical rows have no explicit-course flag. A recorded course that differs from
        // the original time-based supply must survive renewal and subsequent quantity edits.
        BigDecimal recordedDays = courseDays(rx);
        if (recordedDays.signum() > 0 && rx.isMitte()) {
            ExactAmount suppliedDays = mitteDurationInDays(rx, mitteDurationUnit(rx));
            if (suppliedDays.denominator().multiply(recordedDays)
                    .compareTo(suppliedDays.numerator()) != 0 || directionsStateCourse(rx)) {
                rx.setDurationSpecifiedByUser(true);
            }
        }
    }

    private static boolean directionsStateCourse(RxPrescriptionData.Prescription rx) {
        String directions = trimSpecial(rx);
        if (StringUtils.isBlank(directions)) return false;
        RxPrescriptionData.Prescription parsed = new RxPrescriptionData.Prescription(0, null, 0);
        parsed.setSpecial(directions);
        instrucParser(parsed);
        return parsed.isDurationSpecifiedByUser();
    }

    /** True when the parser left no calculated quantity behind: null, empty or "0". */
    private static boolean calculatedNoQuantity(RxPrescriptionData.Prescription rx) {
        String quantity = rx.getQuantity();
        return quantity == null || quantity.isEmpty() || "0".equals(quantity);
    }

    /**
     * The whole number of duration units a quantity lasts: the quantity divided by the units taken
     * per duration unit (dose per administration, administrations per day, days per unit), rounded
     * down. A weekly or monthly frequency divides by its exact interval in days, so three doses
     * every three months last nine months, not eight. The quotient is rounded to six decimals
     * first, so a dose stored as a float (a third of a tablet) does not fall just short of a whole
     * unit. Shared with the quantity callback of the Rx page.
     *
     * @param quantity the dispense quantity as a decimal
     * @param dosePerAdministration the stored dose per administration
     * @param frequency the administration frequency code
     * @param durationUnit the day, week or month code
     * @return the duration, at most {@link Integer#MAX_VALUE}, or null when the dose, frequency
     *         or duration unit cannot be used
     */
    public static String wholeDurationUnits(double quantity, double dosePerAdministration, String frequency,
            String durationUnit) {
        return Double.isFinite(quantity) && quantity >= 0 && Double.isFinite(dosePerAdministration) && dosePerAdministration > 0d
                ? wholeDurationUnits(BigDecimal.valueOf(quantity), BigDecimal.valueOf(dosePerAdministration),
                        BigDecimal.ONE, frequency, durationUnit)
                : null;
    }

    /** Derives duration only from an unambiguous dispense count, converting float doses via their decimal spelling. */
    public static String wholeDurationUnits(String quantity, float dosePerAdministration, String frequency,
            String durationUnit) {
        DispenseQuantity parsed = parseDispenseQuantity(quantity);
        return parsed.unit() == null && parsed.amount() != null && Float.isFinite(dosePerAdministration) && dosePerAdministration > 0f
                ? wholeDurationUnits(parsed.amount(), new BigDecimal(Float.toString(dosePerAdministration)),
                        BigDecimal.ONE, frequency, durationUnit)
                : null;
    }

    /**
     * Derives duration using the exact authored dose when parsing recorded one. Legacy float-only
     * records keep their numeric value; this method never infers a fraction from a float.
     *
     * @param quantity String unambiguous dispense count
     * @param rx Prescription staged medication containing dose and frequency
     * @param durationUnit String duration unit code
     * @return String whole duration, or null when the calculation is unavailable
     */
    public static String wholeDurationUnits(String quantity, RxPrescriptionData.Prescription rx, String durationUnit) {
        DispenseQuantity parsedQuantity = parseDispenseQuantity(quantity);
        if (parsedQuantity.unit() != null || parsedQuantity.amount() == null) return null;
        int sites = quantitySuggestionSites(rx);
        if (sites == 0) return null;
        if (rx.getTakeMaxNumerator() != null && rx.getTakeMaxDenominator() != null) {
            ExactAmount dose = new ExactAmount(rx.getTakeMaxNumerator(), rx.getTakeMaxDenominator());
            return durationCoveredBy(parsedQuantity.text(), dose.times(sites),
                    rx.getFrequencyCode(), durationUnit);
        }
        if (StringUtils.isNotBlank(rx.getSpecial()) && Float.isFinite(rx.getTakeMax())) {
            RxPrescriptionData.Prescription parsed = new RxPrescriptionData.Prescription(0, null, 0);
            parsed.setSpecial(rx.getSpecial());
            parsed.setDosage(rx.getDosage());
            parsed.setDrugForm(rx.getDrugForm());
            parsed.setUnit(rx.getUnit());
            DirectionAmounts amounts = parseDirections(parsed, false);
            if (parsed.getTakeMin() == rx.getTakeMin() && parsed.getTakeMax() == rx.getTakeMax() && !amounts.maximumDose().isZero()) {
                return durationCoveredBy(parsedQuantity.text(), amounts.maximumDose().times(sites), rx.getFrequencyCode(), durationUnit);
            }
        }
        return wholeDurationUnits(quantity, rx.getTakeMax() * sites, rx.getFrequencyCode(), durationUnit);
    }

    private static String wholeDurationUnits(String quantity, ExactAmount dosePerAdministration, String frequency,
            String durationUnit) {
        DispenseQuantity parsed = parseDispenseQuantity(quantity);
        return parsed.unit() == null && parsed.amount() != null && dosePerAdministration != null
                ? durationCoveredBy(parsed.text(), dosePerAdministration, frequency, durationUnit) : null;
    }

    private static String wholeDurationUnits(BigDecimal quantity, BigDecimal doseNumerator, BigDecimal doseDenominator,
            String frequency, String durationUnit) {
        double nDays = durationUnit == null ? 0d : findNDays(durationUnit);
        if (doseNumerator == null || doseDenominator == null
                || doseNumerator.signum() <= 0 || doseDenominator.signum() <= 0
                || nDays == 0d || frequency == null) {
            return null;
        }
        BigDecimal effectiveQuantity = quantity.multiply(doseDenominator);
        BigDecimal unitsPerDurationUnit;
        PeriodicFrequency period = periodicFrequency(frequency);
        if (period != null) {
            // A remainder smaller than one administration cannot fund another dosing interval.
            BigDecimal administrations = effectiveQuantity.divide(doseNumerator, 0, RoundingMode.FLOOR);
            return administrations.multiply(BigDecimal.valueOf(period.days()))
                    .divide(BigDecimal.valueOf((long) nDays * period.doses()), 0, RoundingMode.FLOOR)
                    .min(BigDecimal.valueOf(Integer.MAX_VALUE)).toPlainString();
        } else {
            double nPerDay = findNPerDay(frequency);
            if (nPerDay == 0d) {
                return null;
            }
            unitsPerDurationUnit = doseNumerator.multiply(BigDecimal.valueOf(nPerDay))
                    .multiply(BigDecimal.valueOf(nDays));
        }
        return effectiveQuantity.divide(unitsPerDurationUnit, MathContext.DECIMAL64)
                .setScale(6, RoundingMode.HALF_UP).setScale(0, RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE)).toPlainString();
    }

    /** Keep the ratio exact in both directions, including two administrations in seven days. */
    private record PeriodicFrequency(int doses, int days, String durationUnit) {}

    private static int doseCount(Matcher count) {
        if (count.group(1) != null) {
            return switch (Ascii.toLowerCase(count.group(1))) {
                case "once" -> 1;
                case "twice" -> 2;
                default -> 3;
            };
        }
        String number = convertWordToNumerical(count.group(2));
        return DOSE_COUNT.matcher(number).matches() ? Integer.parseInt(number) : 0;
    }

    private static char periodUnit(Matcher count) {
        return Character.toUpperCase(count.group(3).charAt(0));
    }

    private static PeriodicFrequency periodicFrequency(String frequency) {
        if (frequency == null) return null;
        String code = Ascii.toLowerCase(frequency.strip());
        Matcher counted = WRITTEN_FREQUENCY.matcher(code);
        if (counted.matches()) {
            int doses = doseCount(counted);
            if (doses == 0) return null;
            return switch (periodUnit(counted)) {
                case 'W' -> new PeriodicFrequency(doses, 7, "W");
                case 'M' -> new PeriodicFrequency(doses, 30, "M");
                default -> null;
            };
        }
        return switch (code) {
            case "q1week" -> new PeriodicFrequency(1, 7, "W");
            case "q2week" -> new PeriodicFrequency(1, 14, "W");
            case "q1month" -> new PeriodicFrequency(1, 30, "M");
            case "q3month" -> new PeriodicFrequency(1, 90, "M");
            default -> null;
        };
    }

    private static void setEmptyValues(RxPrescriptionData.Prescription rx) {
        rx.setRoute("");
        rx.setTakeMax(Float.parseFloat("0"));
        rx.setTakeMin(Float.parseFloat("0"));
        rx.setMethod("");
        rx.setFrequencyCode("");
        rx.setDuration("0");
        rx.setDurationUnit("");
        rx.setPrn(false);
        rx.setQuantity(Integer.toString(0));
        rx.setSpecial("");
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String convertWordToNumerical(String s) {
        if (s == null) return "0";
        String trimmed = s.trim();
        if (trimmed.equalsIgnoreCase("null")) return "0";
        String wordValue = WORD_NUMBERS.get(lowerCase(trimmed));
        if (wordValue != null) return wordValue;
        return isStringToNumber(trimmed) ? trimmed : "0";
    }

    private static String intervalCode(Matcher interval) {
        if (interval.group(1) != null && !"once".equalsIgnoreCase(interval.group(1))) return "";
        String amount = Ascii.toLowerCase(Objects.toString(interval.group(2), "1"));
        String count = switch (amount) {
            case "twelve" -> "12";
            case "twenty-four" -> "24";
            default -> convertWordToNumerical(amount);
        };
        return switch (Character.toLowerCase(interval.group(3).charAt(0))) {
            case 'h' -> switch (count) {
                case "1", "2", "4", "6", "8", "12" -> "Q" + count + "H";
                case "24" -> "OD";
                default -> "";
            };
            case 'd' -> switch (count) {
                case "1" -> "OD";
                case "7" -> FREQ_WEEKLY;
                case "14" -> "Q2Week";
                default -> "";
            };
            case 'w' -> switch (count) {
                case "1", "2" -> "Q" + count + "Week";
                default -> "";
            };
            default -> switch (count) {
                case "1", "3" -> "Q" + count + "Month";
                default -> "";
            };
        };
    }

    private static String frequencyCodeForPhrase(String phrase, boolean eyeOrOd) {
        Matcher count = WRITTEN_FREQUENCY.matcher(phrase.trim());
        if (!count.matches()) {
            Matcher interval = INTERVAL.matcher(phrase);
            if (interval.matches()) return intervalCode(interval);
            return switch (Ascii.toLowerCase(phrase)) {
                case "daily" -> "OD";
                case "weekly" -> FREQ_WEEKLY;
                case "monthly" -> "Q1Month";
                default -> phrase.contains(".") ? Ascii.toUpperCase(phrase.replace(".", "")) : phrase;
            };
        }
        int doses = doseCount(count);
        if (doses == 0) return "";
        // Keep nonstandard counted schedules out of eye directions, where OD may be a site.
        char unit = periodUnit(count);
        String standard = switch (unit) {
            case 'W' -> switch (doses) {
                case 1 -> FREQ_WEEKLY;
                case 2 -> TWICE_WEEKLY;
                default -> "";
            };
            case 'M' -> doses == 1 ? "Q1Month" : "";
            default -> switch (doses) {
                case 1 -> "OD";
                case 2 -> "BID";
                case 3 -> "TID";
                case 4 -> "QID";
                default -> "";
            };
        };
        if (!standard.isEmpty() || eyeOrOd) return standard;
        return doses + " times " + switch (unit) {
            case 'W' -> "weekly";
            case 'M' -> "monthly";
            default -> "daily";
        };
    }

    private record IntermittentCourse(String duration, String durationUnit, BigDecimal treatmentDays) {}

    private record DirectionSchedule(String route, MatchResult frequency, String clarification, IntermittentCourse intermittent) {
        DirectionSchedule(String route, MatchResult frequency, String clarification) {
            this(route, frequency, clarification, null);
        }
    }

    private static String readRoute(String routeText) {
        Matcher endCandidate = ROUTE_END_PATTERN.matcher(routeText);
        if (endCandidate.find() && !OD_ABBREVIATION.matcher(endCandidate.group(1)).matches()) {
            return endCandidate.group(1);
        }
        Matcher spaceCandidate = ROUTE_SPACE_PATTERN.matcher(routeText);
        while (spaceCandidate.find()) {
            if (!OD_ABBREVIATION.matcher(spaceCandidate.group(1)).matches()) {
                return spaceCandidate.group(1);
            }
        }
        String written = writtenEyeSite(routeText);
        if (!written.isEmpty()) return written;
        // A site followed by punctuation ("OS, BID") is still part of the administered dose.
        Matcher site = OTHER_EYE_ABBREVIATION.matcher(routeText);
        if (!site.find()) return "";
        String route = site.group();
        return site.find() ? "" : route;
    }

    private static String writtenEyeSite(String text) {
        Matcher site = WRITTEN_EYE.matcher(text);
        if (!site.find()) return "";
        return switch (Character.toLowerCase(site.group(1).charAt(0))) {
            case 'r' -> "OD";
            case 'l' -> "OS";
            default -> "OU";
        };
    }

    private static boolean conflictingEyeSites(String text, EyePair pair) {
        String site = pair == EyePair.EQUAL ? "OU" : writtenEyeSite(text);
        Matcher abbreviations = OTHER_EYE_ABBREVIATION.matcher(text);
        while (abbreviations.find()) {
            String code = Ascii.toUpperCase(abbreviations.group().replace(".", ""));
            if (!site.isEmpty() && !site.equals(code)) return true;
            site = code;
        }
        return false;
    }

    private static boolean hasVariableSchedule(String dosing) {
        String cleaned = NON_SCHEDULE_DAY.matcher(dosing).replaceAll(" ");
        cleaned = MIXED_FRACTION.matcher(cleaned).replaceAll(" ");
        return VARIABLE_SCHEDULE.matcher(cleaned).find();
    }

    private static boolean isDailyRate(MatchResult rate, boolean eyeContext) {
        return periodicFrequency(frequencyCodeForPhrase(rate.group().trim(), eyeContext)) == null;
    }

    private static DirectionSchedule clarifyIntermittent(String dosing, String route, boolean eyeContext) {
        boolean clarify = eyeContext || OD_ABBREVIATION.matcher(dosing).find() || isEyeSite(route);
        return new DirectionSchedule(route, null, clarify ? CLARIFY_FREQUENCY : null);
    }

    private static String replaceRegionWithSpaces(String text, int start, int end) {
        return text.substring(0, start) + " ".repeat(end - start) + text.substring(end);
    }

    private static long intermittentUnitDays(String amountText, String unitText) {
        String number = convertWordToNumerical(amountText);
        if (!isPlainInteger(number) || number.length() > 6) return 0;
        long count = Long.parseLong(number);
        return count <= 0 ? 0 : count * (Character.toUpperCase(unitText.charAt(0)) == 'W' ? 7L : 1L);
    }

    /** Only the administered direction can supply a frequency, even for a route without an eye abbreviation. */
    private static DirectionSchedule readSchedule(String instructions, boolean eyeContext) {
        String dosing = eyeContext ? eyeDoseClause(instructions).text() : dosingClause(instructions);
        if (hasDoseHold(instructions, 0, instructions.length())
                || hasDoseModification(instructions, 0, instructions.length())) {
            return new DirectionSchedule("", null, eyeContext ? CLARIFY_FREQUENCY : null);
        }
        // A later dose in a monitoring clause or a later sentence cannot be silently omitted from the calculation.
        TextSpan condition = findMeasurementCondition(dosing);
        int afterDose = condition != null && hasSchedule(dosing.substring(0, condition.start()))
                ? condition.end() : dosing.length();
        if ((afterDose < dosing.length() && hasSchedule(dosing.substring(afterDose)))
                || hasConditionalRate(instructions, dosing.length(), instructions.length())
                || findAdditionalDose(instructions, afterDose, instructions.length()) != null
                || hasLaterSentenceDose(dosing)) {
            return new DirectionSchedule("", null, eyeContext ? CLARIFY_FREQUENCY : null);
        }
        DirectionSchedule intermittent = readIntermittentSchedule(instructions, dosing, eyeContext);
        return intermittent != null ? intermittent : readAdministration(instructions, dosing, eyeContext);
    }

    private static DirectionSchedule readIntermittentSchedule(String instructions, String dosing, boolean eyeContext) {
        Matcher days = DAYS_PER_WEEK.matcher(dosing);
        if (days.find()) {
            // In "5 days every week", the weekly qualifier belongs to the day count.
            // Preserve the offsets used to check the original text after the daily rate.
            String withoutDayUnit = days.replaceAll(match -> " ".repeat(match.group().length()));
            DirectionSchedule schedule = readAdministration(instructions, withoutDayUnit, eyeContext);
            if (schedule.clarification() != null) return schedule;
            MatchResult rate = schedule.frequency();
            Matcher weekly = WEEKLY_COURSE.matcher(dosing);
            if (rate != null && weekly.region(rate.end(), dosing.length()).matches()
                    && isDailyRate(rate, eyeContext)
                    && !COURSE.matcher(dosing).region(0, rate.start()).find()) {
                int daysPerWeek = Integer.parseInt(convertWordToNumerical(weekly.group(1)));
                String weeks = weekly.group(2);
                BigDecimal treatmentDays = new BigDecimal(weeks).multiply(BigDecimal.valueOf(daysPerWeek));
                return new DirectionSchedule(schedule.route(), rate, null, new IntermittentCourse(weeks, "W", treatmentDays));
            }
            return clarifyIntermittent(dosing, schedule.route(), eyeContext);
        }
        if (ON_OFF_MARKER.matcher(dosing).find()) {
            Matcher onOff = ON_OFF_COURSE.matcher(dosing);
            String withoutOnOff = onOff.find() ? replaceRegionWithSpaces(dosing, onOff.start(), onOff.end()) : dosing;
            DirectionSchedule schedule = readAdministration(instructions, withoutOnOff, eyeContext);
            if (schedule.clarification() != null) return schedule;
            MatchResult rate = schedule.frequency();
            if (rate != null && onOff.region(rate.end(), dosing.length()).matches()
                    && isDailyRate(rate, eyeContext)
                    && !COURSE.matcher(dosing).region(0, rate.start()).find()) {
                long onDays = intermittentUnitDays(onOff.group(1), onOff.group(2));
                long offDays = intermittentUnitDays(onOff.group(3), onOff.group(4));
                String courseAmount = onOff.group(5);
                String courseUnit = String.valueOf(Character.toUpperCase(onOff.group(6).charAt(0)));
                long unitDays = (long) findNDays(courseUnit);
                if (onDays > 0 && offDays > 0 && unitDays > 0) {
                    BigInteger courseDays = new BigInteger(courseAmount).multiply(BigInteger.valueOf(unitDays));
                    BigInteger[] cycles = courseDays.divideAndRemainder(BigInteger.valueOf(onDays + offDays));
                    if (cycles[0].signum() > 0 && cycles[1].signum() == 0) {
                        BigDecimal treatmentDays = new BigDecimal(cycles[0].multiply(BigInteger.valueOf(onDays)));
                        return new DirectionSchedule(schedule.route(), rate, null,
                                new IntermittentCourse(courseAmount, courseUnit, treatmentDays));
                    }
                }
            }
            return clarifyIntermittent(dosing, schedule.route(), eyeContext);
        }
        if (EVERY_OTHER_WEEK_MARKER.matcher(dosing).find()) {
            String withoutMarker = EVERY_OTHER_WEEK_MARKER.matcher(dosing).replaceAll(match -> " ".repeat(match.group().length()));
            DirectionSchedule schedule = readAdministration(instructions, withoutMarker, eyeContext);
            if (schedule.clarification() != null) return schedule;
            MatchResult rate = schedule.frequency();
            Matcher alternate = EVERY_OTHER_WEEK_COURSE.matcher(dosing);
            if (rate != null && alternate.region(rate.end(), dosing.length()).matches()
                    && isDailyRate(rate, eyeContext)
                    && !COURSE.matcher(dosing).region(0, rate.start()).find()) {
                String courseAmount = alternate.group(1);
                String courseUnit = String.valueOf(Character.toUpperCase(alternate.group(2).charAt(0)));
                long unitDays = (long) findNDays(courseUnit);
                if (unitDays > 0) {
                    BigInteger courseDays = new BigInteger(courseAmount).multiply(BigInteger.valueOf(unitDays));
                    BigInteger[] cycles = courseDays.divideAndRemainder(BigInteger.valueOf(14));
                    if (cycles[0].signum() > 0 && cycles[1].signum() == 0) {
                        BigDecimal treatmentDays = new BigDecimal(cycles[0].multiply(BigInteger.valueOf(7)));
                        return new DirectionSchedule(schedule.route(), rate, null,
                                new IntermittentCourse(courseAmount, courseUnit, treatmentDays));
                    }
                }
            }
            return clarifyIntermittent(dosing, schedule.route(), eyeContext);
        }
        return null;
    }

    private static DirectionSchedule readAdministration(String instructions, String dosing, boolean eyeContext) {
        EyePair pair = eyeContext ? separateEyeDoses(dosing) : EyePair.NONE;
        if (pair == EyePair.UNSUPPORTED) return new DirectionSchedule("", null, CLARIFY_SEPARATE_EYES);
        // Retain the original character offsets that the dose parser uses for a parenthesized schedule.
        dosing = dosing.replace('(', ' ').replace(')', ' ').replace('×', 'x');
        Matcher od = OD_ABBREVIATION.matcher(dosing);
        boolean hasOd = od.find();
        // Explicit oral wording resolves OD. The OS in "per os" and French "1 ou 2" are not eye sites.
        String routeText = (hasOd ? ORAL_CONTEXT : PER_OS_ROUTE).matcher(dosing).replaceAll(" PO ");
        routeText = FRENCH_NUMERIC_OU.matcher(routeText).replaceAll(" ");
        String route = readRoute(routeText);
        if (eyeContext && conflictingEyeSites(routeText, pair)) {
            return new DirectionSchedule("", null, CLARIFY_SEPARATE_EYES);
        }
        if (NON_EYE_PAIR.matcher(dosing).find()) return new DirectionSchedule(route, null, null);
        if (pair == EyePair.EQUAL) route = "OU";
        else if (eyeContext && dispensingSites(instructions, true) == 0) return new DirectionSchedule(route, null, CLARIFY_ALLOCATION);
        boolean eyeOrOd = hasOd || eyeContext || isEyeSite(route);
        if (FREQUENCY_RANGE.matcher(dosing).find() || hasVariableSchedule(dosing)) {
            return new DirectionSchedule(route, null, eyeOrOd ? CLARIFY_FREQUENCY : null);
        }
        Matcher ceiling = DAILY_LIMIT.matcher(dosing);
        if (ceiling.find() && EXPLICIT_FREQUENCY.matcher(dosing.substring(0, ceiling.start())).find()) {
            dosing = replaceRegionWithSpaces(dosing, ceiling.start(), ceiling.end());
        }
        Matcher schedule = EXPLICIT_FREQUENCY.matcher(dosing);
        MatchResult frequency = schedule.find() ? schedule.toMatchResult() : null;
        String code = frequency == null ? null : frequencyCodeForPhrase(frequency.group().trim(), eyeOrOd);
        // A written schedule without a matching code can still be dispensed manually.
        // Never infer a frequency from its last word or waive an ambiguous eye direction.
        if ("".equals(code)) return new DirectionSchedule(route, null, eyeOrOd ? CLARIFY_FREQUENCY : null);
        if (code != null && HOURLY_FREQUENCY_CODE.matcher(code).matches() && DAYTIME_RESTRICTION.matcher(dosing).find()) {
            return new DirectionSchedule(route, null, eyeOrOd ? CLARIFY_FREQUENCY : null);
        }
        if (code != null) {
            int previousEnd = frequency.end();
            while (schedule.find()) {
                if (!Ascii.equalsIgnoreCase(code, frequencyCodeForPhrase(schedule.group().trim(), eyeOrOd))
                        || wordsOf(dosing.substring(previousEnd, schedule.start())).contains("and")) {
                    String conflict = hasOd ? CLARIFY_OD : CLARIFY_FREQUENCY;
                    return new DirectionSchedule(route, null, eyeOrOd ? conflict : null);
                }
                previousEnd = schedule.end();
            }
        }
        if (!hasOd) return new DirectionSchedule(route, frequency, null);

        MatchResult odToken = od.toMatchResult();
        if (od.find()) return new DirectionSchedule(route, null, CLARIFY_OD);
        boolean canMeanRightEye = eyeContext && (route.isEmpty() || "OD".equals(route));
        if (frequency == null) return new DirectionSchedule(route, canMeanRightEye ? null : odToken,
                canMeanRightEye ? CLARIFY_OD : null);
        boolean namedEye = WRITTEN_EYE.matcher(dosing).find() || OTHER_EYE_ABBREVIATION.matcher(routeText).find();
        if ("OD".equals(code) && !namedEye && (!eyeContext || "PO".equalsIgnoreCase(route))) {
            return new DirectionSchedule(route, frequency, null);
        }
        if (canMeanRightEye) return new DirectionSchedule("OD", frequency, null);
        return new DirectionSchedule(route, null, CLARIFY_OD);
    }

    // Check the resolved frequency so "7 tablets (1 PO OD)" and "7 tablets (1 daily)" both
    // leave the supply out of the dose. The 2 in "(2 times daily)" belongs to the frequency.
    private static boolean hasSeparateParenthesizedDose(String instructions, DirectionSchedule schedule) {
        if (instructions.indexOf('(') < 0 || schedule.frequency() == null || isEyeSite(schedule.route())) return false;
        String dosing = dosingClause(instructions);
        if (hasDoseInParentheses(dosing, schedule.frequency())) return true;
        // An explicit "daily" outside the parentheses can repeat an oral OD inside them.
        Matcher od = OD_ABBREVIATION.matcher(dosing);
        return od.find() && hasDoseInParentheses(dosing, od);
    }

    private static boolean hasDoseInParentheses(String instructions, MatchResult frequency) {
        // The frequency match can start on the space substituted for the opening parenthesis.
        int open = instructions.lastIndexOf('(', frequency.start());
        if (open <= instructions.lastIndexOf(')', frequency.start())) return false;
        Matcher number = DOSE_NUMBER.matcher(instructions);
        if (!number.region(0, open).find()) return false;
        if (frequency.start() > open && number.region(open + 1, frequency.start()).find()) return true;

        // In "(daily dose: 1 tablet)" the dose follows the frequency. Exclude course lengths.
        int close = instructions.indexOf(')', frequency.end());
        String tail = instructions.substring(frequency.end(), close < 0 ? instructions.length() : close);
        String withoutCourse = COURSE.matcher(tail).replaceAll(" ");
        return DOSE_NUMBER.matcher(SHORTHAND_DURATION.matcher(withoutCourse).replaceAll(" ")).find();
    }

    private static boolean hasEyeAbbreviation(String text) {
        if (!OTHER_EYE_ABBREVIATION.matcher(text).find()) return false;
        String cleaned = FRENCH_NUMERIC_OU.matcher(PER_OS_ROUTE.matcher(text).replaceAll(" ")).replaceAll(" ");
        return OTHER_EYE_ABBREVIATION.matcher(cleaned).find();
    }

    private static boolean isEyeDirection(String instructions, String drugForm) {
        if (EYE_DIRECTION.matcher(StringUtils.defaultString(drugForm)).find()) return true;
        if (!EYE_DIRECTION.matcher(instructions).find() && !hasEyeAbbreviation(instructions)) return false;
        return Arrays.stream(TAPER_SEPARATOR.split(instructions)).anyMatch(step -> {
            String dosing = dosingClause(step);
            return EYE_DIRECTION.matcher(dosing).find() || hasEyeAbbreviation(dosing);
        });
    }

    private static String dosingClause(String instructions) {
        return dosingClause(instructions, 0);
    }

    private static boolean hasSchedule(String text) {
        return EXPLICIT_FREQUENCY.matcher(text).find() || OD_ABBREVIATION.matcher(text).find();
    }

    private static int firstScheduleEnd(String text) {
        Matcher explicit = EXPLICIT_FREQUENCY.matcher(text);
        int end = explicit.find() ? explicit.end() : -1;
        Matcher od = OD_ABBREVIATION.matcher(text);
        if (od.find() && (end < 0 || od.end() < end)) {
            end = od.end();
        }
        return end;
    }

    private record TextSpan(int start, int end) {}

    private static TextSpan findMeasurementCondition(String text) {
        return findMeasurementCondition(text, 0, text.length());
    }

    private static TextSpan findMeasurementCondition(String text, int start, int end) {
        TextSpan found = findConditionLead(text, start, end);
        int limit = found == null ? end : found.start();
        Matcher measurement = CONDITION_MEASUREMENT_TOKEN.matcher(text).region(start, limit);
        Matcher threshold = THRESHOLD_AFTER.matcher(text);
        while (measurement.find()) {
            if (!isHoursAbbreviation(text, measurement) && threshold.region(measurement.end(), end).lookingAt()) {
                return new TextSpan(measurement.start(), threshold.end());
            }
        }
        return found;
    }

    private static boolean isHoursAbbreviation(String text, MatchResult measurement) {
        if (!"hr".equalsIgnoreCase(measurement.group())) return false;
        int before = skipWhitespaceBackward(text, measurement.start());
        return before > 0 && isDigit(text.charAt(before - 1));
    }

    private static TextSpan findConditionLead(String text, int start, int end) {
        Matcher lead = CONDITION_LEAD.matcher(text).region(start, end);
        Matcher token = CONDITION_MEASUREMENT_TOKEN.matcher(text);
        Matcher level = CONDITION_LEVEL.matcher(text);
        while (lead.find()) {
            if (token.region(lead.end(), end).lookingAt()) {
                return new TextSpan(lead.start(), token.end());
            }
            if (level.region(lead.end(), end).lookingAt()) {
                return new TextSpan(lead.start(), level.end());
            }
        }
        return null;
    }

    private static int wordBeforeStart(String text, int end) {
        int wordEnd = skipWhitespaceBackward(text, end);
        int start = wordEnd;
        while (start > 0 && (Character.isLetter(text.charAt(start - 1))
                || text.charAt(start - 1) == '\'' || text.charAt(start - 1) == '\u2019')) {
            start--;
        }
        return start;
    }

    private static boolean isNegatedClausePrefix(String text, int pos, boolean allowBridgeVerb) {
        int wordEnd = skipWhitespaceBackward(text, pos);
        int wordStart = wordBeforeStart(text, wordEnd);
        if (wordStart == wordEnd) return false;
        String prev = lowerCase(text.substring(wordStart, wordEnd)).replace('\u2019', '\'');
        if (HOLD_NEGATION_WORDS.contains(prev)) return true;
        if (!allowBridgeVerb || !MODIFICATION_BRIDGE_VERBS.contains(prev)) return false;
        int prevEnd = skipWhitespaceBackward(text, wordStart);
        int prevStart = wordBeforeStart(text, prevEnd);
        if (prevStart == prevEnd) return false;
        return HOLD_NEGATION_WORDS.contains(lowerCase(text.substring(prevStart, prevEnd)).replace('\u2019', '\''));
    }

    private static boolean hasDoseHold(String text, int start, int end) {
        return findDoseHold(text, start, end) != null;
    }

    private static TextSpan findDoseHold(String text, int start, int end) {
        Matcher verb = HOLD_VERB.matcher(text).region(start, end);
        Matcher terminal = HOLD_TERMINAL.matcher(text);
        Matcher nonDoseObject = HOLD_NON_DOSE_OBJECT.matcher(text);
        Matcher nonDoseUntil = HOLD_NON_DOSE_UNTIL.matcher(text);
        Matcher shortDuration = HOLD_SHORT_DURATION.matcher(text);
        Matcher doseFollow = HOLD_DOSE_FOLLOW.matcher(text);
        while (verb.find()) {
            if (isNegatedClausePrefix(text, verb.start(), false)) continue;
            if (nonDoseObject.region(verb.end(), end).lookingAt()
                    || nonDoseUntil.region(verb.end(), end).lookingAt()
                    || shortDuration.region(verb.end(), end).lookingAt()) {
                continue;
            }
            if (terminal.region(verb.end(), end).lookingAt()) {
                return new TextSpan(verb.start(), terminal.end());
            }
            if (doseFollow.region(verb.end(), end).lookingAt()) {
                return new TextSpan(verb.start(), doseFollow.end());
            }
        }
        return null;
    }

    private static boolean hasDoseModification(String text, int start, int end) {
        return findDoseModification(text, start, end) != null;
    }

    private static TextSpan findDoseModification(String text, int start, int end) {
        Matcher mod = DOSE_MODIFICATION.matcher(text).region(start, end);
        while (mod.find()) {
            if (!isNegatedClausePrefix(text, mod.start(), true)) {
                return new TextSpan(mod.start(), mod.end());
            }
        }
        return null;
    }

    private static TextSpan earlierSpan(TextSpan first, TextSpan second) {
        if (first == null) return second;
        if (second == null) return first;
        return second.start() < first.start() ? second : first;
    }

    private static TextSpan findAdditionalDose(String text, int start, int end) {
        TextSpan earliest = null;
        Matcher additional = ADDITIONAL_DOSE.matcher(text).region(start, end);
        Matcher testSupply = ATTACHED_TEST_SUPPLY_PATTERN.matcher(text);
        while (additional.find()) {
            if (isNegatedClausePrefix(text, additional.start(), false)
                    || testSupply.region(additional.start(), end).lookingAt()) {
                continue;
            }
            earliest = new TextSpan(additional.start(), additional.end());
            break;
        }
        earliest = earlierSpan(earliest, findDoseHold(text, start, end));
        return earlierSpan(earliest, findDoseModification(text, start, end));
    }

    private static boolean hasLaterSentenceDose(String dosing) {
        int sentenceBreak = firstSentenceBreak(dosing, 0, dosing.length());
        return sentenceBreak >= 0
                && hasSchedule(dosing.substring(0, sentenceBreak))
                && findAdditionalDose(dosing, sentenceBreak + 1, dosing.length()) != null;
    }

    private static int firstSentenceBreak(String text, int start, int end) {
        Matcher punct = SENTENCE_PUNCTUATION.matcher(text).region(start, end);
        Matcher abbrev = DOSING_ABBREVIATION.matcher(text).useTransparentBounds(true);
        while (punct.find()) {
            if (text.charAt(punct.start()) != '.') {
                return punct.start();
            }
            int windowStart = Math.max(0, punct.start() - 10);
            if (!abbrev.region(windowStart, punct.start()).find()) {
                return punct.start();
            }
        }
        return -1;
    }

    private static boolean endsWithDoseIndication(String text, int end) {
        int windowStart = Math.max(0, end - 64);
        String tail = text.substring(windowStart, end);
        String lead = INDICATION_QUALIFIER.matcher(tail).replaceFirst("");
        Matcher indication = DOSE_INDICATION.matcher(lead);
        if (!indication.find()) return false;
        Matcher prior = HORIZONTAL_WORD_END.matcher(lead).region(0, indication.start());
        if (prior.find() && NON_INDICATION_PRIOR_WORDS.contains(lowerCase(prior.group(1)))) {
            return false;
        }
        int clauseStart = lastClauseBoundaryEnd(text, end);
        if (clauseStart > 0) {
            String firstWord = wordAt(text, skipWhitespaceForward(text, clauseStart), end);
            if (firstWord != null && MONITORING_CLAUSE_VERBS.contains(lowerCase(firstWord))) {
                return false;
            }
        }
        return true;
    }

    private static int advanceIfLookingAt(Pattern pattern, String text, int pos) {
        Matcher matcher = pattern.matcher(text).region(pos, text.length());
        return matcher.lookingAt() ? matcher.end() : pos;
    }

    private static int advanceSupplyAmountToken(String text, int pos) {
        int end = advanceIfLookingAt(SUPPLY_NUMBER, text, pos);
        return end > pos ? end : advanceIfLookingAt(SUPPLY_WORD_AMOUNT, text, pos);
    }

    private static int consumeSupplyAmount(String text, int start) {
        int end = advanceSupplyAmountToken(text, start);
        if (end == start) return start;
        int afterDash = advanceIfLookingAt(SUPPLY_RANGE_SEPARATOR, text, end);
        if (afterDash > end) end = advanceSupplyAmountToken(text, afterDash);
        int afterSpace = advanceIfLookingAt(HORIZONTAL_SPACE, text, end);
        return afterSpace > end ? afterSpace : start;
    }

    private static TextSpan matchTestSupply(String text) {
        int pos = advanceIfLookingAt(LEADING_SPACE, text, 0);
        pos = advanceIfLookingAt(LEADING_ADMIN_VERB, text, pos);
        pos = consumeSupplyAmount(text, pos);
        Matcher modifier = TEST_SUPPLY_MODIFIER.matcher(text);
        while (modifier.region(pos, text.length()).lookingAt()) {
            pos = modifier.end();
        }
        Matcher item = TEST_SUPPLY_ITEM.matcher(text).region(pos, text.length());
        if (!item.lookingAt()) return null;
        int supplyEnd = item.end();
        int tailEnd = advanceIfLookingAt(TEST_SUPPLY_LEAD, text, supplyEnd);
        tailEnd = advanceIfLookingAt(DETERMINER_TOKEN, text, tailEnd);
        tailEnd = advanceIfLookingAt(TEST_SUPPLY_QUALIFIER, text, tailEnd);
        return new TextSpan(supplyEnd, tailEnd);
    }

    private static String stripTestSupplyUse(String text) {
        TextSpan supply = matchTestSupply(text);
        if (supply == null) return text;
        int pos = advanceIfLookingAt(MEASUREMENT_PREFIX, text, supply.end());
        Matcher action = TEST_SUPPLY_ACTION.matcher(text).region(pos, text.length());
        return action.lookingAt() ? text.substring(0, supply.start()) + " " + text.substring(action.end()) : text;
    }

    // "BP >160, BID" can change the dose even though it contains no new tablet count.
    // "Check BP twice daily if high" only gives the schedule for the check.
    private static boolean hasConditionalRate(String text, int start, int end) {
        TextSpan condition = findMeasurementCondition(text, start, end);
        return condition != null && hasSchedule(text.substring(condition.end(), end).replace(')', ' '));
    }

    // Only remove a closed note. A qualifier such as "(sitting)" can occur inside it.
    private static String withoutMonitoringAsides(String text) {
        Matcher opening = MONITORING_ASIDE_START.matcher(text);
        int start = 0;
        StringBuilder result = new StringBuilder();
        while (opening.find(start)) {
            int depth = 1;
            int end = opening.end();
            while (end < text.length() && depth > 0) {
                char next = text.charAt(end++);
                if (next == '(') depth++;
                if (next == ')') depth--;
            }
            if (depth > 0) break;
            result.append(text, start, opening.start()).append(' ');
            // Keep the join and all subsequent dosing steps for the ordinary taper parser.
            // A second dose without a join must remain visible to the schedule check.
            TextSpan dose = findAdditionalDose(text, opening.end(), end - 1);
            if (dose != null) {
                Matcher join = TAPER_SEPARATOR.matcher(text).region(opening.end(), end - 1);
                if (join.find() && join.start() <= dose.start()
                        && findMeasurementCondition(text, opening.start(), join.start()) == null) {
                    result.append(text, join.start(), end - 1).append(' ');
                } else {
                    result.append(text, opening.start(), end);
                }
            } else if (hasConditionalRate(text, opening.start(), end - 1)) {
                result.append(text, opening.start(), end);
            }
            start = end;
        }
        return start == 0 ? text : result.append(text, start, text.length()).toString();
    }

    /** Isolate a dose following a monitoring or supply note before locating amounts and frequencies. */
    private static String administrationText(String written) {
        String text = MEASUREMENT_INTERVAL.matcher(written).replaceAll("$1");
        if (text.indexOf('(') >= 0) text = withoutMonitoringAsides(text);
        Matcher note = LEADING_NOTE.matcher(text);
        if (note.find() && !hasSchedule(text.substring(0, note.start()))) {
            // A counted monitoring rate ("check BP, 3 times daily") is not a dose.
            Matcher separator = NOTE_SEPARATOR.matcher(text).region(note.end(), text.length());
            Matcher dose = DOSE_AFTER_NOTE.matcher(text);
            Matcher rate = WRITTEN_FREQUENCY.matcher(text);
            while (separator.find()) {
                int start = separator.end();
                if (dose.region(start, text.length()).lookingAt() && !rate.region(start, text.length()).lookingAt()) {
                    // If the dose has no rate of its own, leave it unset. The preceding
                    // monitoring rate must never supply a frequency for the medication.
                    text = text.substring(start);
                    break;
                }
            }
        }
        text = stripTestSupplyUse(text);
        Matcher supply = DISPENSING_SCHEDULE.matcher(text);
        if (supply.find() && hasSchedule(text.substring(0, supply.start()))) {
            text = supply.replaceFirst(" ");
        }
        return text;
    }

    /** Compare the proposed number of tablets or capsules with the written dispensing count. */
    static boolean conflictingDispenseCount(String written, String quantity, String unit) {
        if (written == null) return false;
        Matcher supply = WRITTEN_DISPENSE_COUNT.matcher(written);
        if (!supply.find()) return false;
        DispenseQuantity proposed = parseDispenseQuantity(quantity);
        String recordedUnit = hasUnitName(unit) ? unit.strip() : proposed.unit();
        // Package quantities cannot be compared to individual tablets or capsules.
        if (proposed.amount() == null || recordedUnit != null && !DISPENSING_UNIT.matcher(recordedUnit).matches()) return false;
        do {
            if (proposed.amount().compareTo(new BigDecimal(supply.group(1))) != 0) return true;
        } while (supply.find());
        return false;
    }

    private static int lastClauseBoundaryEnd(String text, int end) {
        for (int i = end - 1; i >= 0; i--) {
            char ch = text.charAt(i);
            if (ch == ',' || ch == ';' || ch == '!' || ch == '?' || ch == '\r' || ch == '\n') {
                return i + 1;
            }
            if (ch == '.' && (i + 1 >= end || Character.isWhitespace(text.charAt(i + 1)))) {
                return i + 1;
            }
        }
        return 0;
    }

    private static boolean describesDose(String instructions, Matcher measurement, Matcher doseCondition,
            int firstSentenceBreak, int firstScheduleEnd, TextSpan leadingSupply) {
        int mStart = measurement.start();
        int condWindowStart = Math.max(0, mStart - 48);
        if (doseCondition.region(condWindowStart, mStart).find()) {
            return true;
        }
        boolean scheduleBefore = firstScheduleEnd >= 0 && firstScheduleEnd <= mStart;
        // Distinguish "if pulse >60 and BP 100-110" from a separate "and INR 2.0-3.0 twice weekly".
        if (measurement.group("range") != null
                && "and".equals(lowerCase(wordBefore(instructions, mStart)))) {
            if (!scheduleBefore) return false;
            int clauseStart = lastClauseBoundaryEnd(instructions, mStart);
            return wordsOf(instructions.substring(clauseStart, mStart)).stream().anyMatch(CONDITION_WORDS::contains);
        }
        // A measurement attached to a dispensed strip or lancet describes use of that supply.
        if (leadingSupply != null && leadingSupply.end() == mStart) return true;
        boolean sentenceBreakBefore = firstSentenceBreak >= 0 && firstSentenceBreak < mStart;
        // In "for high blood pressure daily" the rate belongs to the dose. In
        // "for BP monitoring daily" or "Go for blood work twice weekly" it belongs to the check.
        return measurement.group("rate") != null
                && !LAB_ORDER_MEASUREMENT.matcher(measurement.group()).matches()
                && !sentenceBreakBefore
                && endsWithDoseIndication(instructions, mStart)
                && !scheduleBefore;
    }

    private static String dosingClause(String instructions, int start) {
        if (instructions.indexOf('(') >= 0) {
            // Both the dose scanner and the duration scanner use offsets into the original text.
            instructions = PARENTHETICAL_SUPPLY.matcher(instructions).replaceAll(match -> " ".repeat(match.end() - match.start()));
        }
        // Monitoring can be the only recognized rate. Never borrow it for the medication.
        Matcher measurement = MEASUREMENT_SCHEDULE.matcher(instructions.replace('×', 'x')).region(start, instructions.length());
        if (measurement.find()) {
            Matcher doseCondition = DOSE_CONDITION.matcher(instructions).useTransparentBounds(true);
            int firstBreak = firstSentenceBreak(instructions, 0, instructions.length());
            int firstSchedEnd = firstScheduleEnd(instructions);
            TextSpan leadingSupply = matchTestSupply(instructions);
            do {
                if (!describesDose(instructions, measurement, doseCondition, firstBreak, firstSchedEnd, leadingSupply)) {
                    instructions = instructions.substring(0, measurement.start());
                    break;
                }
            } while (measurement.find());
        }
        Matcher otherInstruction = NON_DOSING_CLAUSE.matcher(instructions);
        return otherInstruction.find(start) ? instructions.substring(0, otherInstruction.start()) : instructions;
    }

    private static boolean isTimingInterval(String directions, int start) {
        return INTERVAL_WORDS.contains(lowerCase(wordBefore(directions, start)));
    }

    private record EyeDoseClause(String text, String courseCount) {}

    /** Keep a course summary for validation, outside the individual dose and site counts. */
    private static EyeDoseClause eyeDoseClause(String instructions) {
        // Inspect one administration step, even when the only later step is "then stop".
        Matcher nextStep = TAPER_SEPARATOR.matcher(instructions);
        String dosing = dosingClause(nextStep.find() ? instructions.substring(0, nextStep.start()) : instructions);
        dosing = StringUtils.stripEnd(dosing, " ,;\t\r\n");
        Matcher warning = EXCLUDED_EYE.matcher(dosing);
        if (warning.find()) {
            String dose = dosing.substring(0, warning.start()).stripTrailing();
            if (treatsOppositeEye(dose, warning.group(1))) dosing = dose;
        }
        Matcher course = COURSE_DROP_COUNT.matcher(dosing);
        return course.find() ? new EyeDoseClause(dosing.substring(0, course.start(1)), course.group(2))
                : new EyeDoseClause(dosing, null);
    }

    /** A warning can be set aside only for a single dose directed at the opposite eye. */
    private static boolean treatsOppositeEye(String dose, String excluded) {
        Matcher sites = EYE_SITE_MENTION.matcher(dose);
        if (sites.find() && sites.find()) return false;
        String route = readRoute(dose);
        if (route.isEmpty() && OD_ABBREVIATION.matcher(dose).find()) route = "OD";
        return ("left".equals(lowerCase(excluded)) ? "OD" : "OS").equals(route);
    }

    /** After the schedule, bare words such as "right away" do not identify another eye. */
    private static boolean multipleEyeSites(String dosing) {
        if (PAIRED_SIDES.matcher(dosing).find()) return true;
        Matcher written = WRITTEN_EYE.matcher(dosing);
        if (written.find() && written.find()) return true;
        Matcher frequency = EXPLICIT_FREQUENCY.matcher(dosing);
        Matcher sites = EYE_SITE_MENTION.matcher(dosing);
        if (frequency.find()) sites.region(0, frequency.start());
        return sites.find() && sites.find();
    }

    private enum EyePair { NONE, EQUAL, UNSUPPORTED }

    /** The card has one dose and one schedule. Only combine two named sites when both can share them. */
    private static EyePair separateEyeDoses(String dosing) {
        if (EXCLUDED_EYE.matcher(dosing).find() || EXCLUDED_EYE_CODE.matcher(dosing).find()) return EyePair.UNSUPPORTED;
        Matcher amounts = EYE_AMOUNT.matcher(dosing);
        if (!amounts.find() || !amounts.find()) {
            return multipleEyeSites(dosing) ? EyePair.UNSUPPORTED : EyePair.NONE;
        }
        Matcher sites = EYE_SITE_MENTION.matcher(dosing);
        if (!sites.find() || !sites.find()) {
            // Explicit totals with a per-eye breakdown are checked by dispensingSites.
            return PER_EYE.matcher(dosing).find() ? EyePair.NONE : EyePair.UNSUPPORTED;
        }
        String direction = dosing.stripLeading();
        Matcher dose = NAMED_EYE_DOSE.matcher(direction);
        if (!dose.lookingAt() || dose.group(2) == null) return EyePair.UNSUPPORTED;
        String first = dose.group(1);
        String side = dose.group(3);
        boolean firstNamesEye = dose.group(4) != null;
        Matcher join = EYE_DOSE_JOIN.matcher(direction).region(dose.end(), direction.length());
        if (!join.lookingAt() || !dose.region(join.end(), direction.length()).lookingAt()) return EyePair.UNSUPPORTED;
        if (side.equalsIgnoreCase(dose.group(3)) || sites.find() || DROP_UNIT.matcher(direction).find(dose.end())) {
            return EyePair.UNSUPPORTED;
        }
        // A short second site must share the first eye label and lead directly into the schedule.
        if (dose.group(4) == null && (!firstNamesEye
                || !EXPLICIT_FREQUENCY.matcher(direction.substring(dose.end()).stripLeading()).lookingAt())) {
            return EyePair.UNSUPPORTED;
        }
        ExactAmount firstDose = ExactAmount.parse(convertWordToNumerical(first));
        ExactAmount other = ExactAmount.parse(convertWordToNumerical(dose.group(1)));
        return firstDose.compareValueTo(other) == 0 ? EyePair.EQUAL : EyePair.UNSUPPORTED;
    }

    /**
     * Use a per-eye dose twice and an allocated total once. Zero flags contradictory amounts
     * so neither a quantity nor a duration can be inferred.
     * A stored taper's structured dose describes the first step. Its individual steps use their own directions.
     */
    private static int dispensingSites(String directions, boolean eyeContext) {
        if (directions == null) return 1;
        String dosing = eyeDoseClause(directions).text();
        // The editor can only redraw a two-site dose as "in each eye".
        if (NON_EYE_PAIR.matcher(dosing).find()) return 0;
        if (!eyeContext) return 1;
        EyePair pair = separateEyeDoses(dosing);
        if (pair == EyePair.EQUAL) return 2;
        if (pair == EyePair.UNSUPPORTED) return 0;
        Matcher perEye = PER_EYE.matcher(dosing);
        if (!perEye.find()) return 1;
        Matcher allocation = ALLOCATED_DROPS.matcher(dosing).region(0, perEye.end());
        if (allocation.find() && !isLabelledNotADose(dosing, allocation.start())) {
            return consistentDropCounts(allocation.group(1), allocation.group(2)) ? 1 : 0;
        }
        Matcher breakdown = PER_EYE_WITH_TOTAL.matcher(dosing);
        if (breakdown.find() && !isLabelledNotADose(dosing, breakdown.start())) {
            String total = Objects.requireNonNullElse(breakdown.group(2), breakdown.group(3));
            return consistentDropCounts(total, breakdown.group(1)) ? 2 : 0;
        }
        // Two administered amounts without a recognized allocation cannot be multiplied safely.
        Matcher amounts = EYE_AMOUNT.matcher(dosing);
        if (amounts.find() && amounts.find() && !SUPPLY_LABEL.matcher(dosing).region(0, amounts.start()).find()) return 0;
        // The site can precede the dose ("OU 2 drops total"). Course and supply notes are already excluded.
        Matcher total = TOTAL_DROPS.matcher(dosing);
        while (total.find()) {
            if (!isLabelledNotADose(dosing, total.start())) return 1;
        }
        return 2;
    }

    private static boolean consistentDropCounts(String total, String each) {
        ExactAmount dose = ExactAmount.parse(convertWordToNumerical(total));
        ExactAmount perEye = ExactAmount.parse(convertWordToNumerical(each));
        return dose.compareValueTo(perEye.times(2)) == 0;
    }

    /**
     * Number of sites to multiply by when converting between a structured dose and a supply.
     * The legacy editor stores the dose per eye for an explicit per-eye direction, but stores
     * the full dose for an allocated total. A taper's first dose cannot describe the course.
     *
     * @param rx staged prescription, possibly with a product heading and dispensing footer
     * @return two for a per-eye dose, one for a single dose or total, zero to withhold a suggestion
     */
    public static int quantitySuggestionSites(RxPrescriptionData.Prescription rx) {
        String written = trimSpecial(rx);
        String directions = administrationText(written);
        String dosing = dosingClause(directions);
        if (hasMultipleDosingSteps(directions) || dailyLimits(written).find() || WRITTEN_DISPENSE_COUNT.matcher(written).find()
                || hasVariableSchedule(dosing) || DAYS_PER_WEEK.matcher(dosing).find()
                || ON_OFF_MARKER.matcher(dosing).find() || EVERY_OTHER_WEEK_MARKER.matcher(dosing).find()
                || ALTERNATE_DURATION.matcher(dosing).find()) {
            return 0;
        }
        boolean eyeContext = isEyeDirection(directions, rx.getDrugForm());
        if (eyeContext) {
            if (eyeDirectionClarification(directions, rx.getDrugForm()) != null) return 0;
        } else {
            DirectionSchedule schedule = readSchedule(directions, false);
            if (schedule.clarification() != null || (schedule.frequency() == null && hasSchedule(written))
                    || hasSeparateParenthesizedDose(directions, schedule)) return 0;
        }
        return dispensingSites(directions, eyeContext);
    }

    /**
     * Checks the proposed written instructions, including each step of a taper.
     * @param instructions the proposed directions
     * @param drugForm the selected product form, if known
     * @return a clarification request when OD cannot be resolved, otherwise null
     */
    public static String eyeDirectionClarification(String instructions, String drugForm) {
        if (instructions == null) return null;
        instructions = administrationText(instructions);
        boolean eyeContext = isEyeDirection(instructions, drugForm);
        String clarification = scheduleClarification(instructions, eyeContext);
        if (clarification != null) return clarification;
        if (!eyeContext) return null;
        boolean taper = hasMultipleDosingSteps(instructions);
        if (taper || eyeDoseClause(instructions).courseCount() != null) {
            var preview = new RxPrescriptionData.Prescription(0, "", 0);
            preview.setDrugForm(drugForm);
            if (taper) {
                if (!sumTaperSegments(preview, instructions, true)) return CLARIFY_TAPER;
            } else {
                preview.setSpecial(instructions);
                if (parseDirections(preview, true).courseTotal() == null) return CLARIFY_COURSE;
            }
        }
        return null;
    }

    private static String scheduleClarification(String instructions, boolean eyeContext) {
        for (String step : TAPER_SEPARATOR.split(instructions, -1)) {
            String clarification = readSchedule(step, eyeContext).clarification();
            if (clarification != null) return clarification;
        }
        return null;
    }

    private static boolean hasMultipleDosingSteps(String instructions) {
        String[] steps = TAPER_SEPARATOR.split(instructions, -1);
        return steps.length > 2 || (steps.length == 2 && !isTaperEndMarker(steps[1]));
    }

    private static DirectionAmounts refuseCalculation(RxPrescriptionData.Prescription rx, String instructions,
                                                      String clarification) {
        setEmptyValues(rx);
        rx.setDurationSpecifiedByUser(false);
        rx.setSpecial(instructions);
        List<String> problems = RxInstructionPolicy.checkInstructions(instructions.trim());
        problems.add(clarification);
        rx.setPolicyViolations(problems);
        return DirectionAmounts.UNAVAILABLE;
    }

    /**
     * Parses the prescription's free-text instructions into dose, route, frequency,
     * duration and quantity fields, preserving the original instructions.
     *
     * <p>The number that opens the directions is read by what follows it (issue #3876):
     * <ul>
     *   <li>A product strength such as {@code 1000 mg} is turned into dispensable units per
     *       administration. When the selected product has one known strength in a comparable unit
     *       ({@code dosage} {@code "500.0mg"} as the Rx page stages it, {@code "500.0 mg"} from the
     *       legacy drug-choice page), the strength is divided by it: two tablets here. A result that
     *       is not a whole number of units (or, for tablets, of halves or quarters), or a liquid
     *       product whose volume per dose is not written, leaves the dose unset. Without a
     *       comparable product strength (a custom drug, a strength in another measure, a combination
     *       product staged as {@code "325.0mg 30.0mg"} or {@code "5.0 mg / 325.0 mg"}, whose
     *       components are not compared) one unit per administration is assumed, and a strength
     *       range keeps its proportions ({@code 500-1000 mg} is one to two units).</li>
     *   <li>A concentration such as {@code 250 mg/5 mL} or a dose per body size such as
     *       {@code 10 mg/kg} names the product and supplies no administered amount, so no dose or
     *       quantity is calculated from it.</li>
     *   <li>A volume, a unit count, a gram amount applied to the skin or a mucosa, a non-oral IU
     *       amount, and a gram or IU amount written with {@code /dose} or {@code per dose} are the
     *       administered dose as typed.</li>
     * </ul>
     * When the leading number named the product, an explicit amount written before the frequency
     * takes precedence: a count with its dosage form ({@code (2 tabs)}, {@code PO 2 tablets TID}),
     * a bare count before the route or the frequency, a volume or a unit count. An amount written as
     * a vehicle, a ceiling or a dispensing amount ({@code in 100 mL}, {@code max 8 tabs},
     * {@code #30 tabs}) is never the dose. Fractions keep their numerator and denominator until the
     * dispense quantity is rounded, once, upward, at the end; a mixed number ({@code 1 1/2}) is read
     * whole.
     *
     * @param rx prescription to update; null is ignored
     */
    public static void instrucParser(RxPrescriptionData.Prescription rx) {
        parseDirections(rx, false);
        // A count after the last step can refer to the entire taper. Check the final, rounded
        // suggestion once, never the individual steps used to calculate it.
        if (rx != null && !"0".equals(rx.getQuantity())
                && conflictingDispenseCount(rx.getSpecial(), rx.getQuantity(), rx.getUnitName())) {
            rx.setQuantity("0");
            rx.getPolicyViolations().add(CLARIFY_DISPENSING);
        }
    }

    /**
     * The parse behind {@link #instrucParser}. Returns the maximum dose for deriving duration
     * from a dispense quantity and the exact course total, when calculated, for summing taper
     * steps before rounding.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @SuppressWarnings("java:S3776") // the legacy parser body of instrucParser, renamed here; its complexity predates this change and its decomposition is follow-up work
    private static DirectionAmounts parseDirections(RxPrescriptionData.Prescription rx, boolean inheritedEyeContext) {
        if (rx == null) {
            return DirectionAmounts.UNAVAILABLE;
        }
        String written = StringUtils.defaultString(rx.getSpecial());
        String instructions = administrationText(written);
        boolean eyeContext = inheritedEyeContext || isEyeDirection(instructions, rx.getDrugForm());

        // A tapering course joins segments with "then"; each states its own dose, frequency and
        // duration, and the course dispenses their sum over their total days.
        if (TAPER_SEPARATOR.matcher(instructions).find()) {
            String clarification = scheduleClarification(instructions, eyeContext);
            if (clarification != null) return refuseCalculation(rx, written, clarification);
            if (sumTaperSegments(rx, instructions, eyeContext)) {
                rx.setSpecial(written);
                rx.setPolicyViolations(RxInstructionPolicy.checkInstructions(written.trim()));
                return DirectionAmounts.UNAVAILABLE;
            }
            if (!hasQuantityUnit(rx) && hasMultipleDosingSteps(instructions)) {
                return refuseCalculation(rx, written, CLARIFY_TAPER);
            }
        }

        // All values should be reset before each iteration as it is unknown if any previously entered
        // quantity values have been removed.
        setEmptyValues(rx);

        String frequency = "";
        String duration = "0";
        String method = "";
        String durationUnit = "";
        String durationUnitSpec = "";
        String amountFrequency = "";
        String amountMethod = "";
        String takeMinFrequency = "";
        String takeMaxFrequency = "";
        String takeMinMethod = "";
        String takeMaxMethod = "";
        String takeMin = "0";
        String takeMax = "0";
        int quantity = 0;
        int frequencyStart = -1;
        int frequencyEnd = -1;
        NumberToken fractionBeforeFrequency = null;

        //do we have some policies/restrictions we want to run?
        List<String> policyViolations = RxInstructionPolicy.checkInstructions(written.trim());

        // Normalize before locating the frequency so offsets still refer to the same string.
        // Keep the prescriber's original wording for display, policy checks and persistence.
        instructions = MIXED_HALF.matcher(instructions).replaceAll(m -> convertWordToNumerical(m.group(1)) + " 1/2")
                .replace("½", " 1/2").replace("¼", " 1/4").replace("¾", " 3/4");
        instructions = WRITTEN_FRACTION.matcher(instructions)
                .replaceAll(m -> "half".equalsIgnoreCase(m.group(1)) ? "1/2" : "1/4");

        // Instructions to monitor or return as needed do not change a scheduled dose.
        boolean prn = AS_NEEDED.matcher(dosingClause(instructions)).find();

        // A method word is a whole word ("intake" and "mistake" are not "take"; "Take1" still is).
        // Which occurrence opens the dose is decided in scanInstruction: a trailing ", take with
        // food" after the dose and frequency is advice, while "Amoxicillin 250 mg/5 mL: take 7.5 mL"
        // and "Please take 1 tab" open the dose although the method is not the first word.
        Pattern[] methods = METHOD_PATTERNS;
        DirectionSchedule schedule = readSchedule(instructions, eyeContext);
        String route = schedule.route();
        if (schedule.clarification() != null) policyViolations.add(schedule.clarification());
        boolean separateDose = !eyeContext && hasSeparateParenthesizedDose(instructions, schedule);
        MatchResult matcher = separateDose ? null : schedule.frequency();
        if (matcher != null) {
            String matchedFrequency = matcher.group().trim();
            frequency = OD_ABBREVIATION.matcher(matchedFrequency).matches() ? "OD" : frequencyCodeForPhrase(matchedFrequency, eyeContext);
            frequencyStart = matcher.start();
            frequencyEnd = matcher.end();
            //     p("here11", instructions);
            //since "\\s+[0-9]+-[0-9]+\\s+" is a case in "\\s+[0-9]+\\s+", check the latter regex first.
            NumberRange frequencyRange = findRangeBeforeFrequency(instructions, matcher.start());
            // A date or a threshold written just before the frequency ("starting 3-15 bid",
            // "if SBP > 140 bid") is not the dose, whether it reads as a range or as a number.
            if (frequencyRange != null) {
                if (!isDatedOrCompared(instructions, frequencyRange.start)) {
                    takeMinFrequency = frequencyRange.min;
                    takeMaxFrequency = frequencyRange.max;
                }
            } else {
                NumberToken frequencyAmount = findDecimalBeforeFrequency(instructions, matcher.start());
                if (frequencyAmount != null && isDatedOrCompared(instructions, frequencyAmount.start)) {
                    frequencyAmount = null;
                }
                if (frequencyAmount == null) {
                    // Whether a fraction here is the dose depends on the leading amount, which is
                    // read below; keep it aside until then.
                    fractionBeforeFrequency = findFractionBefore(instructions, matcher.start());
                }
                if (frequencyAmount != null) {
                    amountFrequency = frequencyAmount.value;
                } else if (fractionBeforeFrequency == null) {
                    amountFrequency = findWordAmountBefore(instructions, matcher.start());
                }
            }
        }
        //check if method is specified, if yes, check the number after method, which maybe the number to take for a frequency.
		//if no, check if a number is specified at beginning.
		if (!instructions.isEmpty()) {
            // Digits in "3 times daily" or "Q6H" are never the amount to take.
            InstructionSegment instructionSegment = scanInstruction(instructions, methods, route, rx, frequencyStart,
                    frequencyEnd);
            // A strength describes the product, not a count of its units: it becomes units per
            // administration (issue #3876). A product-only lead (a concentration, a dose per body
            // size) supplies no amount, so nothing is assumed for it. Explicit amounts written
            // before the frequency take precedence below.
            if (instructionSegment.productAmount == AmountKind.STRENGTH) {
                String[] units = keepsTypedGramAmount(instructionSegment, rx)
                        ? new String[] {instructionSegment.productMin, instructionSegment.productMax}
                        : unitsPerDose(instructionSegment, rx);
                takeMin = units[0];
                takeMax = units[1];
            }
			if (instructionSegment.method != null) {
				method = instructionSegment.method;
                    }
			if (instructionSegment.takeMin != null) {
				takeMinMethod = instructionSegment.takeMin;
                    }
			if (instructionSegment.takeMax != null) {
				takeMaxMethod = instructionSegment.takeMax;
			}
			if (instructionSegment.amountMethod != null) {
				amountMethod = instructionSegment.amountMethod;
                            }
			if (instructionSegment.amountFrequency != null) {
				amountFrequency = instructionSegment.amountFrequency;
                        }
            // A fraction just before the frequency is the dose when it completes a mixed number
            // ("Take 1 1/2 TID") or when nothing earlier gave an amount ("1000 mg po 1/2 tid"). It
            // never replaces an explicit count, where it is a schedule or a ratio rather than a dose
            // ("Take 1 tab x 3/7 BID", "if SBP > 140/90 BID").
            if (fractionBeforeFrequency != null && (fractionBeforeFrequency.mixedNumber
                    || (!instructionSegment.hasLeadingAmount() && isPlainDoseFraction(instructions, fractionBeforeFrequency)))) {
                amountFrequency = fractionBeforeFrequency.value;
            }
            // "250 mg/5 mL PO 10 mL TID", "1000 mg (2 tabs) po tid": when the leading number named
            // the product rather than a dose, an explicit amount written before the frequency is the
            // administered dose (review of #5077). A leading count such as "Take 1 sachet in 125 mL
            // BID" is kept, directions that name no product ("Mix medication in 100 mL BID") stay
            // unparsed, and vehicles, ceilings and dispensing amounts are skipped.
            boolean leadingNumberNamedProduct = instructionSegment.productAmount != null;
            if (leadingNumberNamedProduct && frequencyStart >= 0 && amountFrequency.isEmpty() && takeMinFrequency.isEmpty()) {
                UnitAmount unitAmount = findAmountWithUnitBeforeFrequency(instructions, frequencyStart, instructionSegment);
                if (unitAmount == null) {
                    unitAmount = findExplicitAmountAfterProduct(instructions, instructionSegment.productEnd, frequencyStart);
                }
                if (unitAmount != null && unitAmount.range()) {
                    takeMinFrequency = unitAmount.min();
                    takeMaxFrequency = unitAmount.max();
                } else if (unitAmount != null) {
                    amountFrequency = unitAmount.min();
                }
            }
                    }

		/*    p(takeMinMethod);
		p(takeMaxMethod);
		p(takeMinFrequency);
		p(takeMaxFrequency);*/
        if (!takeMinMethod.equals("") && takeMinFrequency.equals("")) {

            takeMin = takeMinMethod;
            takeMax = takeMaxMethod;
        } else if (takeMinMethod.equals("") && !takeMinFrequency.equals("")) {
            takeMin = takeMinFrequency;
            takeMax = takeMaxFrequency;
        } else if (!takeMinMethod.equals("") && !takeMinFrequency.equals("")) {// when method and frequency both gives values of takemin and takemax,
            //assume use the frequency one is correct.
            takeMin = takeMinFrequency;
            takeMax = takeMaxFrequency;
        }
        //check if a frequency is specified, if yes, check the number before the freq, which is the number to have, check if the number match the previous.
        //if yes, use that as the quantity per frequency, if not, use the frequency number as quantity.
        if (!amountMethod.equals("") && amountFrequency.equals("")) {
            takeMin = amountMethod;
            takeMax = takeMin;
        } else if (amountMethod.equals("") && !amountFrequency.equals("")) {
            takeMin = amountFrequency;
            takeMax = takeMin;
        } else if (!amountMethod.equals("") && !amountFrequency.equals("")) { // when method and frequency both gives values of takemin and takemax,
            //assume use the frequency one is correct.
            takeMin = amountFrequency;
            takeMax = amountFrequency;
        }

        // Scan in reading order, keeping the number and its unit together. A later "28 days"
        // on the bottle cannot outrank an earlier "1 week" on the prescription.
        String dosing = dosingClause(instructions, Math.max(0, frequencyEnd));
        IntermittentCourse intermittent = schedule.intermittent();
        if (intermittent != null) {
            duration = intermittent.duration();
            durationUnit = intermittent.durationUnit();
        } else {
            Matcher course = COURSE.matcher(dosing);
            while (course.find()) {
                if (course.start() >= frequencyStart && course.start() < frequencyEnd) continue;
                if (DAYS_PER_WEEK.matcher(dosing).region(course.start(2), dosing.length()).lookingAt()) continue;
                if (isTimingInterval(dosing, course.start())) continue;
                String amount = course.group(1);
                duration = amount.startsWith(".") ? "0" + amount : amount;
                durationUnitSpec = course.group(2);
                break;
            }

            // n/7, n/52 and n/12 state a duration in days, weeks or months. The shorthand is read only
            // when no duration with a unit was written, and only after the frequency or introduced by
            // "x" or "for", so that a dose fraction such as "1/2 tab" or a mixed number is never taken
            // for one. After a date word ("until 11/12", "starting 3/12") the token is a date.
            if (durationUnitSpec.isEmpty()) {
                Matcher shorthand = SHORTHAND_DURATION.matcher(dosing);
                while (shorthand.find()) {
                    boolean introduced = shorthand.group(1) != null;
                    boolean afterFrequency = frequencyStart >= 0 && shorthand.start(2) > frequencyStart;
                    boolean dated = !introduced && DATE_WORDS.contains(lowerCase(wordBefore(dosing, shorthand.start(2))));
                    if ((introduced || afterFrequency) && !dated && !isTimingInterval(dosing, shorthand.start(2))) {
                        duration = shorthand.group(2);
                        durationUnitSpec = switch (shorthand.group(3)) {
                            case "7" -> "days";
                            case "52" -> "weeks";
                            default -> "months";
                        };
                        break;
                    }
                }
            }

            // Only a recognized schedule can supply a missing duration unit.
            if (durationUnitSpec.isEmpty()) {
                if (!frequency.isEmpty()) {
                    PeriodicFrequency period = periodicFrequency(frequency);
                    durationUnit = period == null ? "D" : period.durationUnit();
                }
            } else {
                durationUnit = String.valueOf(Character.toUpperCase(durationUnitSpec.charAt(0)));
            }
        }

        boolean alternateDuration = ALTERNATE_DURATION.matcher(dosing).find();
        if (alternateDuration) duration = "0";
        if (separateDose || NUMERIC_COMMA.matcher(dosing).find()) {
            takeMin = "0";
            takeMax = "0";
        }
        // Amounts stay as text (decimals, or fractions such as 5/6) until here, so a fraction
        // is not approximated before the quantity is rounded.
        ExactAmount minimumDose = ExactAmount.parse(takeMin);
        ExactAmount maximumDose = ExactAmount.parse(takeMax);
        if (maximumDose.compareValueTo(minimumDose) < 0) {
            rx.setTakeMin(minimumDose.numerator(), minimumDose.denominator());
            rx.setTakeMax(maximumDose.numerator(), maximumDose.denominator());
            rx.setSpecial(written);
            var problems = new ArrayList<>(policyViolations);
            problems.add("The entered maximum dose is below the minimum. Review the written range.");
            rx.setPolicyViolations(problems);
            return DirectionAmounts.UNAVAILABLE;
        }

        // A quantity in packages or time units cannot be inferred from administered units.
        boolean isUnitNameUsed = hasQuantityUnit(rx);
        rx.setQuantity(rx.getQuantity().trim());
        ExactAmount courseTotal = null;
        ExactAmount dispensePerAdministration = maximumDose.times(dispensingSites(instructions, eyeContext));
        if (new BigDecimal(duration).signum() == 0) {//if duration is not specified, find duration based on quantity
            rx.setDurationSpecifiedByUser(false);
            String derived = isUnitNameUsed || prn || dailyLimits(written).find()
                    || alternateDuration ? null
                    : wholeDurationUnits(rx.getQuantity(), dispensePerAdministration, frequency, durationUnit);
            rx.setDuration(derived == null ? "0" : derived);
        } else {//if duration is valid, find quantity based on duration
            rx.setDurationSpecifiedByUser(true);
            rx.setDuration(duration);
            // An explicit course always includes a unit. Reversed dose bounds were rejected above.
            if (!isUnitNameUsed && !minimumDose.isZero() && !frequency.isEmpty()
                    && withinDailyLimit(written, dispensePerAdministration, frequency)) {
                BigDecimal dosingDays = intermittent != null
                        ? intermittent.treatmentDays()
                        : new BigDecimal(duration).multiply(BigDecimal.valueOf(findNDays(durationUnit)));
                courseTotal = exactDispenseTotal(dispensePerAdministration, dosingDays, frequency);
                quantity = courseTotal.ceilingUnits();
            }

        }

        if (eyeContext) {
            String count = eyeDoseClause(instructions).courseCount();
            if (count != null && (courseTotal == null || ExactAmount.parse(count).compareValueTo(courseTotal) != 0)) {
                return refuseCalculation(rx, written, CLARIFY_COURSE);
            }
        }

        //if drug route is in prescript is different from specified, set it to specified.
        if (!route.equals("") && !route.equalsIgnoreCase(rx.getRoute())) {
            rx.setRoute(route);
        }

        rx.setTakeMax(maximumDose.numerator(), maximumDose.denominator());
        rx.setTakeMin(minimumDose.numerator(), minimumDose.denominator());
        rx.setMethod(method);
        rx.setFrequencyCode(frequency);
        rx.setDurationUnit(durationUnit);
        rx.setPrn(prn);
        if (!isUnitNameUsed && quantity != 0) {
            rx.setQuantity(Integer.toString(quantity));
        }

        rx.setSpecial(written);

        if (rx.isCustomNote()) {
            rx.setQuantity(null);
            rx.setUnitName(null);
        }

        rx.setPolicyViolations(policyViolations);
        return new DirectionAmounts(minimumDose, maximumDose, courseTotal);
    }

    /**
     * Reads a tapering course whose segments are joined by "then" or "followed by", such as
     * {@code Take 3 tabs daily x 3 days, then 2 tabs daily x 3 days, then 1 tab daily x 3 days}. Every
     * segment must state a dose, a frequency and a duration; the course then dispenses the segments'
     * exact totals added together and rounded upward once (1 1/2 tablets for 3 days then 1/2 for 3 days
     * is 6, not 5 + 2) and lasts their total number of days, while the card shows the first segment's
     * dose, frequency, method and route. A segment
     * that cannot be read on its own (an open-ended "then stop") leaves the directions to the ordinary
     * single-segment parse, and a quantity typed with its own unit is never recalculated.
     *
     * @return true when the prescription was filled from the segments
     */
    private static boolean sumTaperSegments(RxPrescriptionData.Prescription rx, String instructions, boolean eyeContext) {
        if (hasQuantityUnit(rx)) {
            return false;
        }
        String[] segments = TAPER_SEPARATOR.split(instructions, -1);
        int segmentCount = segments.length;
        // A closing "then stop" states no dose; with only one dosing segment left, the ordinary
        // parse reads the directions (and keeps a duration unit other than days).
        if (segmentCount > 1 && isTaperEndMarker(segments[segmentCount - 1])) {
            segmentCount--;
        }
        // A measurement-dependent alternative does not describe two consecutive courses.
        if (segmentCount < 2 || findMeasurementCondition(instructions) != null) {
            return false;
        }
        ExactAmount courseTotal = ExactAmount.ZERO;
        BigDecimal totalDays = BigDecimal.ZERO;
        DirectionAmounts firstDose = DirectionAmounts.UNAVAILABLE;
        String firstFrequency = "";
        String firstMethod = "";
        String firstRoute = "";
        String inheritedRoute = "";
        boolean coursePrn = false;
        try {
            for (int i = 0; i < segmentCount; i++) {
                String segment = stripTrailingCommas(segments[i]);
                if (segment.isEmpty()) {
                    return false;
                }
                // A later segment that names no method or route retains the method and route,
                // as if written: "Apply 2 g bid x 2 weeks then 2 g daily x 2 weeks" stays grams of
                // cream, and IU after "Take ... po" stays a strength.
                String step = i == 0 ? segment : inheritContext(segment, firstMethod, inheritedRoute);
                if (step == null) return false;
                rx.setSpecial(step);
                DirectionAmounts amounts = parseDirections(rx, eyeContext);
                ExactAmount segmentTotal = amounts.courseTotal();
                if (segmentTotal == null || !rx.isDurationSpecifiedByUser() || rx.getFrequencyCode().isEmpty()
                        || rx.getTakeMax() == 0f) {
                    return false;
                }
                courseTotal = courseTotal.plus(segmentTotal);
                // Sum decimal courses before rounding. Each step uses its own duration unit.
                totalDays = totalDays.add(courseDays(rx)).min(BigDecimal.valueOf(Integer.MAX_VALUE));
                // "prn" on any segment marks the course, as the whole-text scan did.
                coursePrn |= rx.getPrn();
                if (i == 0) {
                    firstDose = amounts;
                    firstFrequency = rx.getFrequencyCode();
                    firstMethod = rx.getMethod();
                    firstRoute = rx.getRoute();
                }
                if (i == 0 || isEyeSite(inheritedRoute) || isEyeSite(rx.getRoute())) {
                    inheritedRoute = dispensingSites(rx.getSpecial(), eyeContext) == 2 ? "each eye" : rx.getRoute();
                }
            }
        } finally {
            // The original text is what is saved and shown, whether or not the segments were read.
            rx.setSpecial(instructions);
        }
        rx.setTakeMin(firstDose.minimumDose().numerator(), firstDose.minimumDose().denominator());
        rx.setTakeMax(firstDose.maximumDose().numerator(), firstDose.maximumDose().denominator());
        rx.setFrequencyCode(firstFrequency);
        rx.setMethod(firstMethod);
        rx.setRoute(firstRoute);
        rx.setPrn(coursePrn);
        rx.setDuration(totalDays.stripTrailingZeros().toPlainString());
        rx.setDurationUnit("D");
        rx.setDurationSpecifiedByUser(true);
        rx.setQuantity(Integer.toString(courseTotal.ceilingUnits()));
        if (rx.isCustomNote()) {
            rx.setQuantity(null);
            rx.setUnitName(null);
        }
        rx.setPolicyViolations(RxInstructionPolicy.checkInstructions(instructions.trim()));
        return true;
    }

    /**
     * Reads a later taper segment with the preceding eye site or the original non-ophthalmic route.
     * A segment that names a method or a route of its own, as a route token or in words ("IV",
     * "subcut", "by mouth", "vaginally", "rectally"), is read as written: appending the first
     * segment's "po" to "20 IU IV daily" made the IV amount an oral strength. Repeating the
     * instillation method alone retains an established eye site.
     */
    private static String inheritContext(String segment, String method, String route) {
        boolean eyeSite = isEyeSite(route);
        String dosing = eyeSite ? dosingClause(segment) : segment;
        if (namesRoute(dosing)) return segment;
        if (eyeSite) {
            // A site change overrides the previous multiplier. Never silently read "one eye"
            // or a shortened "in the left" as another administration to both eyes.
            if (UNSPECIFIED_EYE.matcher(dosing).find()) return null;
            Matcher side = OMITTED_EYE_NOUN.matcher(dosing);
            if (side.find()) {
                String rest = dosing.substring(side.end()).stripLeading();
                if (!rest.isEmpty() && ",.;".indexOf(rest.charAt(0)) < 0
                        && !EXPLICIT_FREQUENCY.matcher(rest).lookingAt() && !COURSE.matcher(rest).lookingAt()
                        && !rest.startsWith("for ")) return null;
                return segment.substring(0, side.end()) + " eye" + segment.substring(side.end());
            }
        }
        boolean hasMethod = matchesAny(METHOD_PATTERNS, dosing);
        // Repeating "instill" changes neither the site nor the number of eyes in a taper.
        if (hasMethod && !(eyeSite && INSTILL_METHOD.matcher(dosing).find())) return segment;
        String text = hasMethod || method.isEmpty() ? dosing : method + " " + dosing;
        // Keep a trailing course count next to its duration and at the end of the dose.
        // Appending "each eye" after "(6 drops total)" would turn the summary into a dose.
        Matcher frequency = EXPLICIT_FREQUENCY.matcher(text.replace('(', ' ').replace(')', ' '));
        int site = eyeSite && frequency.find() ? frequency.end() : text.length();
        if (!route.isEmpty()) text = text.substring(0, site) + " " + route + text.substring(site);
        return text + segment.substring(dosing.length());
    }

    private static boolean isEyeSite(String route) {
        return "each eye".equals(route) || OD_ABBREVIATION.matcher(route).matches() || OTHER_EYE_ABBREVIATION.matcher(route).matches();
    }

    /**
     * True when the directions say how the product is given: a route token the route list parses
     * ("IM", "TOP."), a route the dose rules read from words ("IV", "subcut", "by mouth", "vaginally",
     * "to the skin"), or another written route ("rectally", "intranasally").
     */
    private static boolean namesRoute(String instructions) {
        return ROUTE_END_PATTERN.matcher(instructions).find() || ROUTE_SPACE_PATTERN.matcher(instructions).find()
                || WRITTEN_EYE.matcher(instructions).find()
                || OD_ABBREVIATION.matcher(instructions).find() || OTHER_EYE_ABBREVIATION.matcher(instructions).find() || hasNonOralWord(instructions)
                || ORAL_CONTEXT.matcher(instructions).find() || hasTopicalWording(instructions)
                || wordsOf(instructions).stream().anyMatch(OTHER_ROUTE_WORDS::contains);
    }

    private static boolean matchesAny(Pattern[] patterns, String text) {
        for (Pattern pattern : patterns) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static String findWordAmountBefore(String instructions, int frequencyStart) {
        int wordEnd = skipWhitespaceBackward(instructions, frequencyStart);
        int wordStart = wordEnd;
        while (wordStart > 0 && Character.isLetter(instructions.charAt(wordStart - 1))) {
            wordStart--;
        }
        if (wordStart == wordEnd) return "";
        if (wordStart > 0 && !Character.isWhitespace(instructions.charAt(wordStart - 1))) return "";
        String numeric = WORD_NUMBERS.get(lowerCase(instructions.substring(wordStart, wordEnd)));
        if (numeric == null || isDatedOrCompared(instructions, wordStart)) return "";
        return numeric;
    }

    /** Words that close a tapering course without a dose: "then stop", "then discontinue", "then d/c". */
    private static final Set<String> TAPER_END_MARKERS = Set.of("stop", "discontinue", "d/c", "dc");

    /** True when the segment is only an end marker such as "stop" or "discontinue.", in any case. */
    // FindSecBugs IMPROPER_UNICODE: case folding of a parsed instruction word, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case folding of a parsed instruction word, not a security or authorization decision")
    private static boolean isTaperEndMarker(String segment) {
        String word = stripTrailingCommas(dosingClause(segment)).toLowerCase(Locale.ROOT);
        int end = word.length();
        while (end > 0 && (word.charAt(end - 1) == '.' || word.charAt(end - 1) <= ' ')) {
            end--;
        }
        return TAPER_END_MARKERS.contains(word.substring(0, end));
    }

    /** Trims a taper segment and removes the comma that preceded "then" (", then 2 tabs"). */
    private static String stripTrailingCommas(String segment) {
        int start = 0;
        int end = segment.length();
        while (start < end && segment.charAt(start) <= ' ') start++;
        while (end > start && (segment.charAt(end - 1) <= ' ' || segment.charAt(end - 1) == ',')) end--;
        return segment.substring(start, end);
    }

    /** True when the quantity was typed with its own unit ("30 mL"), which the parser never recalculates. */
    // FindSecBugs IMPROPER_UNICODE: comparison with the literal "null" the page sends, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "comparison with the literal null the page sends, not a security or authorization decision")
    private static boolean hasQuantityUnit(RxPrescriptionData.Prescription rx) {
        String unitName = rx.getUnitName();
        return unitName != null && !unitName.trim().isEmpty() && !unitName.equalsIgnoreCase("null");
    }

    /**
     * The exact course total for the maximum dose over the duration, as a fraction: the caller
     * rounds it upward once ({@link ExactAmount#ceilingUnits()}), so a fractional dose such as 5/6
     * tablet for six days gives five, not six, and a tapering course can add its segments before
     * rounding. Periodic frequencies use exact day intervals.
     */
    private static ExactAmount exactDispenseTotal(ExactAmount maximumDose, String duration, String durationUnit, String frequency) {
        BigDecimal days = new BigDecimal(duration).multiply(BigDecimal.valueOf(findNDays(durationUnit)));
        return exactDispenseTotal(maximumDose, days, frequency);
    }

    private static ExactAmount exactDispenseTotal(ExactAmount maximumDose, BigDecimal days, String frequency) {
        PeriodicFrequency period = periodicFrequency(frequency);
        // Weekly and monthly schedules start with a complete administration. A seven-day
        // course at one drop per eye every fourteen days still needs both drops on day one.
        // Keep the dose itself exact through summation of all taper steps.
        BigDecimal administrations = period == null
                ? days.multiply(BigDecimal.valueOf(findNPerDay(frequency)))
                : days.multiply(BigDecimal.valueOf(period.doses()))
                        .divide(BigDecimal.valueOf(period.days()), 0, RoundingMode.CEILING);
        return new ExactAmount(maximumDose.numerator().multiply(administrations), maximumDose.denominator());
    }

    // A daily ceiling can follow a monitoring or supply note. Ignore "up to twice daily" and
    // "up to 30 days" inside such notes without dropping an explicit limit later in the step.
    private static Matcher dailyLimits(String instructions) {
        String text = NOTE_TEXT.matcher(instructions).replaceAll(note ->
                Matcher.quoteReplacement(NOTE_BOUND.matcher(note.group()).replaceAll(" ")));
        return DAILY_LIMIT.matcher(text);
    }

    // Do not turn a conflicting limit into a new dose or an order for the larger amount.
    private static boolean withinDailyLimit(String text, ExactAmount dose, String frequency) {
        Matcher limit = dailyLimits(text);
        while (limit.find()) {
            if (limit.group(1) == null) return false;
            String unit = limit.group(2);
            if (unit != null && !COUNTED_FORMS.contains(lowerCase(unit))) return false;
            ExactAmount daily = exactDispenseTotal(dose, "1", "D", frequency);
            if (daily.compareValueTo(ExactAmount.parse(convertWordToNumerical(limit.group(1)))) > 0) return false;
        }
        return true;
    }

    public static boolean isStringToNumber(String s) {//see if string contains decimal or integer
        if (s == null) {
            return false;
        }
        String trimmed = s.trim();
        NumberToken token = findDecimalAt(trimmed, 0);
        return token != null && token.start == 0 && token.end == trimmed.length();
    }

    private static NumberRange findRangeBeforeFrequency(String text, int frequencyStart) {
        return findRangeBefore(text, frequencyStart);
    }

    private static NumberToken findDecimalBeforeFrequency(String text, int frequencyStart) {
        return findDecimalBefore(text, frequencyStart);
    }

    private static NumberRange findRangeBefore(String text, int endExclusive) {
        int end = skipWhitespaceBackward(text, endExclusive);
        NumberToken max = findDecimalBefore(text, end, false);
        if (max == null || max.end != end) {
            return null;
        }

        int hyphenIndex = skipWhitespaceBackward(text, max.start) - 1;
        if (hyphenIndex < 0 || text.charAt(hyphenIndex) != '-') {
            return null;
        }

        NumberToken min = findDecimalBefore(text, hyphenIndex);
        if (min == null || min.end != hyphenIndex) {
            return null;
        }

        return new NumberRange(min.start, min.value, max.value, max.end);
    }

    private static NumberRange findRangeAt(String text, NumberToken lower) {
        if (lower == null) return null;
        Matcher separator = RANGE_SEPARATOR.matcher(text).region(lower.end, text.length());
        if (!separator.lookingAt()) return null;
        NumberToken upper = doseBound(text, separator.end());
        return upper == null ? null : new NumberRange(lower.start, lower.value, upper.value, upper.end);
    }

    /** Consume a whole bound so "1/2 to 1 1/2" cannot stop at the upper bound's whole part. */
    private static NumberToken doseBound(String text, int start) {
        String fraction = findFractionAt(text, start);
        if (fraction != null) return new NumberToken(text, start, start + fraction.length());
        Matcher token = RANGE_BOUND.matcher(text).region(start, text.length());
        if (!token.lookingAt()) return null;
        NumberToken number = new NumberToken(start, token.end(), convertWordToNumerical(token.group()), false);
        NumberToken mixed = findMixedNumberAt(text, number);
        return mixed == null ? number : mixed;
    }

    private static NumberToken findDecimalBefore(String text, int endExclusive) {
        return findDecimalBefore(text, endExclusive, true);
    }

    private static NumberToken findDecimalBefore(String text, int endExclusive, boolean requireBoundaryBefore) {
        int end = skipWhitespaceBackward(text, endExclusive);
        if (end == 0 || !isDigit(text.charAt(end - 1))) {
            return null;
        }

        int start = end;
        while (start > 0 && isDigit(text.charAt(start - 1))) {
            start--;
        }

        if (start > 0 && text.charAt(start - 1) == '.') {
            int dotIndex = start - 1;
            int tokenStart = dotIndex;
            while (tokenStart > 0 && isDigit(text.charAt(tokenStart - 1))) {
                tokenStart--;
            }
            if (requireBoundaryBefore && !hasTokenBoundaryBefore(text, tokenStart)) {
                return null;
            }
            return new NumberToken(text, tokenStart, end);
        }

        if (requireBoundaryBefore && !hasTokenBoundaryBefore(text, start)) {
            return null;
        }
        return new NumberToken(text, start, end);
    }

    private static NumberToken findDecimalAt(String text, int start) {
        if (start < 0 || start >= text.length()) {
            return null;
        }

        int index = start;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }

        if (index < text.length() && text.charAt(index) == '.') {
            int decimalPoint = index;
            index++;
            int fractionStart = index;
            while (index < text.length() && isDigit(text.charAt(index))) {
                index++;
            }
            if (index > fractionStart) {
                return new NumberToken(text, start, index);
            }
            if (decimalPoint > start) {
                return new NumberToken(text, start, decimalPoint);
            }
            return null;
        }

        if (index > start) {
            return new NumberToken(text, start, index);
        }

        return null;
    }

    /** Finds a leading fraction whose suffix is whitespace, an amount unit, or the end of the instruction. */
    private static String findFractionAt(String text, int start) {
        if (start < 0 || start >= text.length() || !isDigit(text.charAt(start))) {
            return null;
        }

        int index = start;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }

        if (index >= text.length() || text.charAt(index) != '/') {
            return null;
        }

        index++;
        int denominatorStart = index;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }
        if (index == denominatorStart) {
            return null;
        }
        if (!hasTokenBoundaryAt(text, index) && !hasAmountUnitAfter(text, index)) {
            return null;
        }

        return text.substring(start, index);
    }

    private static int skipWhitespaceBackward(String text, int endExclusive) {
        int index = Math.min(endExclusive, text.length());
        while (index > 0 && Character.isWhitespace(text.charAt(index - 1))) {
            index--;
        }
        return index;
    }

    private static int skipWhitespaceForward(String text, int start) {
        int index = Math.max(0, start);
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    private static boolean hasTokenBoundaryAt(String text, int index) {
        return index >= text.length() || Character.isWhitespace(text.charAt(index));
    }

    private static boolean hasTokenBoundaryBefore(String text, int index) {
        return index <= 0 || Character.isWhitespace(text.charAt(index - 1));
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** Recognizes supported amount-unit suffixes without applying route or method context. */
    private static boolean hasAmountUnitAfter(String instructions, int amountEnd) {
        return STRENGTH_UNIT.matcher(instructions)
                .region(skipWhitespaceForward(instructions, amountEnd), instructions.length()).lookingAt()
                || hasDoseUnitAfter(instructions, amountEnd);
    }

    /**
     * Reads what the unit after an amount says about it: a product strength, product-only
     * information, or an administered amount. Any unit followed by a concentration denominator
     * or a body-size basis ({@code /mL}, {@code /kg}) names the product only; grams and IU written
     * with {@code /dose} or {@code per dose} are administered; grams applied to the skin or a
     * mucosa, IU not given by mouth and mEq or mmol given by a written non-oral route are administered;
     * the remaining strength units are strengths. An amount with no recognized unit is
     * administered (callers check its boundary).
     */
    private static AmountKind classifyAmount(String instructions, int amountEnd, InstructionSegment segment) {
        int unitStart = skipWhitespaceForward(instructions, amountEnd);
        Matcher unit = STRENGTH_UNIT.matcher(instructions).region(unitStart, instructions.length());
        if (!unit.lookingAt()) {
            unit = DOSE_UNIT.matcher(instructions).region(unitStart, instructions.length());
            return unit.lookingAt() && hasDenominatorAfterUnit(instructions, unit.end())
                    ? AmountKind.PRODUCT_ONLY : AmountKind.ADMINISTERED;
        }
        if (hasDenominatorAfterUnit(instructions, unit.end())) {
            return AmountKind.PRODUCT_ONLY;
        }
        return classifyStrengthUnit(instructions, unit.group(), unit.end(), segment);
    }

    /**
     * Reads a strength unit that has no denominator after it: grams and IU written per dose, grams
     * applied to the skin or a mucosa, IU not taken by mouth, and mEq or mmol given by a written
     * non-oral route are administered amounts; everything else is a product strength.
     */
    private static AmountKind classifyStrengthUnit(String instructions, String unit, int unitEnd,
            InstructionSegment segment) {
        boolean grams = isGramUnit(unit);
        // Read through StrengthMeasure, every spelling counts: "20 milliequivalents" is "20 mEq" and
        // "1000 international units" is "1000 IU".
        StrengthMeasure measure = StrengthMeasure.of(unit);
        String measured = measure == null ? "" : measure.measure();
        boolean internationalUnits = "iu".equals(measured);
        boolean electrolyteUnits = "meq".equals(measured) || "mmol".equals(measured);
        // "17 g per dose" and "20 IU/dose" state an administered amount in a measurable unit. A mass
        // per dose in mg, mcg or mEq ("500 mg per dose", an inhaler's "250 mcg/dose") still does not
        // say how many dispensable units supply it, so it is read as a strength below.
        if ((grams || internationalUnits) && PER_DOSE.matcher(instructions)
                .region(skipWhitespaceForward(instructions, unitEnd), instructions.length()).lookingAt()) {
            return AmountKind.ADMINISTERED;
        }
        // Grams applied to the skin or a mucosa and non-oral IU specify administered amounts.
        if (grams) {
            return isTopical(instructions, segment) ? AmountKind.ADMINISTERED : AmountKind.STRENGTH;
        }
        if (internationalUnits) {
            return isOral(instructions, segment) ? AmountKind.STRENGTH : AmountKind.ADMINISTERED;
        }
        // Milliequivalents or millimoles infused or injected ("20 mEq IV daily", "20 mmol IV over 6 h")
        // are the amount given; by mouth, or with no route written, a potassium tablet's 20 mEq is its
        // strength, so only a written non-oral route makes them administered amounts (the IU rule
        // reads routeless IU as insulin).
        if (electrolyteUnits && hasNonOralRoute(instructions, segment)) {
            return AmountKind.ADMINISTERED;
        }
        return AmountKind.STRENGTH;
    }

    /** True when the directions name a route other than PO or SL, parsed ("IM") or as a word ("IV", "subcut"). */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of parsed instruction tokens, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of parsed instruction tokens, not a security or authorization decision")
    private static boolean hasNonOralRoute(String instructions, InstructionSegment segment) {
        boolean parsedNonOral = !segment.route.isEmpty()
                && !"PO".equalsIgnoreCase(segment.route) && !"SL".equalsIgnoreCase(segment.route);
        return parsedNonOral || hasNonOralWord(instructions);
    }

    /**
     * True when the directions give the product by mouth: the PO or SL route, or, with no non-oral
     * route written anywhere, oral wording ("by mouth", "orally"), the method "Take", or a selected
     * tablet or capsule whose strength is in IU (vitamin D). An IU amount with no route and no such
     * product ("20 IU qhs") stays an administered amount, as for insulin.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of parsed instruction tokens, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of parsed instruction tokens, not a security or authorization decision")
    private static boolean isOral(String instructions, InstructionSegment segment) {
        if ("PO".equalsIgnoreCase(segment.route) || "SL".equalsIgnoreCase(segment.route)) {
            return true;
        }
        if (!segment.route.isEmpty() || hasNonOralWord(instructions)) {
            return false;
        }
        return ORAL_CONTEXT.matcher(instructions).find() || "Take".equalsIgnoreCase(segment.method)
                || segment.solidProductInInternationalUnits;
    }

    /**
     * True when the selected product is a tablet or capsule with one strength in international units,
     * such as vitamin D {@code "1000.0unit"} TABLET: a product counted out and taken by mouth. Insulin
     * and heparin are solutions with a strength per mL, so they never qualify.
     */
    private static boolean isSolidProductInInternationalUnits(RxPrescriptionData.Prescription rx) {
        String dosage = rx.getDosage();
        String form = rx.getDrugForm();
        if (dosage == null || form == null || dosage.indexOf('/') >= 0
                || !TABLET_OR_CAPSULE_FORM.matcher(form).find() || LIQUID_FORM.matcher(form).find()) {
            return false;
        }
        ProductStrength product = ProductStrength.single(dosage);
        return product != null && "iu".equals(product.measure().measure());
    }

    /** True when a route word the route list does not parse gives the product other than by mouth ("IV", "subcut"). */
    private static boolean hasNonOralWord(String instructions) {
        for (String word : wordsOf(instructions)) {
            if (NON_ORAL_WORDS.contains(word) || NON_ORAL_WORD_STARTS.stream().anyMatch(word::startsWith)) {
                return true;
            }
        }
        return false;
    }

    /** True when the directions apply the product to the skin or a mucosa rather than giving it by mouth. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of parsed instruction tokens, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of parsed instruction tokens, not a security or authorization decision")
    private static boolean isTopical(String instructions, InstructionSegment segment) {
        return "TOP.".equalsIgnoreCase(segment.route) || METHOD_APPLY.equalsIgnoreCase(segment.method)
                || METHOD_RUB_WELL_IN.equalsIgnoreCase(segment.method) || hasTopicalWording(instructions)
                || segment.topicalProduct;
    }

    /**
     * True when the selected product is a cream, ointment, gel, lotion, paste or foam, which is applied
     * by the gram ("2-4 g qid" of diclofenac gel is grams of gel, not tubes).
     */
    private static boolean isTopicalProduct(RxPrescriptionData.Prescription rx) {
        String form = rx.getDrugForm();
        return form != null && TOPICAL_FORM.matcher(form).find() && !TABLET_OR_CAPSULE_FORM.matcher(form).find();
    }

    /**
     * True when the instruction names an application on the skin or a mucosa: a topical word ("TOP",
     * "topically", "PV"), "affected area" or similar, or "to" (or "to the") and a body site.
     */
    private static boolean hasTopicalWording(String instructions) {
        List<String> words = wordsOf(instructions);
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            String next = i + 1 < words.size() ? words.get(i + 1) : "";
            String afterNext = i + 2 < words.size() ? words.get(i + 2) : "";
            if (TOPICAL_WORDS.contains(word) || ("affected".equals(word) && AFFECTED_SITES.contains(next))
                    || ("to".equals(word) && (APPLICATION_SITES.contains(next)
                            || ("the".equals(next) && APPLICATION_SITES.contains(afterNext))))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Records a strength or product-only lead on the segment, with the amount as typed, its unit and
     * where it ends in the original instructions.
     *
     * @return true when the amount describes the product rather than an administered dose
     */
    private static boolean describesProduct(InstructionSegment segment, String instructions, int amountEnd,
            String minimum, String maximum) {
        AmountKind kind = classifyAmount(instructions, amountEnd, segment);
        if (kind == AmountKind.ADMINISTERED) {
            return false;
        }
        segment.productAmount = kind;
        segment.productMin = minimum;
        segment.productMax = maximum;
        Matcher unit = STRENGTH_UNIT.matcher(instructions)
                .region(skipWhitespaceForward(instructions, amountEnd), instructions.length());
        segment.productUnit = unit.lookingAt() ? unit.group() : null;
        segment.productEnd = amountEnd - segment.textOffset;
        return true;
    }

    /**
     * True when a prescription with no product strength carries an explicit administered dose unit
     * of grams ({@code unit} "gm", as the legacy dose editor stores it) and the instructions type a
     * gram amount ("Take 17 g PO daily"). The typed amount is then the administered dose in that
     * unit, so the structured dose and the unit the clinical export reads agree (17 gm, not 1 gm).
     */
    private static boolean keepsTypedGramAmount(InstructionSegment segment, RxPrescriptionData.Prescription rx) {
        return isGramUnit(rx.getUnit()) && isGramUnit(segment.productUnit)
                && (rx.getDosage() == null || rx.getDosage().isBlank());
    }

    /** True when the unit, typed or stored, is grams in any spelling: "g", "gm", "gms", "gram" or "grams". */
    // FindSecBugs IMPROPER_UNICODE: case folding of a parsed or stored unit abbreviation, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case folding of a parsed or stored unit abbreviation, not a security or authorization decision")
    private static boolean isGramUnit(String unit) {
        return unit != null && GRAM_WORDS.contains(unit.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Turns a leading strength into dispensable units per administration. When the selected product
     * has one known strength in a comparable unit, the stated strength is divided by it (1000 mg of a
     * 500 mg tablet is two tablets) and accepted only as a whole number of units, or for tablets that
     * may be split a whole number of halves or quarters, up to {@link #MAX_UNITS_PER_DOSE}. A
     * modified-release, enteric-coated or similar tablet is never split. Any other result, or a
     * liquid or rate product whose volume per dose is not written, leaves the dose unset so the
     * prescriber's quantity is kept. Without a comparable product strength (a custom drug, a
     * combination product in either staged format, IU against a mass strength) one unit per
     * administration is assumed, as
     * issue #3876 asks, and a strength range keeps its proportions from that unit.
     *
     * @return the minimum and maximum units per administration; {@code "0"} when none can be established
     */
    private static String[] unitsPerDose(InstructionSegment segment, RxPrescriptionData.Prescription rx) {
        ExactAmount statedMin = ExactAmount.parse(segment.productMin);
        ExactAmount statedMax = ExactAmount.parse(segment.productMax);
        if (statedMax.compareValueTo(statedMin) < 0) {
            ExactAmount lower = statedMax;
            statedMax = statedMin;
            statedMin = lower;
        }
        StrengthMeasure statedUnit = segment.productUnit == null ? null : StrengthMeasure.of(segment.productUnit);
        if (statedMin.isZero() || statedMax.isZero() || statedUnit == null) {
            return new String[] {"0", "0"};
        }
        if (isLiquidOrRate(rx) || NUMERIC_COMMA.matcher(StringUtils.defaultString(rx.getDosage())).find()) {
            return new String[] {"0", "0"};
        }
        ProductStrength product = ProductStrength.single(rx.getDosage());
        if (product == null || !product.measure().measure().equals(statedUnit.measure()) || product.amount().signum() <= 0) {
            return unitsWithoutProductStrength(statedMin, statedMax);
        }
        int stepsPerUnit = stepsPerUnit(rx.getDrugForm());
        BigDecimal productSize = product.amount().multiply(product.measure().size());
        String minimum = unitsOf(statedMin.numerator().multiply(statedUnit.size()),
                statedMin.denominator().multiply(productSize), stepsPerUnit);
        String maximum = unitsOf(statedMax.numerator().multiply(statedUnit.size()),
                statedMax.denominator().multiply(productSize), stepsPerUnit);
        return minimum == null || maximum == null ? new String[] {"0", "0"} : new String[] {minimum, maximum};
    }

    /**
     * True for a liquid or a rate ("250.0mg/5.0ml", "25.0mcg/hr", "50.0mg/1.0g"), whose strength says
     * nothing about the volume given. The legacy drug-choice page joins a combination product's
     * components with a spaced slash ("5.0 mg / 325.0 mg"), which is a separator, not a denominator,
     * so both pages read a combination product the same way; a liquid combination is still a liquid
     * by its form. A metered product's strength ("50.0mcg/act", "50.0 MCG/SPRAY") is per actuation,
     * so it divides a typed strength into actuations as a tablet's strength divides it into tablets.
     */
    private static boolean isLiquidOrRate(RxPrescriptionData.Prescription rx) {
        String dosage = rx.getDosage();
        String form = rx.getDrugForm();
        return (dosage != null && (VOLUME_OR_RATE.matcher(dosage).find() || hasConcentrationSlash(dosage)))
                || (form != null && LIQUID_FORM.matcher(form).find());
    }

    /**
     * True when the dosage text has a slash that is neither the legacy page's component separator (a
     * slash with a space on both sides) nor followed by a metered unit ({@code /act}, {@code /spray},
     * {@code /dose}).
     */
    private static boolean hasConcentrationSlash(String dosage) {
        for (int slash = dosage.indexOf('/'); slash >= 0; slash = dosage.indexOf('/', slash + 1)) {
            boolean separator = slash > 0 && slash + 1 < dosage.length()
                    && dosage.charAt(slash - 1) == ' ' && dosage.charAt(slash + 1) == ' ';
            if (!separator && !METERED_UNITS.contains(denominatorWords(dosage, slash + 1))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The lower-cased word after a slash in a dosage text, with the word after it when the two name a
     * unit together ({@code metered dose}); empty when a number follows the slash, as in {@code /5.0ml}.
     */
    private static String denominatorWords(String dosage, int start) {
        int wordStart = skipWhitespaceForward(dosage, start);
        int wordEnd = letterRunEnd(dosage, wordStart);
        String word = lowerCase(dosage.substring(wordStart, wordEnd));
        int nextStart = skipWhitespaceForward(dosage, wordEnd);
        int nextEnd = letterRunEnd(dosage, nextStart);
        String twoWords = word + " " + lowerCase(dosage.substring(nextStart, nextEnd));
        return METERED_UNITS.contains(twoWords) ? twoWords : word;
    }

    /** The index just past the run of letters that starts at {@code start}; {@code start} itself when none does. */
    private static int letterRunEnd(String text, int start) {
        int end = start;
        while (end < text.length() && Character.isLetter(text.charAt(end))) {
            end++;
        }
        return end;
    }

    /**
     * Without a comparable product strength, one unit per administration; a range keeps its
     * proportions from its lower bound (500-1000 mg is one to two units).
     */
    private static String[] unitsWithoutProductStrength(ExactAmount statedMin, ExactAmount statedMax) {
        String upper = unitsOf(statedMax.numerator().multiply(statedMin.denominator()),
                statedMax.denominator().multiply(statedMin.numerator()), 2);
        return upper == null ? new String[] {"0", "0"} : new String[] {"1", upper};
    }

    /** Halves and quarters only for a tablet that may be split; any other form must come out whole. */
    private static int stepsPerUnit(String drugForm) {
        String form = drugForm == null ? "" : drugForm;
        return TABLET_FORM.matcher(form).find() && !UNSPLITTABLE_TABLET.matcher(form).find() ? 4 : 1;
    }

    /**
     * Divides two exact amounts into a count of units that must come out as a whole number of
     * {@code 1/stepsPerUnit} parts and lie between one part and {@link #MAX_UNITS_PER_DOSE}.
     *
     * @return the count as plain decimal text, or null when it is not such a count
     */
    private static String unitsOf(BigDecimal numerator, BigDecimal denominator, int stepsPerUnit) {
        BigDecimal steps = numerator.multiply(BigDecimal.valueOf(stepsPerUnit));
        if (denominator.signum() <= 0 || numerator.signum() <= 0 || steps.remainder(denominator).signum() != 0) {
            return null;
        }
        BigDecimal units = steps.divide(denominator, 0, RoundingMode.UNNECESSARY)
                .divide(BigDecimal.valueOf(stepsPerUnit), 2, RoundingMode.UNNECESSARY);
        return units.compareTo(MAX_UNITS_PER_DOSE) > 0 ? null : units.stripTrailingZeros().toPlainString();
    }

    /**
     * Finds the one explicit administered amount written between the leading product amount and the
     * frequency: a count with its dosage form ({@code (2 tabs)}), a bare count before the route
     * ({@code 500mg 2 po}), a volume or a unit count. A concentration denominator, a vehicle, a
     * ceiling or a dispensing amount is not a dose, and two or more amounts are ambiguous, so none
     * is read.
     *
     * @return the amount, or null when there is not exactly one
     */
    private static UnitAmount findExplicitAmountAfterProduct(String instructions, int from, int frequencyStart) {
        if (from < 0 || from >= frequencyStart) {
            return null;
        }
        Matcher amount = AMOUNT_TOKEN.matcher(instructions).region(from, frequencyStart).useTransparentBounds(true);
        UnitAmount found = null;
        int readTo = from;
        while (amount.find()) {
            // A number inside an amount already read, such as the fraction of "1 1/2" or the "2" of
            // "1 - 2", is part of that amount, not a second one.
            if (amount.start() < readTo) {
                continue;
            }
            NumberToken first = new NumberToken(instructions, amount.start(), amount.end());
            ScannedAmount scanned = scanAmount(instructions, first, frequencyStart);
            readTo = scanned.end();
            boolean dose = isWrittenAsDose(instructions, first, readTo, frequencyStart);
            // A chain such as "1 - 2 - 3 tabs", or a second dose ("1 tab or 2 tabs"), is ambiguous.
            if (scanned.chained() || (dose && found != null)) {
                return null;
            }
            if (dose) {
                found = scanned.amount();
            }
        }
        return found;
    }

    /**
     * An amount read where an amount token starts, the index where its text ends, and whether a
     * further hyphen continues its range ("1 - 2 - 3").
     */
    private record ScannedAmount(UnitAmount amount, int end, boolean chained) {
    }

    /**
     * Reads the amount whose first number is {@code first}: a number, a fraction or a mixed number
     * ({@code 1 1/2}, kept as {@code 3/2}, as on the leading-dose path), optionally followed by the
     * upper bound of a range ({@code 1-2}, {@code 1 - 2}, {@code 1-1 1/2}). Nothing past
     * {@code limit} is read.
     */
    private static ScannedAmount scanAmount(String instructions, NumberToken first, int limit) {
        NumberToken lower = first;
        if (lower.value.indexOf('/') < 0) {
            NumberToken mixed = findMixedNumberAt(instructions, lower);
            if (mixed != null && mixed.end <= limit) {
                lower = mixed;
            }
        }
        NumberToken upper = rangeUpperBound(instructions, lower.end, limit);
        if (upper == null) {
            return new ScannedAmount(new UnitAmount(lower.value, lower.value, false), lower.end, false);
        }
        int next = skipWhitespaceForward(instructions, upper.end);
        boolean chained = next < limit && instructions.charAt(next) == '-';
        return new ScannedAmount(new UnitAmount(lower.value, upper.value, true), upper.end, chained);
    }

    /**
     * True when the amount that starts with the number {@code first} and ends at {@code end} is
     * written as an administered dose: a counted dosage form, volume, unit count or the oral route
     * follows it, and it is not a concentration denominator, a vehicle, a ceiling or an amount to
     * dispense. A date ({@code starting 3/15 PO}, {@code starting 3-15 PO}, {@code on 1/4 po}) or a
     * comparison ({@code > 90/140 PO}, {@code > 140 PO}) introduces no dose, whatever follows it, and
     * a bare fraction counts only when it can stand as a dose ({@code 1/2 po}), so a schedule
     * ({@code x 3/7}) is not one either.
     */
    private static boolean isWrittenAsDose(String instructions, NumberToken first, int end, int frequencyStart) {
        if (isDatedOrCompared(instructions, first.start)
                || (first.value.indexOf('/') >= 0 && !isPlainDoseFraction(instructions, first))) {
            return false;
        }
        return namesExplicitAmount(instructions, end, frequencyStart)
                && !followsConcentrationSeparator(instructions, first.start) && !isLabelledNotADose(instructions, first.start);
    }

    /**
     * Finds the upper bound of a range ("1-2 tabs", "1 - 2 tabs", "1-1 1/2 tabs") whose lower bound
     * ends at {@code amountEnd}: a number or a mixed number after a hyphen, ending no later than
     * {@code limit}. A fraction after the hyphen ("1-1/2", "1 - 1/2") is not read as a bound, since it
     * may be a hyphenated mixed number.
     *
     * @return the upper bound, or null when no range is written there
     */
    private static NumberToken rangeUpperBound(String instructions, int amountEnd, int limit) {
        int hyphen = skipWhitespaceForward(instructions, amountEnd);
        if (hyphen >= limit || instructions.charAt(hyphen) != '-') {
            return null;
        }
        NumberToken upper = findDecimalAt(instructions, skipWhitespaceForward(instructions, hyphen + 1));
        if (upper == null || upper.end > limit || instructions.startsWith("/", upper.end)) {
            return null;
        }
        NumberToken mixed = findMixedNumberAt(instructions, upper);
        return mixed != null && mixed.end <= limit ? mixed : upper;
    }

    /**
     * True when what follows an amount makes it an explicit administered amount: a counted dosage form
     * ({@code 2 tabs}), a volume or unit count ({@code 5 mL}), the oral route after a space
     * ({@code 2 po}, {@code 2 by mouth}) or a count of product units ({@code 2 x 500 mg tabs}).
     */
    private static boolean namesExplicitAmount(String text, int amountEnd, int limit) {
        int wordStart = skipWhitespaceForward(text, amountEnd);
        // "2 x 500 mg tabs" and "2x500mg tabs": the "x" may run straight into the strength.
        if (wordStart < limit && (text.charAt(wordStart) == 'x' || text.charAt(wordStart) == 'X')
                && countsProductUnits(text, wordStart + 1, limit)) {
            return true;
        }
        String word = wordAt(text, wordStart, limit);
        if (word == null) {
            return false;
        }
        if (isCountedForm(word) || MEASURED_DOSE_UNITS.contains(lowerCase(word))) {
            return true;
        }
        return wordStart > amountEnd && ("po".equals(lowerCase(word)) || "sl".equals(lowerCase(word))
                || ("by".equals(lowerCase(word)) && "mouth".equals(lowerCase(wordAt(text,
                        skipWhitespaceForward(text, wordStart + word.length()), text.length())))));
    }

    /** True for "500 mg tabs" after the "x" of {@code 2 x 500 mg tabs}: a strength, then a counted dosage form. */
    private static boolean countsProductUnits(String text, int start, int limit) {
        NumberToken strength = findDecimalAt(text, skipWhitespaceForward(text, start));
        if (strength == null) {
            return false;
        }
        int unitStart = skipWhitespaceForward(text, strength.end);
        String unit = wordAt(text, unitStart, limit);
        if (unit == null || StrengthMeasure.of(unit) == null) {
            return false;
        }
        int afterUnit = skipWhitespaceForward(text, unitStart + unit.length());
        String form = wordAt(text, afterUnit, limit);
        if (form != null) {
            return isCountedForm(form);
        }
        // "(2 x 500 mg)" and "2 x 500 mg, ...": the product count stands without its form word.
        return afterUnit >= limit || text.charAt(afterUnit) == ')' || text.charAt(afterUnit) == ',';
    }

    /**
     * Returns the run of letters starting at {@code start} (ending before {@code limit}) when it is a
     * whole word, followed by neither a letter nor a digit; otherwise null.
     */
    private static String wordAt(String text, int start, int limit) {
        int end = start;
        int stop = Math.min(limit, text.length());
        while (end < stop && Character.isLetter(text.charAt(end))) {
            end++;
        }
        if (end == start || (end < text.length() && Character.isLetterOrDigit(text.charAt(end)))) {
            return null;
        }
        return text.substring(start, end);
    }

    /** True for a dosage-form word that is counted out one by one ("tabs", "capsule", "puffs"). */
    static boolean isCountedForm(String word) {
        return COUNTED_FORMS.contains(lowerCase(word));
    }

    /** Lower-cases an instruction word for comparison with the word lists; null stays null. */
    // FindSecBugs IMPROPER_UNICODE: case folding of parsed instruction words for list lookups, not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case folding of parsed instruction words for list lookups, not a security or authorization decision")
    private static String lowerCase(String word) {
        return word == null ? null : word.toLowerCase(Locale.ROOT);
    }

    /** The words of an instruction, lower-cased, as {@code \\b} delimits them. */
    private static List<String> wordsOf(String instructions) {
        List<String> words = new ArrayList<>();
        Matcher word = WORD.matcher(instructions);
        while (word.find()) {
            words.add(lowerCase(word.group()));
        }
        return words;
    }

    /**
     * True when the words just before an amount make it a vehicle or diluent ({@code in 100 mL}), a
     * ceiling ({@code max 8 tabs}, {@code up to 4}) or an amount to dispense ({@code #30},
     * {@code dispense 30}). Punctuation between the words and the amount is ignored.
     */
    private static boolean isLabelledNotADose(String instructions, int amountStart) {
        int start = amountStart;
        while (true) {
            int end = start;
            boolean afterHyphen = false;
            while (end > 0 && !isWordCharacter(instructions.charAt(end - 1))) {
                char c = instructions.charAt(end - 1);
                if (c == '#') {
                    return true;
                }
                afterHyphen |= c == '-';
                end--;
            }
            // The upper bound of a range written with spaces ("in 125 - 250 mL") carries the label
            // written before its lower bound. The walk back to that lower bound is a loop rather than a
            // recursion, so a long chain of hyphenated numbers cannot exhaust the stack.
            int lowerStart = afterHyphen ? numberStartBefore(instructions, end) : -1;
            if (lowerStart < 0) {
                return endsWithNotADoseLabel(wordsOf(instructions.substring(Math.max(0, end - 40), end)));
            }
            start = lowerStart;
        }
    }

    /**
     * Finds where a number that ends at {@code end} starts, such as the lower bound "125" of
     * "125 - 250".
     *
     * @return the start of the number, or -1 when no whole number ends there
     */
    private static int numberStartBefore(String instructions, int end) {
        int start = end;
        while (start > 0 && (isDigit(instructions.charAt(start - 1)) || instructions.charAt(start - 1) == '.')) {
            start--;
        }
        boolean wholeNumber = start < end && (start == 0 || !isWordCharacter(instructions.charAt(start - 1)));
        return wholeNumber ? start : -1;
    }

    /** True when the last word, or the last two or three words, mark what follows as not a dose ("in", "max", "up to"). */
    private static boolean endsWithNotADoseLabel(List<String> previous) {
        int count = previous.size();
        if (count == 0) {
            return false;
        }
        if (NOT_A_DOSE_WORDS.contains(previous.get(count - 1))) {
            return true;
        }
        for (int length = 2; length <= Math.min(3, count); length++) {
            if (NOT_A_DOSE_PHRASES.contains(String.join(" ", previous.subList(count - length, count)))) {
                return true;
            }
        }
        return false;
    }

    /** True for the characters {@code \\w} matches: ASCII letters, digits and underscore. */
    private static boolean isWordCharacter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || isDigit(c) || c == '_';
    }

    /**
     * True when a fraction found just before the frequency can stand alone as a dose: a proper
     * fraction with a denominator of at most eight that is not written as a schedule ({@code x 3/7},
     * {@code for 2/52}), a date ({@code starting 3/15}, {@code on 1/4}) or a comparison
     * ({@code > 90/140}).
     */
    private static boolean isPlainDoseFraction(String instructions, NumberToken fraction) {
        ExactAmount amount = ExactAmount.parse(fraction.value);
        if (amount.isZero() || amount.numerator().compareTo(amount.denominator()) >= 0
                || amount.denominator().compareTo(LARGEST_DOSE_FRACTION_DENOMINATOR) > 0
                || isDatedOrCompared(instructions, fraction.start)) {
            return false;
        }
        String previousWord = lowerCase(wordBefore(instructions, fraction.start));
        return !("x".equals(previousWord) || "for".equals(previousWord));
    }

    /**
     * True when a date word ({@code starting 3-15}, {@code on 1/4}, {@code until 11/12}), a
     * comparison operator ({@code > 140}, {@code >= 140}, {@code < 90/60}) or a threshold word
     * ({@code greater than 140}, {@code over 140}, {@code below 60}) introduces the amount that starts
     * at {@code start}: the amount is a date or a threshold, not a dose, whatever follows it. A lone
     * {@code =} is not a comparison ({@code 1000 mg = 2 tabs}).
     */
    private static boolean isDatedOrCompared(String instructions, int start) {
        int operatorEnd = skipWhitespaceBackward(instructions, start);
        if (operatorEnd > 0 && instructions.charAt(operatorEnd - 1) == '=') {
            operatorEnd--;
        }
        if (operatorEnd > 0 && COMPARISON_CHARACTERS.indexOf(instructions.charAt(operatorEnd - 1)) >= 0) {
            return true;
        }
        String word = lowerCase(wordBefore(instructions, start));
        return DATE_WORDS.contains(word) || THRESHOLD_WORDS.contains(word);
    }

    /**
     * Finds an administered amount written with its unit directly before the frequency,
     * such as {@code 10 mL}, {@code 5-10mL}, {@code 1/2 mL} or {@code 2 tablets} in
     * {@code ... PO 10 mL TID}. The unit must be one an administered amount can carry (a
     * dose unit or a dosage-form count word), and the amount must not read as a strength or
     * concentration in this instruction's route and method context, nor follow a vehicle, ceiling
     * or dispensing label ({@code in 100 mL}, {@code max 8 tabs}).
     *
     * @return the amount, or null when nothing before the frequency qualifies
     */
    private static UnitAmount findAmountWithUnitBeforeFrequency(String instructions, int frequencyStart, InstructionSegment segment) {
        int unitEnd = skipWhitespaceBackward(instructions, frequencyStart);
        int unitStart = unitEnd;
        while (unitStart > 0 && Character.isLetter(instructions.charAt(unitStart - 1))) {
            unitStart--;
        }
        if (unitStart == unitEnd || !(DOSE_UNIT.matcher(instructions).region(unitStart, unitEnd).matches()
                || isCountedForm(instructions.substring(unitStart, unitEnd)))) {
            return null;
        }
        NumberRange range = findRangeBefore(instructions, unitStart);
        if (range != null) {
            return !followsConcentrationSeparator(instructions, range.start)
                    && !isLabelledNotADose(instructions, range.start)
                    && classifyAmount(instructions, range.end, segment) == AmountKind.ADMINISTERED
                    ? new UnitAmount(range.min, range.max, true) : null;
        }
        NumberToken amount = findDecimalBefore(instructions, unitStart);
        if (amount == null) {
            amount = findFractionBefore(instructions, unitStart);
        }
        if (amount == null || followsConcentrationSeparator(instructions, amount.start)
                || isLabelledNotADose(instructions, amount.start)
                || classifyAmount(instructions, amount.end, segment) != AmountKind.ADMINISTERED) {
            return null;
        }
        return new UnitAmount(amount.value, amount.value, false);
    }

    /**
     * True when "/" or the word "per" directly precedes the amount: it is then the denominator
     * of a concentration such as {@code 250 mg per 5 mL}, not an administered amount.
     */
    private static boolean followsConcentrationSeparator(String text, int amountStart) {
        int end = skipWhitespaceBackward(text, amountStart);
        if (end > 0 && text.charAt(end - 1) == '/') {
            return true;
        }
        return end >= 3 && text.regionMatches(true, end - 3, "per", 0, 3)
                && (end == 3 || !Character.isLetterOrDigit(text.charAt(end - 4)));
    }

    /**
     * Finds a fraction such as {@code 1/2} ending (after optional whitespace) at the given index. A
     * whole number written before it belongs to the same amount: {@code 1 1/2} is returned as the one
     * fraction {@code 3/2}, marked as a mixed number. When the number before the fraction ends some
     * other token ({@code 1-1 1/2}), the fraction is not read on its own, because that would
     * understate the amount.
     */
    private static NumberToken findFractionBefore(String text, int endExclusive) {
        int end = skipWhitespaceBackward(text, endExclusive);
        int denominatorStart = end;
        while (denominatorStart > 0 && isDigit(text.charAt(denominatorStart - 1))) {
            denominatorStart--;
        }
        if (denominatorStart == end || denominatorStart == 0 || text.charAt(denominatorStart - 1) != '/') {
            return null;
        }
        int numeratorEnd = denominatorStart - 1;
        int start = numeratorEnd;
        while (start > 0 && isDigit(text.charAt(start - 1))) {
            start--;
        }
        if (start == numeratorEnd || !hasTokenBoundaryBefore(text, start)) {
            return null;
        }
        int wholeEnd = skipWhitespaceBackward(text, start);
        int wholeStart = wholeEnd;
        while (wholeStart > 0 && isDigit(text.charAt(wholeStart - 1))) {
            wholeStart--;
        }
        if (wholeStart == wholeEnd) {
            return new NumberToken(text, start, end);
        }
        if (!hasTokenBoundaryBefore(text, wholeStart)) {
            return null;
        }
        BigInteger denominator = new BigInteger(text.substring(denominatorStart, end));
        BigInteger numerator = new BigInteger(text.substring(wholeStart, wholeEnd)).multiply(denominator)
                .add(new BigInteger(text.substring(start, numeratorEnd)));
        return new NumberToken(wholeStart, end, numerator + "/" + denominator, true);
    }

    /**
     * Recognizes a denominator after a unit that leaves no fixed administered amount: a concentration
     * with a supported denominator unit and optional amount ({@code 250 mg/5 mL}, {@code IU/mL},
     * {@code g/g}), or a dose per body size ({@code 10 mg/kg}, {@code 100 mg/m2}).
     */
    private static boolean hasDenominatorAfterUnit(String instructions, int unitEnd) {
        Matcher separator = CONCENTRATION_SEPARATOR.matcher(instructions)
                .region(skipWhitespaceForward(instructions, unitEnd), instructions.length());
        if (!separator.lookingAt()) {
            return false;
        }
        int denominatorStart = separator.end();
        if (BODY_SIZE_BASIS.matcher(instructions).region(denominatorStart, instructions.length()).lookingAt()) {
            return true;
        }
        NumberToken denominatorAmount = findDecimalAt(instructions, denominatorStart);
        if (denominatorAmount != null) {
            denominatorStart = denominatorAmount.end;
        }
        // A recognized denominator unit distinguishes product concentrations
        // such as IU/mL and g/g from administered amounts such as IU per dose.
        return hasAmountUnitAfter(instructions, denominatorStart);
    }

    /** Recognizes unit suffixes permitted on administered doses when strength detection does not apply. */
    private static boolean hasDoseUnitAfter(String instructions, int amountEnd) {
        // Volumes, topical grams and injected/explicit unit counts are administered amounts,
        // including attached forms such as 5mL. Strength detection takes precedence.
        return DOSE_UNIT.matcher(instructions)
                .region(skipWhitespaceForward(instructions, amountEnd), instructions.length()).lookingAt();
    }


    /**
     * Extracts the method and the amount it opens, retaining route context for ambiguous units.
     *
     * @param frequencyStart where the parsed frequency starts, or -1 when none was found; a method
     *        word after it opens the dose only when nothing before it could be a dose
     * @param frequencyEnd end of the matched schedule, or -1 when absent
     */
    private static InstructionSegment scanInstruction(String instructions, Pattern[] methods, String route,
            RxPrescriptionData.Prescription rx, int frequencyStart, int frequencyEnd) {
        InstructionSegment segment = new InstructionSegment();
        segment.route = route;
        segment.frequencyStart = frequencyStart;
        segment.frequencyEnd = frequencyEnd;
        // What the selected product is decides how an IU or gram amount with no route is read.
        segment.solidProductInInternationalUnits = isSolidProductInInternationalUnits(rx);
        segment.topicalProduct = isTopicalProduct(rx);

        for (Pattern methodPattern : methods) {
            Matcher m = methodPattern.matcher(instructions);
            if (m.find() && opensDose(instructions, m.start(), segment)) {
                segment.method = instructions.substring(m.start(), m.end()).trim();
                scanForFrequencyAndUpdateInstructionSegment(segment, instructions, m.end());
                break;
            }
        }

        if (segment.method == null) {
            scanForFrequencyAndUpdateInstructionSegment(segment, instructions, 0);
        }

        return segment;
    }

    /**
     * True when the method word at {@code methodStart} opens the dose: it comes before the
     * frequency ("Amoxicillin 250 mg/5 mL: take 7.5 mL po tid"), no frequency was found, or nothing
     * before it could be a dose ("Twice daily take 1 tab"; in "3 times daily take 1 tab" the count
     * belongs to the frequency). After the frequency and a written dose it is advice ("1 tab po bid
     * x 7 days, take with food"), and the dose is read from the start.
     */
    private static boolean opensDose(String instructions, int methodStart, InstructionSegment segment) {
        int frequencyStart = segment.frequencyStart;
        if (frequencyStart < 0 || methodStart < frequencyStart) {
            return true;
        }
        int afterFrequencyCount = Math.clamp(segment.frequencyEnd, frequencyStart, methodStart);
        Matcher number = DOSE_NUMBER.matcher(instructions);
        return !number.region(0, frequencyStart).find() && !number.region(afterFrequencyCount, methodStart).find();
    }

    private static void scanForFrequencyAndUpdateInstructionSegment(InstructionSegment segment, String instructions, int methodEnd) {
        int amountStart = skipWhitespaceForward(instructions, methodEnd);
        Matcher total = LEADING_DROP_TOTAL.matcher(instructions).region(amountStart, instructions.length());
        if (total.lookingAt()) {
            // "Instill a total of two drops" states the administered amount immediately after the method.
            amountStart = total.end();
        }
        // "Take 3 times daily", "3 times daily x 7 days": the number is the count of the frequency,
        // and no dose is written here.
        if (segment.inFrequency(amountStart - segment.textOffset)
                || FREQUENCY_RANGE.matcher(instructions).region(amountStart, instructions.length()).lookingAt()) {
            return;
        }
        // "Take 30 min before meals 1 tab", "Take 2 1/2 hours before meals 1 tab": an amount
        // followed by a unit of time measures a time, not a dose. The dose is then the one explicit
        // amount written after the time and before the frequency, when there is exactly one.
        NumberToken lower = doseBound(instructions, amountStart);
        NumberRange range = findRangeAt(instructions, lower);
        int timeEnd = timeAmountEnd(instructions, lower, range);
        if (timeEnd >= 0) {
            readDoseAfterTime(segment, instructions, timeEnd);
            return;
        }
        if (range != null) {
            setRangeAfterMethod(segment, instructions, range);
            return;
        }
        if (setDecimalAfterMethod(segment, instructions, amountStart)) {
            return;
        }
        if (setFractionAfterMethod(segment, instructions, amountStart)) {
            return;
        }

        segment.amountMethod = findWordAmountAt(instructions, amountStart);
    }

    /** Records a leading dose range, or the strength or concentration its suffix makes it. */
    private static void setRangeAfterMethod(InstructionSegment segment, String instructions, NumberRange range) {
        if (describesProduct(segment, instructions, range.end, range.min, range.max)) return;
        // An incomplete upper bound must not fall back to the lower bound as a single dose.
        if (hasTokenBoundaryAt(instructions, range.end) || hasAmountUnitAfter(instructions, range.end)) {
            segment.takeMin = range.min;
            segment.takeMax = range.max;
        }
    }

    /** Records a leading decimal dose, or the strength or concentration its suffix makes it. */
    private static boolean setDecimalAfterMethod(InstructionSegment segment, String instructions, int amountStart) {
        NumberToken methodAmount = findDecimalAt(instructions, amountStart);
        if (methodAmount == null) {
            return false;
        }
        if (describesProduct(segment, instructions, methodAmount.end, methodAmount.value, methodAmount.value)) {
            return true;
        }
        // "Take 1 1/2 tabs": a whole number and a proper fraction are one amount, kept exact as 3/2.
        NumberToken mixed = findMixedNumberAt(instructions, methodAmount);
        if (mixed != null) {
            if (!describesProduct(segment, instructions, mixed.end, mixed.value, mixed.value)) {
                segment.amountMethod = mixed.value;
            }
            return true;
        }
        if (!hasTokenBoundaryAt(instructions, methodAmount.end) && !hasAmountUnitAfter(instructions, methodAmount.end)) {
            return false;
        }

        p("if 1");
        p("str1 ", instructions.substring(amountStart, methodAmount.end));
        p("found1");
        segment.amountMethod = methodAmount.value;
        //      p("amountMethod", amountMethod);
        return true;
    }

    /**
     * Reads a whole number followed by a proper fraction as one mixed number ({@code 1 1/2} is
     * {@code 3/2}). The fraction must end at a token boundary or an amount unit, as a leading
     * fraction must.
     *
     * @return the mixed number as an improper fraction ending where the fraction ends, or null
     */
    private static NumberToken findMixedNumberAt(String instructions, NumberToken whole) {
        int fractionStart = skipWhitespaceForward(instructions, whole.end);
        if (fractionStart == whole.end || whole.value.indexOf('.') >= 0) {
            return null;
        }
        // "2 and 1/2 tablets" states the same amount as "2 1/2 tablets".
        Matcher join = MIXED_JOIN.matcher(instructions).region(fractionStart, instructions.length());
        if (join.lookingAt()) fractionStart = join.end();
        String fraction = findFractionAt(instructions, fractionStart);
        if (fraction == null) {
            return null;
        }
        int separator = fraction.indexOf('/');
        BigInteger numerator = new BigInteger(fraction.substring(0, separator));
        BigInteger denominator = new BigInteger(fraction.substring(separator + 1));
        if (numerator.signum() <= 0 || numerator.compareTo(denominator) >= 0) {
            return null;
        }
        BigInteger improper = new BigInteger(whole.value).multiply(denominator).add(numerator);
        return new NumberToken(whole.start, fractionStart + fraction.length(), improper + "/" + denominator, true);
    }

    /** End of a timing expression such as "30 to 60 minutes" or "1 1/2 hours", otherwise -1. */
    private static int timeAmountEnd(String text, NumberToken amount, NumberRange range) {
        if (amount == null) return -1;
        int amountEnd = range == null ? amount.end : range.end;
        int wordStart = skipWhitespaceForward(text, amountEnd);
        String word = wordAt(text, wordStart, text.length());
        return word != null && TIME_WORDS.contains(lowerCase(word)) ? wordStart + word.length() : -1;
    }

    /** Records the one explicit amount between a time and the frequency as the dose ("... before meals 1 tab po bid"). */
    private static void readDoseAfterTime(InstructionSegment segment, String instructions, int timeEnd) {
        if (segment.frequencyStart < 0) {
            return;
        }
        UnitAmount dose = findExplicitAmountAfterProduct(instructions, timeEnd, segment.frequencyStart + segment.textOffset);
        if (dose == null) {
            return;
        }
        if (dose.range()) {
            segment.takeMin = dose.min();
            segment.takeMax = dose.max();
        } else {
            segment.amountMethod = dose.min();
        }
    }

    /** The run of letters that ends, after optional whitespace, at {@code end}; empty when none does. */
    private static String wordBefore(String text, int end) {
        int wordEnd = skipWhitespaceBackward(text, end);
        int start = wordEnd;
        while (start > 0 && Character.isLetter(text.charAt(start - 1))) {
            start--;
        }
        return text.substring(start, wordEnd);
    }

    /**
     * Records a leading fraction as the administered dose, kept as written so the quantity
     * calculation can use its numerator and denominator, or the strength or concentration
     * its suffix makes it.
     */
    private static boolean setFractionAfterMethod(InstructionSegment segment, String instructions, int amountStart) {
        String fraction = findFractionAt(instructions, amountStart);
        if (fraction == null) {
            return false;
        }

        if (describesProduct(segment, instructions, amountStart + fraction.length(), fraction, fraction)) {
            return true;
        }

        segment.amountFrequency = fraction;
        return true;
    }

    private static String findWordAmountAt(String instructions, int amountStart) {
        String word = wordAt(instructions, amountStart, instructions.length());
        if (word == null) {
            return null;
        }
        int wordEnd = amountStart + word.length();
        if (wordEnd < instructions.length() && !Character.isWhitespace(instructions.charAt(wordEnd))) {
            return null;
        }
        return WORD_NUMBERS.get(lowerCase(word));
    }

    /** How the number that opens an instruction, or precedes its frequency, relates to the product. */
    private enum AmountKind {
        /** An administered amount or count: tablets, millilitres, units, topical grams, gram or IU per-dose amounts. */
        ADMINISTERED,
        /** A product strength such as 1000 mg, turned into units per administration unless an explicit amount is given. */
        STRENGTH,
        /**
         * Product information that supplies no administered amount: a concentration such as
         * 250 mg/5 mL or a dose per body size such as 10 mg/kg.
         */
        PRODUCT_ONLY
    }

    /**
     * The measure a strength unit belongs to (mass, international units, milliequivalents or
     * millimoles) and its size in that measure's base unit (mg, IU, mEq, mmol).
     */
    private record StrengthMeasure(String measure, BigDecimal size) {
        private static final BigDecimal MICROGRAM = new BigDecimal("0.001");
        private static final BigDecimal GRAM = BigDecimal.valueOf(1000);

        /** @return the measure of a strength unit such as {@code mg}, {@code MCG} or {@code units}, or null when unknown */
        // FindSecBugs IMPROPER_UNICODE: case folding of a parsed unit abbreviation, not a security or authorization decision.
        @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case folding of a parsed unit abbreviation, not a security or authorization decision")
        static StrengthMeasure of(String unit) {
            // "international  units" may be written with any run of spaces between its two words.
            return switch (WHITESPACE_RUN.matcher(unit.toLowerCase(Locale.ROOT)).replaceAll(" ")) {
                case "mg", "mgs", "milligram", "milligrams" -> new StrengthMeasure("mass", BigDecimal.ONE);
                case "mcg", "mcgs", "µg", "μg", "ug", "microgram", "micrograms" -> new StrengthMeasure("mass", MICROGRAM);
                case "g", "gm", "gms", "gram", "grams" -> new StrengthMeasure("mass", GRAM);
                case "iu", "unit", "units", "international unit", "international units" ->
                        new StrengthMeasure("iu", BigDecimal.ONE);
                case "meq", "milliequivalent", "milliequivalents" -> new StrengthMeasure("meq", BigDecimal.ONE);
                case "mmol", "millimole", "millimoles" -> new StrengthMeasure("mmol", BigDecimal.ONE);
                default -> null;
            };
        }
    }

    /** The one strength of a selected product, read from its dosage text ("500.0mg" on the Rx page, "500.0 mg" on the legacy page). */
    private record ProductStrength(BigDecimal amount, StrengthMeasure measure) {

        /** @return the product's strength, or null when the text names none or several ("325.0mg 30.0mg", "5.0 mg / 325.0 mg") */
        static ProductStrength single(String dosage) {
            Matcher strength = PRODUCT_STRENGTH.matcher(dosage == null ? "" : dosage);
            ProductStrength found = null;
            while (strength.find()) {
                StrengthMeasure measure = StrengthMeasure.of(strength.group(2));
                if (measure != null) {
                    if (found != null) {
                        return null;
                    }
                    found = new ProductStrength(new BigDecimal(strength.group(1)), measure);
                }
            }
            return found;
        }
    }

    private record DirectionAmounts(ExactAmount minimumDose, ExactAmount maximumDose, ExactAmount courseTotal) {
        private static final DirectionAmounts UNAVAILABLE = new DirectionAmounts(ExactAmount.ZERO, ExactAmount.ZERO, null);
    }

    /**
     * A dose amount kept exact until it is used: decimals as written, fractions as
     * numerator and denominator, so a course total is rounded only once, at the end.
     */
    private record ExactAmount(BigDecimal numerator, BigDecimal denominator) {
        private static final ExactAmount ZERO = new ExactAmount(BigDecimal.ZERO, BigDecimal.ONE);

        /** Parses a decimal such as {@code 2}, {@code 0.5} or {@code .5}, or a fraction such as {@code 5/6}; anything else is zero. */
        static ExactAmount parse(String text) {
            try {
                int separator = text.indexOf('/');
                if (separator < 0) {
                    return new ExactAmount(new BigDecimal(text.trim()), BigDecimal.ONE);
                }
                BigDecimal denominator = new BigDecimal(text.substring(separator + 1).trim());
                if (denominator.signum() <= 0) {
                    return ZERO;
                }
                return new ExactAmount(new BigDecimal(text.substring(0, separator).trim()), denominator);
            } catch (NumberFormatException _) {
                return ZERO;
            }
        }

        boolean isZero() {
            return numerator.signum() == 0;
        }

        int compareValueTo(ExactAmount other) {
            return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
        }

        ExactAmount times(int count) {
            return count == 1 ? this : new ExactAmount(numerator.multiply(BigDecimal.valueOf(count)), denominator);
        }

        /** The exact sum of this amount and another. */
        ExactAmount plus(ExactAmount other) {
            return new ExactAmount(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                    denominator.multiply(other.denominator));
        }

        /**
         * Whole units covering this amount, rounded upward once at this final division, within
         * the legacy integer quantity range: no under-dispensing of fractional totals and no
         * floating-point error from decimal dose products.
         */
        int ceilingUnits() {
            return numerator.divide(denominator, 0, RoundingMode.CEILING)
                    .min(BigDecimal.valueOf(Integer.MAX_VALUE)).intValue();
        }
    }

    /** An amount found with its unit before the frequency; {@code range} tells a min-max pair from a single value. */
    private record UnitAmount(String min, String max, boolean range) {
    }

    private static class InstructionSegment {
        AmountKind productAmount;
        /** The leading strength or product amount as typed, its unit, and where it ends in the original instructions. */
        String productMin;
        String productMax;
        String productUnit;
        int productEnd = -1;
        /** How far positions in the scanned text are shifted from the original instructions. */
        int textOffset;
        /** Where the parsed frequency starts in the original instructions, or -1 when none was found. */
        int frequencyStart = -1;
        /** End of the matched schedule, or -1. */
        int frequencyEnd = -1;
        /** True when the selected product is a tablet or capsule with one strength in IU, so it is taken by mouth. */
        boolean solidProductInInternationalUnits;
        /** True when the selected product is a cream, ointment, gel or similar, applied by the gram. */
        boolean topicalProduct;
        String route;
        String method;
        String takeMin;
        String takeMax;
        String amountMethod;
        String amountFrequency;

        /** True when the leading amount is an explicit count or administered amount rather than a product amount. */
        boolean hasLeadingAmount() {
            return takeMin != null || amountMethod != null || amountFrequency != null;
        }

        /** True when a position falls inside the schedule. */
        boolean inFrequency(int position) {
            return position >= frequencyStart && position < frequencyEnd;
        }
    }

    private static class NumberToken {
        final int start;
        final int end;
        final String value;
        /** True for a whole number and a fraction read as one amount ({@code 1 1/2}, kept as {@code 3/2}). */
        final boolean mixedNumber;

        NumberToken(String text, int start, int end) {
            this(start, end, text.substring(start, end), false);
        }

        NumberToken(int start, int end, String value, boolean mixedNumber) {
            this.start = start;
            this.end = end;
            this.value = value;
            this.mixedNumber = mixedNumber;
        }
    }

    private static class NumberRange {
        final int start;
        final String min;
        final String max;
        final int end;

        NumberRange(int start, String min, String max, int end) {
            this.start = start;
            this.min = min;
            this.max = max;
            this.end = end;
        }
    }


    private static final List<String> QTY_LABELS = List.of(
            "Qty:", "Mitte:", "Qty/Mitte:", "Qt\u00e9/Mitte:", "Cant/Mitte:", "Ilo\u015b\u0107/Mitte:", "Qtd/Mitte:");
    private static final List<String> REPEAT_LABELS = List.of(
            "Repeats:", "R\u00e9p\u00e9titions:", "Repite:", "ponownie:", "Repeti\u00e7\u00f5es:");

    private static final Pattern WRITTEN_QUANTITY = dispensingLabel(QTY_LABELS);
    private static final Pattern WRITTEN_REPEATS = dispensingLabel(REPEAT_LABELS);
    private static final Pattern REPEAT_VALUE = Pattern.compile("[ \\t]*+([0-9]++)(?:[ \\t]++No Subs)?[ \\t]*+(?=[\\r\\n]|\\z|(?<=[ \\t])LU Code:)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DISPENSING_PROSE = Pattern.compile("\\b(?:dispens(?:e|ing)|supply|refills?|repeats?|quantity|mitte)\\b",
            Pattern.CASE_INSENSITIVE);

    private static Pattern dispensingLabel(List<String> labels) {
        return Pattern.compile("(?<![\\p{L}\\p{N}_])(?:" + String.join("|", labels) + ")", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.CANON_EQ);
    }

    /** Reconciles a generated dispensing footer using the source dispensing unit established from prescription history. */
    public static String reconcileDispensingInstructions(Drug original, Drug replacement, String originalDispenseUnit) {
        String text = reconcileDispensingFields(original, replacement, originalDispenseUnit);
        if (text != null && (WRITTEN_QUANTITY.matcher(text).find() || WRITTEN_REPEATS.matcher(text).find())) return text;
        // The renewal API returns editable directions without the verified old dispensing line.
        // Publish its package size on the new order only if the submitted container still matches.
        String sourcePackage = PrescriptionDispensingFooter.writtenPackageUnit(original.getSpecial(),
                original.getQuantity(), originalDispenseUnit, original.getRepeat());
        String amount = PrescriptionDispensingFooter.quantityWithPackage(replacement.getQuantity(),
                replacement.getUnitName(), sourcePackage);
        if (amount.equals(PrescriptionDispensingFooter.quantityWithUnit(replacement.getQuantity(), replacement.getUnitName()))) return text;
        String footer = PrescriptionDispensingFooter.forIssue(false, amount, null, replacement.getRepeat());
        if (StringUtils.isNotBlank(text)) return text + "\n" + footer;
        // Drug.setSpecial converts empty REST directions to null. A verified package can still be present.
        if (!renewalDirections(original, originalDispenseUnit).isEmpty()) return text;
        String remaining = PrescriptionDispensingFooter.removeFrom(original.getSpecial(), replacement.getQuantity(),
                replacement.getUnitName(), replacement.getRepeat(), null,
                Boolean.TRUE.equals(original.getNoSubs()) && Boolean.TRUE.equals(replacement.getNoSubs()));
        return "".equals(remaining) ? original.getSpecial() : footer;
    }

    private static String reconcileDispensingFields(Drug original, Drug replacement, String originalDispenseUnit) {
        String text = replacement.getSpecial();
        String oldQuantity = recordedDispenseText(original.getQuantity(), originalDispenseUnit);
        String quantity = recordedDispenseText(replacement.getQuantity(), replacement.getUnitName());
        if (Objects.equals(oldQuantity, quantity) && Objects.equals(original.getRepeat(), replacement.getRepeat())) {
            if (!Objects.equals(original.getSpecial(), text)) {
                PrescriptionDispensingFooter.requireConsistentDispensing(text, replacement.getQuantity(),
                        replacement.getUnitName(), replacement.getRepeat());
            }
            return text;
        }

        String originalText = Objects.toString(original.getSpecial(), "");
        if (text == null || text.isBlank()) {
            if (WRITTEN_QUANTITY.matcher(originalText).find() || WRITTEN_REPEATS.matcher(originalText).find()
                    || DISPENSING_PROSE.matcher(originalText).find()) throw PrescriptionWriteException.dispensingReconciliationRequired();
            return text;
        }
        Set<String> originalLines = new HashSet<>(originalText.lines().map(String::strip).toList());
        var single = PrescriptionDispensingFooter.singleField(text);
        if (single != null) {
            String outside = text.substring(0, single.labelStart()) + "\n" + text.substring(single.end());
            if (outside.lines().map(String::strip).anyMatch(line -> originalLines.contains(line) && hasDispensingRestriction(line)))
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            if (!text.equals(originalText) && single.matchesOnlyRecordedField(text, replacement.getQuantity(),
                    replacement.getUnitName(), replacement.getRepeat())) return text;
            var originalField = PrescriptionDispensingFooter.singleField(originalText);
            if (originalField == null || single.quantityField() != originalField.quantityField()
                    || !originalField.matchesOnlyRecordedField(originalText, original.getQuantity(), originalDispenseUnit, original.getRepeat())
                    || !single.matchesOnlyRecordedField(text, original.getQuantity(), originalDispenseUnit, original.getRepeat())
                    || quantity != null && FooterQuantity.parse(quantity, FooterQuantitySyntax.PLAIN) == null)
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            try {
                return single.replace(text, replacement.getQuantity(), replacement.getUnitName(), replacement.getRepeat());
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            }
        }
        if (text.equals(originalText)) {
            String echoed;
            try {
                echoed = PrescriptionDispensingFooter.updateEchoed(text, original.getQuantity(), originalDispenseUnit,
                        original.getRepeat(), replacement.getQuantity(), replacement.getUnitName(), replacement.getRepeat());
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException historicalConflict) {
                // The client echoed a saved instruction. Return the legacy write refusal so it can be reviewed.
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            }
            if (!text.equals(echoed)) {
                if (quantity == null || replacement.getRepeat() == null || FooterQuantity.parse(quantity, FooterQuantitySyntax.PLAIN) == null) {
                    throw PrescriptionWriteException.dispensingReconciliationRequired();
                }
                for (String line : originalLines) {
                    if (hasDispensingRestriction(line) && !WRITTEN_QUANTITY.matcher(line).find() && !WRITTEN_REPEATS.matcher(line).find()) {
                        throw PrescriptionWriteException.dispensingReconciliationRequired();
                    }
                }
                return echoed;
            }
        }
        // References to a quantity within newly authored prose are not dispensing fields.
        boolean hasWrittenFields = WRITTEN_REPEATS.matcher(text).find()
                || text.lines().anyMatch(line -> matchLabelPrefix(line.stripLeading(), WRITTEN_QUANTITY) > 0);
        DispensingFooter footer = hasWrittenFields ? dispensingFooter(text) : null;
        String outsideFooter = footer == null ? text : text.substring(0, footer.labelStart()) + "\n" + text.substring(footer.countEnd());
        if (outsideFooter.lines().map(String::strip).anyMatch(line -> originalLines.contains(line) && hasDispensingRestriction(line))) {
            throw PrescriptionWriteException.dispensingReconciliationRequired();
        }
        if (footer == null) return text;
        if (!text.equals(originalText) && !footer.wasCopiedFrom(text, originalText)) {
            PrescriptionDispensingFooter.requireAuthoredFields(text.substring(footer.amountStart(), footer.amountEnd()),
                    text.substring(footer.countStart(), footer.countEnd()), replacement.getQuantity(), replacement.getUnitName(),
                    replacement.getRepeat());
            return text;
        }
        return footer.reconcile(text, oldQuantity, quantity, original.getRepeat(), replacement.getRepeat());
    }

    private static boolean hasDispensingRestriction(String line) {
        return DISPENSING_PROSE.matcher(line).find()
                && (line.codePoints().anyMatch(Character::isDigit) || REFILL_RESTRICTION.matcher(line).find());
    }

    private static final Pattern REFILL_RESTRICTION = Pattern.compile("\\b(?:no|zero|once|twice)\\b", Pattern.CASE_INSENSITIVE);

    private record DispensingFooter(int labelStart, int amountStart, int amountEnd, int countStart, int countEnd) {
        private boolean wasCopiedFrom(String text, String originalText) {
            DispensingFooter original;
            try {
                original = dispensingFooter(originalText);
            } catch (PrescriptionWriteException ambiguousOriginal) {
                // An incomplete historical footer cannot establish that the submitted pair was copied.
                return false;
            }
            return original != null
                    && text.substring(amountStart, amountEnd).equals(originalText.substring(original.amountStart, original.amountEnd))
                    && text.substring(countStart, countEnd).equals(originalText.substring(original.countStart, original.countEnd));
        }

        String reconcile(String text, String oldQuantity, String quantity, Integer oldCount, Integer newCount) {
            String writtenQty = text.substring(amountStart, amountEnd);
            String writtenCount = text.substring(countStart, countEnd);
            boolean matchesNew = quantity != null && !quantity.isEmpty() && matchesDispensingQuantity(writtenQty, quantity);
            if (matchesNew && writtenCount.equals(Objects.toString(newCount, ""))) return text;
            int lineStart = Math.max(text.lastIndexOf('\n', labelStart), text.lastIndexOf('\r', labelStart)) + 1;
            String prefix = text.substring(lineStart, labelStart).strip();
            if (!PrescriptionDispensingFooter.allowsInlineFooter(prefix)
                    || quantity == null || newCount == null
                    || FooterQuantity.parse(writtenQty, FooterQuantitySyntax.PLAIN) == null || FooterQuantity.parse(quantity, FooterQuantitySyntax.PLAIN) == null
                    || !matchesNew && (oldQuantity == null || oldQuantity.isEmpty() || !matchesDispensingQuantity(writtenQty, oldQuantity))
                    || !writtenCount.equals(Objects.toString(oldCount, "")) && !writtenCount.equals(newCount.toString())) {
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            }
            return text.substring(0, amountStart) + quantity + text.substring(amountEnd, countStart)
                    + newCount + text.substring(countEnd);
        }
    }

    /** A different product must carry its own matching written footer when one is supplied. */
    public static void validateWrittenDispensing(Drug drug) {
        String text = drug.getSpecial();
        if (text == null) return;
        var single = PrescriptionDispensingFooter.singleField(text);
        if (single != null) {
            if (!single.matchesOnlyRecordedField(text, drug.getQuantity(), drug.getUnitName(), drug.getRepeat()))
                throw PrescriptionWriteException.dispensingReconciliationRequired();
            return;
        }
        DispensingFooter footer = dispensingFooter(text);
        if (footer == null) return;
        String recorded = recordedDispenseText(drug.getQuantity(), drug.getUnitName());
        if (recorded == null || !matchesDispensingQuantity(text.substring(footer.amountStart(), footer.amountEnd()), recorded)
                || !Objects.equals(text.substring(footer.countStart(), footer.countEnd()), Objects.toString(drug.getRepeat(), null))) {
            throw PrescriptionWriteException.dispensingReconciliationRequired();
        }
    }

    private static DispensingFooter dispensingFooter(String text) {
        Matcher qty = WRITTEN_QUANTITY.matcher(text);
        Matcher repeats = WRITTEN_REPEATS.matcher(text);
        boolean hasQuantity = qty.find();
        boolean hasRepeats = repeats.find();
        if (!hasQuantity && !hasRepeats) return null;
        if (!hasQuantity || !hasRepeats || qty.end() >= repeats.start()) throw PrescriptionWriteException.dispensingReconciliationRequired();

        int labelStart = qty.start();
        String amount = text.substring(qty.end(), repeats.start()).strip();
        int amountStart = text.indexOf(amount, qty.end());
        Matcher count = REPEAT_VALUE.matcher(text).region(repeats.end(), text.length());
        if (qty.find() || repeats.find() || !count.lookingAt() || amount.isEmpty()) {
            throw PrescriptionWriteException.dispensingReconciliationRequired();
        }
        return new DispensingFooter(labelStart, amountStart, amountStart + amount.length(), count.start(1), count.end(1));
    }

    /** Removes a complete generated one-line or two-line dispensing footer from normalized directions. */
    public static String stripDispensingTrailer(String text, String recordedQuantity) {
        return stripDispensingTrailer(text, recordedQuantity, null, false);
    }

    private static String stripDispensingTrailer(String text, String recordedQuantity, Integer expectedRepeats,
            boolean renewal) {
        if (text == null) return null;
        String withoutSingle = PrescriptionDispensingFooter.withoutSingleField(text, recordedQuantity, null, expectedRepeats,
                null, true);
        if (!Objects.equals(text, withoutSingle)) return withoutSingle;
        String withoutTrailingSpace = text.stripTrailing();
        int lastBreak = withoutTrailingSpace.lastIndexOf('\n');
        String last = withoutTrailingSpace.substring(lastBreak + 1);
        if (isDispensingTrailer(last, recordedQuantity, expectedRepeats, renewal)) {
            return lastBreak < 0 ? "" : text.substring(0, lastBreak);
        }
        int repeatPrefix = matchLabelPrefix(last, WRITTEN_REPEATS);
        if (lastBreak >= 0 && repeatPrefix > 0 && isRepeatsClause(last.substring(repeatPrefix).strip(), expectedRepeats)) {
            int prevBreak = withoutTrailingSpace.lastIndexOf('\n', lastBreak - 1);
            String prev = withoutTrailingSpace.substring(prevBreak + 1, lastBreak);
            int qtyPrefix = matchLabelPrefix(prev, WRITTEN_QUANTITY);
            if (qtyPrefix > 0 && isQtyClause(prev.substring(qtyPrefix).strip(), recordedQuantity, renewal)) {
                return prevBreak < 0 ? "" : text.substring(0, prevBreak);
            }
        }
        // Older cards sometimes placed the generated footer at the end of the dosing line.
        if (renewal && LEADING_LEGACY_VERB.matcher(last.stripLeading()).lookingAt()) {
            for (String label : QTY_LABELS) {
                int index = last.lastIndexOf(" " + label);
                if (index >= 0 && isDispensingTrailer(last.substring(index + 1),
                        recordedQuantity, expectedRepeats, true)) {
                    return withoutTrailingSpace.substring(0, lastBreak + 1 + index);
                }
            }
        }
        return text;
    }

    private static int matchLabelPrefix(String line, Pattern label) {
        Matcher match = label.matcher(line);
        return match.lookingAt() ? match.end() : 0;
    }

    private static boolean isDispensingTrailer(String line, String recordedQuantity, Integer expectedRepeats, boolean renewal) {
        int qtyPrefix = matchLabelPrefix(line, WRITTEN_QUANTITY);
        if (qtyPrefix == 0) return false;
        for (String repeatLabel : REPEAT_LABELS) {
            String token = " " + repeatLabel;
            int repeatsIndex = line.lastIndexOf(token);
            if (repeatsIndex < qtyPrefix) continue;
            String qtyPart = line.substring(qtyPrefix, repeatsIndex).strip();
            String repeatsPart = line.substring(repeatsIndex + token.length()).strip();
            if (isRepeatsClause(repeatsPart, expectedRepeats) && isQtyClause(qtyPart, recordedQuantity, renewal)) return true;
        }
        return false;
    }

    private static boolean isRepeatsClause(String repeatsPart, Integer expectedRepeats) {
        String count = org.apache.commons.lang3.Strings.CI.removeEnd(repeatsPart, " No Subs").stripTrailing();
        return expectedRepeats == null ? isPlainInteger(count) : expectedRepeats.toString().equals(count);
    }

    private static boolean isQtyClause(String qtyPart, String recordedQuantity, boolean renewal) {
        String recorded = Objects.toString(recordedQuantity, "").strip();
        if (renewal && !recorded.isEmpty()) {
            return qtyPart.equals(recorded);
        }
        return matchesDispensingQuantity(qtyPart, recorded);
    }

    /** Matches complete, recognized dispensing amounts exactly, including equivalent fractions. */
    static boolean matchesDispensingQuantity(String qtyPart, String recorded) {
        return matchesDispensingQuantity(qtyPart, recorded, false);
    }

    static boolean matchesDispensingQuantity(String qtyPart, String recorded, boolean allowBareWrittenCount) {
        FooterQuantity written = FooterQuantity.parse(qtyPart, recorded.isEmpty()
                ? FooterQuantitySyntax.LEGACY_SEPARATED : FooterQuantitySyntax.LEGACY_COMPACT);
        if (written == null) return false;
        if (recorded.isEmpty()) return true;
        FooterQuantity stored = FooterQuantity.parse(recorded, FooterQuantitySyntax.LEGACY_COMPACT);
        return stored != null && (allowBareWrittenCount && written.unit().isEmpty()
                || comparableFooterUnit(stored.unit()).equals(comparableFooterUnit(written.unit())))
                && written.amount().compareValueTo(stored.amount()) == 0;
    }

    /** Equates established count-unit spellings only when comparing verified dispensing fields. */
    private static String comparableFooterUnit(String unit) {
        int size = unit.indexOf(" (");
        String form = size < 0 ? unit : unit.substring(0, size);
        String canonical = switch (form) {
            case "tab", "tabs", FORM_TABLETS -> FORM_TABLET;
            case "cap", "caps", FORM_CAPSULES -> FORM_CAPSULE;
            case "patches" -> "patch";
            case "boxes" -> "box";
            case "suppositories" -> "suppository";
            default -> form.endsWith("s") && form.length() > 1 && isDispenseUnit(form.substring(0, form.length() - 1))
                    ? form.substring(0, form.length() - 1) : form;
        };
        return size < 0 ? canonical : canonical + unit.substring(size);
    }

    /** End of a written count, which may be a decimal, grouped number, fraction or mixed number. */
    private static int recordedQuantityEnd(String text) {
        int end = digitRunEnd(text, 0);
        if (end > 0) {
            int numeratorStart = end;
            while (text.startsWith(" ", numeratorStart) || text.startsWith("\t", numeratorStart)) numeratorStart++;
            int slash = end;
            if (numeratorStart > end) {
                slash = digitRunEnd(text, numeratorStart);
                if (slash == numeratorStart) return end;
            }
            if (text.startsWith("/", slash)) {
                int fractionEnd = digitRunEnd(text, slash + 1);
                if (fractionEnd > slash + 1) return fractionEnd;
            }
            if (end <= 3) {
                while (text.startsWith(",", end) && digitRunEnd(text, end + 1) - end > 3) end += 4;
            }
        }
        if (text.startsWith(".", end)) {
            int decimalEnd = digitRunEnd(text, end + 1);
            if (decimalEnd > end + 1) return decimalEnd;
        }
        return end;
    }

    private static int digitRunEnd(String text, int start) {
        int end = start;
        while (end < text.length() && isDigit(text.charAt(end))) end++;
        return end;
    }

    private enum FooterQuantitySyntax { PLAIN, LEGACY_SEPARATED, LEGACY_COMPACT }

    /** The exact amount and recognized package in a generated dispensing footer. */
    private record FooterQuantity(ExactAmount amount, String unit) {
        static FooterQuantity parse(String text, FooterQuantitySyntax syntax) {
            text = normalizeDispenseSpacing(text).stripLeading();
            int end = recordedQuantityEnd(text);
            if (syntax != FooterQuantitySyntax.PLAIN) end = Math.max(end, DoseText.numberEnd(text, 0));
            // An attached unit may confirm a recorded field. On its own it can also be authored dose text.
            if (end == 0 || syntax != FooterQuantitySyntax.LEGACY_COMPACT
                    && end < text.length() && !Character.isWhitespace(text.charAt(end))) return null;
            String unit = PrescriptionDispensingFooter.dispenseUnitKey(text.substring(end).strip());
            if (!unit.isEmpty() && !isDispenseUnit(unit)) return null;

            String number = text.substring(0, end);
            if (number.indexOf('/') >= 0) {
                int wholeEnd = org.apache.commons.lang3.StringUtils.indexOfAny(number, ' ', '\t');
                if (wholeEnd >= 0) {
                    NumberToken mixed = findMixedNumberAt(number, new NumberToken(number, 0, wholeEnd));
                    if (mixed == null) return null;
                    number = mixed.value;
                }
                ExactAmount fraction = ExactAmount.parse(number);
                return fraction.isZero() ? null : new FooterQuantity(fraction, unit);
            }
            try {
                BigDecimal decimal = new BigDecimal(number.replace(",", ""));
                return new FooterQuantity(new ExactAmount(decimal, BigDecimal.ONE), unit);
            } catch (NumberFormatException _) {
                return null;
            }
        }
    }

    private static boolean isPlainInteger(String value) {
        if (value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < '0' || ch > '9') return false;
        }
        return true;
    }

    /**
     * Removes drug names and structured prescription metadata from the free-text instructions.
     *
     * @param rx prescription containing the text and metadata to remove
     * @return remaining instructions, or an empty string when no text is present
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String trimSpecial(RxPrescriptionData.Prescription rx) {
        return renewalDirections(rx.getSpecial(), rx.getSpecialInstruction(), rx.getRecordedQuantity(),
                rx.getRecordedUnitName(), rx.getRecordedRepeat(), rx.getNosubs(), rx.getDosage(), rx.getBrandName(), rx.getGenericName(), rx.getCustomName());
    }

    /** Reads the directions for the REST renewal from the same recorded envelope as the staged editor. */
    public static String renewalDirections(Drug drug) {
        return renewalDirections(drug, drug.getUnitName());
    }

    public static String renewalDirections(Drug drug, String effectiveDispenseUnit) {
        return renewalDirections(drug.getSpecial(), drug.getSpecialInstruction(), drug.getQuantity(),
                effectiveDispenseUnit, drug.getRepeat(), Boolean.TRUE.equals(drug.getNoSubs()), drug.getDosage(), drug.getBrandName(), drug.getGenericName(), drug.getCustomName());
    }

    private static String renewalDirections(String special, String pharmacy, String amount, String unit, Integer repeats,
            boolean substitutionRecorded, String dosage, String... names) {
        if (special == null || special.isBlank()) return "";
        special = special.replace("\r\n", "\n").replace('\r', '\n');
        String quantity = recordedDispenseText(amount, unit);
        String withoutFooter = PrescriptionDispensingFooter.removeFrom(special, amount, unit, repeats, pharmacy, substitutionRecorded);
        boolean removedFooter = !special.equals(withoutFooter);
        special = removedFooter ? withoutFooter : stripDispensingTrailer(special, quantity, repeats, true);
        if (!removedFooter && hasUnitName(pharmacy)) {
            String note = pharmacy.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
            special = org.apache.commons.lang3.StringUtils.removeEnd(special.stripTrailing(), "\n" + note);
            if (special.equals(note)) special = "";
        }

        // Match the generated product heading only. A name or a dosing verb in an authored note is clinical text.
        String directions = special.strip();
        int endOfLine = directions.indexOf('\n');
        String first = endOfLine < 0 ? directions : directions.substring(0, endOfLine);
        for (String name : names) {
            if (name == null || name.isBlank()) continue;
            String drugName = name.strip();
            if (first.equals(drugName) || first.startsWith(drugName + " ") && dosage != null
                    && first.substring(drugName.length()).strip().equals(dosage.strip())) {
                return endOfLine < 0 ? "" : directions.substring(endOfLine + 1).strip();
            }
            if (first.startsWith(drugName + " ")) {
                String afterName = directions.substring(drugName.length()).stripLeading();
                if (LEADING_LEGACY_VERB.matcher(afterName).lookingAt()) return afterName;
            }
        }
        return special.trim();

    }

    /**
     * Retains compatibility with legacy diagnostic callers without logging clinical data.
     *
     * @param bean prescription session; its clinical contents are not inspected
     * @deprecated prescription contents must not be written to application logs
     */
    @Deprecated
    public static void printStashContent(RxSessionBean bean) {
        // Deliberate compatibility no-op: staged prescriptions contain clinical information.
    }

    public static void setDefaultSpecialQuantityRepeat(RxPrescriptionData.Prescription rx) {

        String defaultRx = RxSettings.get("default_instruction");
        if (defaultRx != null) {
            rx.setSpecial(defaultRx);
        } else {
            rx.setSpecial("");
        }
        // A free-text note has no dispensable quantity, regardless of the drug default (#5353).
        rx.setQuantity(rx.isCustomNote() ? "0" : getDefaultQuantity());
        rx.setRepeat(0);

    }

    private static void setResultSpecialQuantityRepeat(RxPrescriptionData.Prescription rx, Drug d) {
        // Imported quantities can carry their unit in the quantity text instead of the unit column.
        rx.setRepeat(d.getRepeat() == null ? 0 : d.getRepeat());
        rx.setSpecial(d.getSpecial());
        normalizeCarriedQuantity(rx, d.getQuantity(), d.getUnitName());
        rx.setSpecial(trimSpecial(rx));
    }

    private static List<HashMap<String, String>> drugsTableQuery(String parameter, String value, int patient, String provider) {
        List<HashMap<String, String>> retList = new ArrayList<HashMap<String, String>>();

        DrugDao dao = (DrugDao) SpringUtils.getBean(DrugDao.class);
        for (Object[] i : dao.findByParameter(parameter, value, patient, provider)) {
            HashMap<String, String> hm = new HashMap<String, String>();
            hm.put(KEY_INSTRUCTION, String.valueOf(i[0]));
            hm.put(KEY_SPECIAL_INSTRUCTION, String.valueOf(i[1]));
            retList.add(hm);
        }

        return retList;
    }

    /** Use only the signed-in prescriber's directions for the patient authorized by the action. */
    public static List<HashMap<String, String>> getPreviousInstructions(
            RxPrescriptionData.Prescription rx, int patient, String provider) {
        if (rx == null || patient <= 0 || provider == null || provider.isBlank()) return new ArrayList<>();
        List<HashMap<String, String>> rows;
        if (rx.isCustom()) {
            rows = drugsTableQuery("customName", rx.getCustomName(), patient, provider);
        } else {
            rows = drugsTableQuery("regional_identifier", rx.getRegionalIdentifier(), patient, provider);
            if (rows.isEmpty()) rows = drugsTableQuery("BN", rx.getBrandName(), patient, provider);
        }
        return rows.isEmpty() ? rows : trimMedHistoryList(rx, rows);
    }

    private static List<HashMap<String, String>> trimMedHistoryList(RxPrescriptionData.Prescription rx, List<HashMap<String, String>> l) {

        String customName = rx.getCustomName();
        String bn = rx.getBrandName();
        List<HashMap<String, String>> retList = new ArrayList<HashMap<String, String>>();
        if (l.size() > 0 || rx != null) {
            try {
                for (HashMap<String, String> hm : l) {
                    String ins = hm.get(KEY_INSTRUCTION);
                    String specIns = hm.get(KEY_SPECIAL_INSTRUCTION);
                    if (ins != null && ins.length() > 0) {
                        if (customName != null && !customName.equalsIgnoreCase("null"))
                            ins = ins.replace(customName, "");
                        if (bn != null && !bn.equalsIgnoreCase("null")) ins = ins.replace(bn, "");
                        if (specIns != null && !specIns.equalsIgnoreCase("null")) ins = ins.replace(specIns, "");
                    }
                    if (ins != null) ins = ins.replace("\n", " ").trim();
                    if (specIns != null) specIns = specIns.replace("\n", " ").trim();
                    HashMap<String, String> h = new HashMap<String, String>();
                    h.put(KEY_INSTRUCTION, removeQuantityMitteRepeat(ins));
                    h.put(KEY_SPECIAL_INSTRUCTION, specIns);
                    retList.add(h);
                }
            } catch (Exception e) {
                logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
            }
            retList = commonUniqueMedHistory(retList);
        }

        return retList;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<HashMap<String, String>> commonUniqueMedHistory(List<HashMap<String, String>> l) {

        if (l != null && l.size() > 0) {
            HashMap<HashMap, Integer> elementCount = new HashMap<HashMap, Integer>();
            List<HashMap<String, String>> retList = new ArrayList<HashMap<String, String>>();
            for (HashMap<String, String> hm : l) {
                if (!elementCount.containsKey(hm)) elementCount.put(hm, 1);
                else elementCount.put(hm, elementCount.get(hm) + 1);
            }
            List<Integer> count = new ArrayList(elementCount.values());
            Collections.sort(count); //ascending order
            try {
                for (int i = count.size() - 1; i >= 0; i--) {
                    Set set = elementCount.keySet();
                    Iterator iter = set.iterator();
                    while (iter.hasNext()) {
                        HashMap key = (HashMap) iter.next();
                        Integer value = elementCount.get(key);
                        if (value == count.get(i)) {
                            retList.add(key);
                            elementCount.remove(key);
                            break;
                        }
                    }
                }
            } catch (Exception e) {
                logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
            }
            return retList;
        } else return l;
    }

    private static String removeQuantityMitteRepeat(String s) {
        s = LEGACY_REPEATS_TOKEN.matcher(s).replaceAll("");
        s = LEGACY_QTY_TOKEN.matcher(s).replaceAll("");
        s = LEGACY_MITTE_TOKEN.matcher(s).replaceAll("");
        return s.trim();
    }

    public static void setSpecialQuantityRepeat(RxPrescriptionData.Prescription rx) {
        DrugDao dao = (DrugDao) SpringUtils.getBean(DrugDao.class);

        if (rx.getRegionalIdentifier() != null && rx.getRegionalIdentifier().length() > 1) {
            p("if1");
            p(rx.getRegionalIdentifier());
            //query the database to see if there is a prescript with same din as this prescript.
            // String sql = "SELECT * FROM drugs WHERE regional_identifier='" + prescript.getRegionalIdentifier() + "' order by written_date desc"; //most recent is the first.

            List<Drug> drugs = dao.findByRegionBrandDemographicAndProvider(rx.getRegionalIdentifier(), rx.getBrandName(), rx.getDemographicNo(), rx.getProviderNo());
            if (drugs.isEmpty()) {
                setDefaultSpecialQuantityRepeat(rx);
            } else {
                setResultSpecialQuantityRepeat(rx, drugs.get(0));
            }
        } else {
            p("else2");
            if (rx.getBrandName() != null && rx.getBrandName().length() > 1) {
                p("if2");

                Drug drug = dao.findByBrandNameDemographicAndProvider(rx.getBrandName(), rx.getDemographicNo(), rx.getProviderNo());

                //if none, query database to see if there is prescript with same brandname.
                //if there are multiple, use latest.
                if (drug == null)
                    //else, set to special to "", quantity to "30", repeat to "0".
                    setDefaultSpecialQuantityRepeat(rx);
                else setResultSpecialQuantityRepeat(rx, drug);
            } else {
                p("if3");
                if (rx.getCustomName() != null && rx.getCustomName().length() > 1) {
                    p("customName is not null");

                    Drug drug = dao.findByCustomNameDemographicIdAndProviderNo(rx.getCustomName(), rx.getDemographicNo(), rx.getProviderNo());
                    //if none, query database to see if there is prescript with same customName.
                    //if there are multiple, use latest.
                    if (drug != null) {
                        setResultSpecialQuantityRepeat(rx, drug);
                    } else {
                        setDefaultSpecialQuantityRepeat(rx);
                    }
                } else {
                    //else, set to special to "", quantity to "30", repeat to "0".
                    setDefaultSpecialQuantityRepeat(rx);
                }
            }
        }
    }

    public static boolean checkDiscontinuedBefore(RxPrescriptionData.Prescription rx) {
        DrugDao dao = SpringUtils.getBean(DrugDao.class);
        var candidates = dao.findByDemographicId(rx.getDemographicNo()).stream()
                .filter(drug -> sameMedicationProduct(rx, drug))
                .filter(drug -> activeMedicationEvent(drug) || needsArchiveWarning(drug))
                .toList();
        // If any relevant event on a day lacks a time, use row IDs for the entire day.
        // Mixing time and ID comparisons pairwise makes the latest event depend on query order.
        var dateOnlyDays = candidates.stream().filter(RxUtil::hasCalendarDatePrecision)
                .map(RxUtil::medicationEventDay).collect(java.util.stream.Collectors.toSet());
        Comparator<Drug> order = Comparator.comparing(RxUtil::medicationEventDay, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparingLong(row -> {
                    Date date = medicationEventDate(row);
                    return date == null || dateOnlyDays.contains(medicationEventDay(row)) ? 0 : date.getTime();
                }).thenComparing(Drug::getId, Comparator.nullsFirst(Integer::compareTo));
        Drug latest = candidates.stream().max(order).orElse(null);
        boolean show = latest != null && !activeMedicationEvent(latest);
        rx.setLastArchDate(show && latest.getArchivedDate() != null ? DateToString(latest.getArchivedDate()) : null);
        rx.setLastArchReason(show ? org.apache.commons.lang3.StringUtils.defaultIfBlank(latest.getArchivedReason(), Drug.UNKNOWN) : null);
        return show;
    }

    private static boolean needsArchiveWarning(Drug drug) {
        if (!drug.isArchived()) return false;
        String reason = drug.getArchivedReason();
        if (Drug.REPRESCRIBED.equals(reason) || Drug.DELETED.equals(reason)) return false;
        // A CDS historical course may be completed. Older clinic records may use free text
        // or leave the reason blank, and still require the prescriber to review the archive.
        return drug.isDiscontinued() || reason == null || !reason.startsWith("cds:");
    }

    private static boolean activeMedicationEvent(Drug drug) {
        return !drug.isArchived() && (drug.getCdsCurrentness() == null
                ? !drug.isExpired() || drug.isLongTerm() : drug.isCurrent());
    }

    private static java.time.LocalDate medicationEventDay(Drug row) {
        Date date = medicationEventDate(row);
        return date == null ? null : java.time.Instant.ofEpochMilli(date.getTime())
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
    }

    private static boolean hasCalendarDatePrecision(Drug row) {
        return !(row.isArchived() && row.getArchivedDate() != null)
                && (row.getWrittenDate() != null || row.getRxDate() != null);
    }

    private static Date medicationEventDate(Drug row) {
        if (row.isArchived() && row.getArchivedDate() != null) return row.getArchivedDate();
        if (row.getWrittenDate() != null) return row.getWrittenDate();
        return row.getRxDate() != null ? row.getRxDate() : row.getCreateDate();
    }

    static boolean sameMedicationProduct(RxPrescriptionData.Prescription rx, Drug drug) {
        String requestedDin = cleanIdentityValue(rx.getRegionalIdentifier());
        String storedDin = cleanIdentityValue(drug.getRegionalIdentifier());
        if (requestedDin != null && storedDin != null) {
            return requestedDin.equals(storedDin);
        }
        if (!DrugStrength.sameIdentityText(cleanIdentityValue(rx.getDosage()), cleanIdentityValue(drug.getDosage()))
                || !Objects.equals(identityForm(rx.getDrugForm()), identityForm(drug.getDrugForm()))) return false;
        String brand = cleanIdentityValue(rx.getBrandName()), otherBrand = cleanIdentityValue(drug.getBrandName());
        String generic = ingredientName(rx.getGenericName(), rx.getDosage(), rx.getDrugForm());
        String otherGeneric = ingredientName(drug.getGenericName(), drug.getDosage(), drug.getDrugForm());
        String custom = cleanIdentityValue(rx.getCustomName()), otherCustom = cleanIdentityValue(drug.getCustomName());
        if (differentRecordedNames(brand, otherBrand) || differentRecordedNames(generic, otherGeneric)
                || differentRecordedNames(custom, otherCustom)) return false;
        for (String left : Arrays.asList(brand, generic, custom)) {
            if (left == null) continue;
            for (String right : Arrays.asList(otherBrand, otherGeneric, otherCustom)) {
                if (right != null && DrugStrength.sameIdentityText(left, right)) return true;
            }
        }
        return false;
    }

    /** DrugRef includes recorded strength and form after the generic ingredient on staged cards. */
    private static String ingredientName(String name, String dosage, String form) {
        String value = DrugStrength.identityText(cleanIdentityValue(name));
        if (value == null) return null;
        int lastSpace = value.lastIndexOf(' ');
        String fullForm = DrugStrength.identityText(cleanIdentityValue(form));
        if (fullForm != null && org.apache.commons.lang3.Strings.CI.endsWith(value, " " + fullForm)) {
            value = value.substring(0, value.length() - fullForm.length()).stripTrailing();
        } else if (lastSpace > 0 && form != null && Objects.equals(identityForm(value.substring(lastSpace + 1)), identityForm(form))) {
            value = value.substring(0, lastSpace).stripTrailing();
        }
        String strength = DrugStrength.identityText(cleanIdentityValue(dosage));
        if (strength != null && org.apache.commons.lang3.Strings.CI.endsWith(value, " " + strength)) {
            value = value.substring(0, value.length() - strength.length()).stripTrailing();
        }
        return value;
    }

    private static boolean differentRecordedNames(String first, String second) {
        return first != null && second != null && !DrugStrength.sameIdentityText(first, second);
    }

    private static String identityForm(String form) {
        String value = cleanIdentityValue(form);
        if (value == null) return null;
        return switch (lowerCase(value)) {
            case "tab", "tabs", FORM_TABLET, FORM_TABLETS -> FORM_TABLET;
            case "cap", "caps", FORM_CAPSULE, FORM_CAPSULES -> FORM_CAPSULE;
            default -> lowerCase(value);
        };
    }

    private static String cleanIdentityValue(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.isEmpty() || org.apache.commons.lang3.Strings.CI.equals("null", trimmed) ? null : trimmed;
    }

    //check to see if a represcription of a med is clicked twice.
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static boolean isRxUniqueInStash(final RxSessionBean beanRx, final RxPrescriptionData.Prescription rx) {
        boolean unique = true;
        if (rx.isCustom()) {
            for (int j = 0; j < beanRx.getStashSize(); j++) {
                try {
                    RxPrescriptionData.Prescription rxTemp = beanRx.getStashItem(j);
                    //p(""+rxTemp.isCustom());
                    //p(rxTemp.getCustomName());
                    //p(prescript.getCustomName());
                    //p(""+rxTemp.isCustomNote());
                    //p(""+prescript.isCustomNote());
                    //p(""+rxTemp.getRandomId());
                    //p(""+prescript.getRandomId());
                    if (rxTemp.isCustom() && rxTemp.getCustomName().equals(rx.getCustomName()) && rxTemp.isCustomNote() == rx.isCustomNote() && rxTemp.getRandomId() != rx.getRandomId()) {
                        p("1unique turning false");
                        unique = false;
                    }
                } catch (Exception e) {
                    logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
                }
            }
        } else {
            for (int j = 0; j < beanRx.getStashSize(); j++) {
                try {
                    RxPrescriptionData.Prescription rxTemp = beanRx.getStashItem(j);
                    //p(prescript.getBrandName());
                    //p(rxTemp.getBrandName());

                    //p(""+rxTemp.getRandomId());
                    //p(""+prescript.getRandomId());
                    if (rx.getBrandName() != null && !rx.getBrandName().equalsIgnoreCase("null") && rx.getBrandName().equals(rxTemp.getBrandName()) && rxTemp.getRandomId() != rx.getRandomId()) { //GCN_SWQNO changes when drugref database is updated
                        p("2unique turning false");
                        unique = false;
                    }
                } catch (Exception e) {
                    logger.error(LOG_UTILITY_FAILURE, e.getClass().getSimpleName());
                }
            }
        }
        if (unique) {
            p("unique is true");
        }
        return unique;
    }

    public static String getSpecialInstructions() {
        return Arrays.stream(new RxCodesData().getSpecialInstructions())
                .filter(Objects::nonNull).filter(text -> !text.isBlank()).distinct().limit(50)
                .collect(java.util.stream.Collectors.joining("*"));
    }

    public static <T> HashMap<Long, T> createKeyValPair(List<T> lst) {
        HashMap<Long, T> ret = new HashMap<Long, T>();
        for (T t : lst) {
            // Draw until the key is unused: a repeated key silently replaced an earlier entry (#3908).
            long rand;
            do {
                rand = io.github.carlos_emr.carlos.prescript.pageUtil.RxStashIds.next(
                        io.github.carlos_emr.carlos.prescript.pageUtil.RxStashIds.DEFAULT_BOUND);
            } while (ret.containsKey(rand));
            ret.put(rand, t);
        }
        return ret;
    }

    /**
     * Retains the legacy diagnostic API without recording potentially clinical values.
     *
     * @param str legacy diagnostic label
     * @param s legacy diagnostic value
     * @deprecated clinical debug values must not be written to application logs
     */
    @Deprecated
    public static void p(String str, String s) {
        // Deliberate compatibility no-op: callers may supply clinical information.
    }

    /**
     * Retains the legacy diagnostic API without recording potentially clinical text.
     *
     * @param str legacy diagnostic text
     * @deprecated clinical debug text must not be written to application logs
     */
    @Deprecated
    public static void p(String str) {
        // Deliberate compatibility no-op: callers may supply clinical information.
    }

    public static final java.util.Date combineDateTime(final java.util.Date date,
                                                       final java.util.Date time) {

        Calendar cdate = Calendar.getInstance();
        Calendar timeMerge = Calendar.getInstance();

        cdate.setTime(date);
        timeMerge.setTime(time);

        cdate.set(Calendar.HOUR_OF_DAY, timeMerge.get(Calendar.HOUR_OF_DAY));
        cdate.set(Calendar.MINUTE, timeMerge.get(Calendar.MINUTE));
        cdate.set(Calendar.SECOND, 00);

        return cdate.getTime();
    }
}
