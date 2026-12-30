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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * French words of directions and the English words the grammar reads them as.
 *
 * <p>The words are read only in a direction that holds a word that is clearly French, because many
 * short ones mean something else in English: {@code ou} is both eyes, {@code au} both ears and
 * {@code six} a number in either language.
 *
 * <p>The tables hold the common words of dosing and no more. In a French direction {@link SigPhraseParser} therefore
 * gives no quantity as soon as one word is missing from them. The words that change a dose are among the
 * {@link #MARKERS} although they have no translation: they make the direction French, and so leave it blank.
 *
 * @since 2026-12-22
 */
final class FrenchWords {

    /** Words that make a direction French; none of them is an English direction word. */
    private static final Set<String> MARKERS = Set.of("jour", "jours", "fois", "prendre", "prenez",
            "prends", "g\u00e9lule",
            "g\u00e9lules", "gelule", "gelules", "comprim\u00e9", "comprim\u00e9s", "comprime", "comprimes", "pendant",
            "goutte", "gouttes", "matin", "soir", "soirs", "semaine", "semaines", "sem", "mois", "besoin", "appliquer",
            "appliquez", "coucher", "bouff\u00e9e", "bouff\u00e9es", "jrs", "puis", "heures", "avant", "chaque", "dans",
            "souper", "d\u00eener", "d\u00e9jeuner", "servir", "remettre", "timbre", "timbres", "suppositoire",
            "suppositoires", "naus\u00e9e", "naus\u00e9es", "douleur", "douleurs", "ensuite", "th\u00e9",
            "cuill\u00e8re", "cuill\u00e8res", "cuiller\u00e9e", "cuiller\u00e9es", "qt\u00e9", "quantit\u00e9",
            "\u00e0", "nuit", "nuits", "retirer", "retirez", "enlever", "enlevez",
            "ans", "ann\u00e9e", "ann\u00e9es", "toutes", "tous", "selon", "jusqu'\u00e0", "jusqu'a", "jusqu'au",
            "aux", "augmenter", "augmentez", "diminuer", "diminuez", "r\u00e9duire", "reduire", "doubler", "doublez",
            "ajuster", "ajustez", "titrer", "cesser", "cessez", "arr\u00eater", "arr\u00eatez", "arreter",
            "renouveler", "renouvelez", "r\u00e9p\u00e9ter", "r\u00e9p\u00e9tez", "repeter", "commencer",
            "commencez", "d\u00e9buter", "debuter", "deux", "trois", "quatre", "cinq", "huit", "neuf", "douze",
            "quinze", "vingt", "trente", "sauf", "seulement", "jamais", "interdit", "interdite", "interdiction",
            "\u00e9viter", "eviter", "\u00e9vitez", "evitez", "suspendre", "suspendez", "supprimer", "supprimez",
            "proscrire", "proscrit", "proscrite", "contre", "interrompre", "interrompez", "interrompu", "interrompue",
            "arr\u00eat\u00e9", "arr\u00eat\u00e9e", "arrete", "arretee",
            "contre-indiqu\u00e9", "contre-indiqu\u00e9e", "contre-indique", "contre-indiquee",
            "maintenant", "aujourd'hui", "yeux", "oeil", "\u0153il", "repas", "apr\u00e8s", "avec", "lundi", "mardi",
            "mercredi", "jeudi", "vendredi", "samedi", "dimanche");

    /** Codes between which {@code \u00e0} is a range: {@code DIE \u00e0 BID}. */
    private static final String[] CODES = {"die", "od", "bid", "tid", "qid"};

    /** What the prescriber said, after {@code selon}. */
    private static final String[] ADVICE = {"avis", "indication", "indications", "directives", "prescription"};

    private static final Map<String, String> ENGLISH = buildEnglish();

    private static final Map<String, Integer> NUMBERS = Map.ofEntries(Map.entry("un", 1), Map.entry("une", 1),
            Map.entry("deux", 2), Map.entry("trois", 3), Map.entry("quatre", 4),
            Map.entry("cinq", 5), Map.entry("six", 6),
            Map.entry("sept", 7), Map.entry("huit", 8), Map.entry("neuf", 9), Map.entry("dix", 10),
            Map.entry("onze", 11),
            Map.entry("douze", 12), Map.entry("quatorze", 14), Map.entry("quinze", 15), Map.entry("vingt", 20),
            Map.entry("trente", 30));

    private FrenchWords() {
    }

    private static Map<String, String> buildEnglish() {
        Map<String, String> map = new HashMap<>();
        read(map, "tablet", "comprim\u00e9 comprim\u00e9s comprime comprimes co");
        read(map, "capsule", "g\u00e9lule g\u00e9lules gelule gelules");
        read(map, "drops", "goutte gouttes");
        read(map, "puffs", "bouff\u00e9e bouff\u00e9es inhalations");
        read(map, "sprays", "pulv\u00e9risation pulv\u00e9risations vaporisation vaporisations");
        read(map, "patch", "timbre timbres");
        read(map, "suppository", "suppositoire suppositoires");
        read(map, "mg", "milligramme milligrammes");
        read(map, "mcg", "microgramme microgrammes");
        read(map, "g", "gramme grammes");
        read(map, "units", "unit\u00e9 unit\u00e9s");
        read(map, "%", "pourcent");
        read(map, "times", "fois");
        read(map, "per", "par");
        read(map, "day", "jour jr journ\u00e9e");
        read(map, "days", "jours jrs jous j");
        read(map, "first", "premier premi\u00e8re");
        read(map, "week", "semaine");
        read(map, "weeks", "semaines sem");
        read(map, "month", "mois");
        read(map, "year", "an ann\u00e9e");
        read(map, "years", "ans ann\u00e9es");
        read(map, "hour", "heure");
        read(map, "hours", "heures");
        read(map, "for", "pendant pendent durant pour");
        read(map, "take", "prendre prenez prends");
        read(map, "give", "donner donnez administrer administrez");
        read(map, "apply", "appliquer appliquez");
        read(map, "instill", "instiller mettre");
        read(map, "inhale", "inhaler");
        read(map, "remove", "retirer retirez enlever enlevez");
        read(map, "morning", "matin");
        read(map, "noon", "midi");
        read(map, "evening", "soir soirs");
        read(map, "night", "nuit");
        read(map, "nights", "nuits");
        read(map, "bedtime", "coucher couch\u00e9");
        read(map, "meals", "repas");
        read(map, "breakfast", "d\u00e9jeuner");
        read(map, "lunch", "d\u00eener");
        read(map, "supper", "souper");
        read(map, "another", "encore");
        read(map, "except", "sauf");
        read(map, "today", "aujourd'hui");
        read(map, "now", "maintenant");
        read(map, "stat", "imm\u00e9diatement immediatement");
        read(map, "dispense", "servir remettre");
        read(map, "refills", "renouvelable renouvelables renouvellement renouvellements");
        read(map, "no", "sans aucun");
        read(map, "ring", "anneau");
        read(map, "rectally", "intrarectal");
        read(map, "regularly", "r\u00e9gulier r\u00e9guli\u00e8rement");
        read(map, "witnessed", "supervis\u00e9e supervis\u00e9");
        read(map, "every", "aux tous toutes");
        read(map, "before", "avant");
        read(map, "after", "apr\u00e8s apres");
        read(map, "in", "dans en");
        read(map, "at", "au \u00e0");
        read(map, "the", "le la les l");
        read(map, "of", "de du des");
        read(map, "with", "avec");
        read(map, "if", "si");
        read(map, "then", "puis ensuite");
        read(map, "and", "et");
        read(map, "or", "ou");
        read(map, "half", "demi demie");
        read(map, "mouth", "bouche");
        read(map, "eye", "oeil \u0153il l'oeil l'\u0153il");
        read(map, "eyes", "yeux");
        read(map, "needed", "besoin");
        read(map, "each", "chaque");
        read(map, "nostril", "narine");
        read(map, "nostrils", "narines");
        read(map, "ear", "oreille l'oreille");
        read(map, "ears", "oreilles");
        read(map, "only", "seulement");
        read(map, "wean", "sevrage");
        read(map, "gradually", "progressif progressivement graduellement");
        read(map, "monday", "lundi lundis lun");
        read(map, "tuesday", "mardi mardis mar");
        read(map, "wednesday", "mercredi mercredis mer");
        read(map, "thursday", "jeudi jeudis jeu");
        read(map, "friday", "vendredi vendredis ven");
        read(map, "saturday", "samedi samedis sam");
        read(map, "sunday", "dimanche dimanches dim");
        read(map, "release", "lib\u00e9ration");
        read(map, "extended", "prolong\u00e9e prolong\u00e9");
        read(map, "continue", "continuer continuez");
        read(map, "treatment", "traitement");
        read(map, "fasting", "jeun jeune");
        read(map, "same", "m\u00eame");
        read(map, "single", "seule seul");
        read(map, "dose", "prise dose");
        read(map, "doses", "prises doses");
        read(map, "chew", "m\u00e2cher croquer");
        read(map, "swallow", "avaler");
        read(map, "do", "ne");
        read(map, "not", "pas");
        read(map, "stop", "arr\u00eat arret arr\u00eater arreter arr\u00eatez arretez cesser cessez");
        read(map, "glass", "verre verres");
        read(map, "water", "eau d'eau l'eau");
        read(map, "juice", "jus");
        read(map, "milk", "lait");
        read(map, "qty", "qt\u00e9 qte quantit\u00e9 quantite");
        read(map, "pregnant", "enceinte");
        read(map, "skin", "peau");
        read(map, "pain", "douleur douleurs");
        read(map, "nausea", "naus\u00e9e naus\u00e9es nausee nausees");
        read(map, "fever", "fi\u00e8vre fievre");
        read(map, "cough", "toux");
        read(map, "food", "nourriture");
        read(map, "right", "droit droite");
        read(map, "left", "gauche");
        read(map, "consecutive", "cons\u00e9cutifs cons\u00e9cutives");
        return Map.copyOf(map);
    }

    private static void read(Map<String, String> target, String english, String french) {
        for (String word : french.split(" ")) {
            target.put(word, english);
        }
    }

    /**
     * Whether any word of a direction is clearly French. {@code An} is, when no other word follows it, as in
     * {@code x 1 an}.
     *
     * @param words List of String lower-case words and signs of the direction
     * @return boolean {@code true} when the direction is read as French
     */
    static boolean appearIn(List<String> words) {
        for (int i = 0; i < words.size(); i++) {
            String prev = i > 0 ? words.get(i - 1) : "";
            String next = i + 1 < words.size() ? words.get(i + 1) : "";
            boolean year = words.get(i).equals("an")
                    && (prev.equals("1") || prev.equals("un") || prev.equals("par") || prev.equals("/"))
                    && (next.isEmpty() || !Character.isLetterOrDigit(next.charAt(0)));
            boolean days = i > 0 && words.get(i).equals("j") && Character.isDigit(prev.charAt(0));      // "10j"
            if (year || days || MARKERS.contains(words.get(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a word may be a French word of dosing: {@code le lundi}, {@code deux fois}.
     *
     * @param word String lower-case word
     * @return boolean {@code true} when it is in one of the tables of this class
     */
    static boolean isDosing(String word) {
        return word.equals("non") || MARKERS.contains(word) || NUMBERS.containsKey(word) || ENGLISH.containsKey(word);
    }

    /**
     * The English spelling of a French word. A few words depend on what stands beside them: {@code \u00e0} is "at" in
     * {@code \u00e0 8 h} and "to" in {@code 1 \u00e0 2 comprim\u00e9s}, and {@code le} is "on" in {@code le vendredi}.
     *
     * @param tokens SigTokens the direction before translation
     * @param i      int position
     * @return String the English word, or the word itself when it is not in the table
     */
    static String toEnglish(SigTokens tokens, int i) {
        String word = tokens.at(i).word();
        boolean range = word.equals("\u00e0") && (isNumber(tokens.at(i - 1)) && isNumber(tokens.at(i + 1))
                || tokens.is(i - 1, CODES) && tokens.is(i + 1, CODES));
        if (range) {
            return "to";
        }
        if (tokens.is(i, "le", "les") && SigVocabulary.WEEKDAYS.containsKey(inEnglish(tokens.at(i + 1).word()))) {
            return "on";
        }
        if (tokens.is(i + 1, "jour") && tokens.is(i - 1, "le", "du")) {
            return dayOrdinal(word);
        }
        if (word.equals("partir") && tokens.is(i - 1, "à") && tokens.is(i + 1, "du")
                && !dayOrdinal(tokens.at(i + 2).word()).equals(tokens.at(i + 2).word()) && tokens.is(i + 3, "jour")) {
            return "starting";
        }
        if (word.equals("inclus") && tokens.is(i - 2, "jour") && tokens.isNumber(i - 1)) {
            return "inclusive";
        }
        if (word.equals("commencer") && tokens.is(i + 1, "le") && tokens.is(i + 2, "traitement")
                && tokens.is(i + 3, "puis")) {
            return "begin";
        }
        if (tokens.is(i, "symptômes", "symptomes") && tokens.is(i - 1, "sans") && tokens.is(i - 2, "même", "meme")) {
            return "symptoms";
        }
        if (word.equals("renouveler") && tokens.is(i - 1, "à")
                && (tokens.is(i + 1, "dans") || tokens.is(i - 2, "mois") && tokens.is(i + 2, "fois"))) {
            return "renew";
        }
        if (word.equals("tout") && tokens.is(i + 1, "le") && tokens.is(i + 2, "traitement")) {
            return "all";
        }
        if (word.equals("non") && tokens.is(i + 1, "renouvelable", "renouvelables")) {
            return "no";                                                           // "no refills"
        }
        // "7j" can make an English direction French. Keep the side in "L eye" and "L & R eyes".
        if (word.equals("l")) {
            int next = tokens.is(i + 1, ".") ? i + 2 : i + 1;
            boolean paired = tokens.is(next, "and", "et", "&", "+", "/", "or", "ou")
                    && tokens.is(next + 1, "r", "rt", "right");
            if (paired || tokens.is(next, "eye", "eyes", "ear", "ears", "nostril", "nostrils")) {
                return word;
            }
        }
        int organ = tokens.is(i + 1, "deux", "2") ? i + 2 : i + 1;
        if (word.equals("aux") && tokens.is(organ, "yeux", "oreilles", "narines")) {
            return "in";                                                           // "aux deux yeux"
        }
        if (word.equals("soirs") && isNumber(tokens.at(i - 1))) {
            return "nights";                                                       // "x 3 soirs"
        }
        if (word.equals("selon") && tokens.is(i + 1, ADVICE)) {
            return "as";                                                           // "ou selon avis": as directed
        }
        if (tokens.is(i, ADVICE) && tokens.is(i - 1, "selon")) {
            return "directed";
        }
        if (word.equals("plus") && tokens.is(i - 1, "ou", "et")) {
            return "more";                                                         // "10 jours ou plus"
        }
        if (tokens.is(i, "pendant", "durant", "dans") && tokens.is(i + 1, "la", "le")
                && tokens.is(i + 2, "journ\u00e9e", "journee", "jour")) {
            return "during";                                                       // "aux 2 heures durant le jour"
        }
        return isBothEyes(tokens, i) || isBothEars(tokens, i) ? word : inEnglish(word);
    }

    private static String dayOrdinal(String word) {
        return switch (word) {
            case "deuxième", "deuxieme" -> "second";
            case "troisième", "troisieme" -> "third";
            case "quatrième", "quatrieme" -> "fourth";
            case "cinquième", "cinquieme" -> "fifth";
            default -> inEnglish(word);
        };
    }

    /** {@code 1 goutte OU BID}, {@code BID OU x 7 jours}: here {@code ou} stands between no two choices. */
    private static boolean isBothEyes(SigTokens tokens, int i) {
        if (!tokens.is(i, "ou")) {
            return false;
        }
        SigToken next = tokens.at(i + 1);
        boolean choice = next.isWord() && !next.is("x", "pendant", "durant", "pour") || isNumber(next);
        boolean times = tokens.is(i + 2, "fois")
                || tokens.is(i + 2, "x") && tokens.is(i + 3, "/", "par", "jour", "jr", "die"); // "OU 2 fois par jour"
        boolean drops = isDropUnit(tokens.at(i - 1)) && (!isNumber(next) || times);
        return !choice || drops || isNumber(next) && startsDropDose(tokens, i);
    }

    private static boolean isDropUnit(SigToken token) {
        DoseUnit.Written unit = DoseUnit.of(inEnglish(token.word()));
        return unit != null && unit.unit() == DoseUnit.DROP;
    }

    /** A strength may precede "OU 1 goutte", but in "1 ou 2 gouttes" the first number is a dose. */
    private static boolean startsDropDose(SigTokens tokens, int i) {
        boolean range = tokens.is(i + 2, "-", "\u00e0", "ou", "to") && isNumber(tokens.at(i + 3));
        if (!isDropUnit(tokens.at(i + (range ? 4 : 2)))) {
            return false;
        }
        SigToken before = tokens.at(i - 1);
        String word = inEnglish(before.word());
        boolean name = before.isWord() && !isDosing(before.word()) && !SigVocabulary.hasMeaning(word);
        boolean concentration = word.equals("ml") && (tokens.is(i - 2, "/")
                || tokens.isNumber(i - 2) && tokens.is(i - 3, "/"));
        return i == tokens.clauseStart(i) || SigVocabulary.METHODS.contains(word) || word.equals("then")
                || name || concentration || DoseUnit.isStrengthUnitText(word);
    }

    /**
     * {@code 4 gouttes AU BID}: the French {@code au} has the name of a time or a place behind it. In {@code au 4
     * heures} it may be a slip for {@code aux}, so there it is not read as "at".
     */
    private static boolean isBothEars(SigTokens tokens, int i) {
        SigToken next = tokens.at(i + 1);
        return tokens.is(i, "au") && (!next.isWord() || isNumber(next) || next.is(CODES)
                || next.is("q", "hs", "qhs", "prn", "x", "pendant", "durant", "pour"));
    }

    private static String inEnglish(String word) {
        return ENGLISH.getOrDefault(word, word);
    }

    private static boolean isNumber(SigToken token) {
        return token.isNumber() || NUMBERS.containsKey(token.word());
    }

    /**
     * Reads {@code un jour sur deux} and {@code 1 jour sur 2} before individual numbers are translated.
     * Leave numeric times such as {@code 1 soir sur 2} for review. Folding them into QOD would lose the time
     * and might hide a conflict with a morning dose.
     *
     * @param tokens SigTokens the direction before translation
     * @param i      int position
     * @return int the position after the phrase, or {@code i} when there is none
     */
    static int everyOtherDay(SigTokens tokens, int i) {
        if (!tokens.is(i + 2, "sur") || !tokens.is(i + 3, "deux", "2")) {
            return i;
        }
        boolean written = tokens.is(i, "un", "une") && tokens.is(i + 1, "jour", "soir", "matin", "nuit");
        boolean numeric = tokens.is(i, "1") && tokens.is(i + 1, "jour");
        if (!written && !numeric) {
            return i;
        }
        // The 1 in "2,1" and the 2 in "2 à 3 semaines" belong to a larger expression.
        return joinedNumbers(tokens, i - 1) || joinedNumbers(tokens, i + 4) ? i : i + 4;
    }

    private static boolean joinedNumbers(SigTokens tokens, int separator) {
        return tokens.is(separator, ",", "/", "-", ":", "+", ".", "\u00e0", "a", "ou", "to")
                && isNumber(tokens.at(separator - 1)) && isNumber(tokens.at(separator + 1));
    }

    /**
     * Reads {@code au besoin}, {@code si besoin} and {@code en cas de besoin}: as needed.
     *
     * @param tokens SigTokens the direction before translation
     * @param i      int position
     * @return int the position after the phrase, or {@code i} when there is none
     */
    static int asNeeded(SigTokens tokens, int i) {
        int need = tokens.is(i, "en") && tokens.is(i + 1, "cas") && tokens.is(i + 2, "de") ? i + 3
                : tokens.is(i, "au", "si") ? i + 1 : i;
        return need > i && tokens.is(need, "besoin", "n\u00e9cessaire", "necessaire") ? need + 1 : i;
    }

    /**
     * Finds the end of a number in words: {@code trois}, {@code vingt-huit}, {@code trente et un}.
     *
     * @param tokens SigTokens the direction before translation
     * @param i      int position
     * @return int the position after the number, or {@code i} when there is none
     */
    static int number(SigTokens tokens, int i) {
        Integer first = NUMBERS.get(tokens.at(i).word());
        if (first == null) {
            return i;
        }
        // Keep "quatre-vingt*" (80..99) fail-closed as one unreadable token rather than splitting into "4 - 20".
        int afterQuatre = tokens.is(i + 1, "-") ? i + 2 : i + 1;
        if (first == 4 && tokens.is(afterQuatre, "vingt", "vingts")) {
            int end = afterQuatre + 1;
            while (true) {
                int candidate = tokens.skip(end, "-", "et");
                if (NUMBERS.containsKey(tokens.at(candidate).word())) {
                    end = candidate + 1;
                } else {
                    return end;
                }
            }
        }
        int sep = i + 1;
        boolean hyphen = tokens.is(sep, "-");
        boolean et = tokens.is(sep, "et");
        int nextWord = hyphen || et ? sep + 1 : sep;
        if (hyphen && tokens.is(nextWord, "et") && tokens.is(nextWord + 1, "-")) {
            et = true;
            nextWord += 2;
        }
        Integer second = NUMBERS.get(tokens.at(nextWord).word());
        if (second == null || second >= 10) {
            return i + 1;
        }
        boolean validTeen = first == 10 && !et && second > 6;
        boolean validTens = (first == 20 || first == 30) && (!et || second == 1);
        return validTeen || validTens ? nextWord + 1 : i + 1;
    }

    /**
     * The value of a number in words. Of the longer ones only those from 17 to 39 are read, such as
     * {@code vingt-huit}.
     *
     * @param tokens SigTokens the direction before translation
     * @param i      int position of the first word
     * @param next   int position after the last one
     * @return int the value, or 0 when it is not read
     */
    static int valueOf(SigTokens tokens, int i, int next) {
        int first = NUMBERS.get(tokens.at(i).word());
        if (next == i + 1) {
            return first;
        }
        Integer last = NUMBERS.get(tokens.at(next - 1).word());
        if (last == null) {
            return 0;
        }
        boolean two = next <= i + 5 && last < 10 && (first == 10 ? last > 6 : first == 20 || first == 30);
        return two ? first + last : 0;
    }

    /**
     * Reads the names of the two spoons: {@code cuill\u00e8re \u00e0 th\u00e9}, {@code c. \u00e0 soupe}.
     *
     * @param tokens SigTokens the words as written
     * @param i      int position
     * @return int the position after the name, whose last word says which spoon it is, or {@code i}
     */
    static int spoon(SigTokens tokens, int i) {
        boolean named = tokens.is(i, "c", "cuill\u00e8re", "cuill\u00e8res", "cuillere", "cuilleres", "cuiller\u00e9e",
                "cuiller\u00e9es");
        int of = tokens.skip(i + 1, ".");
        boolean spoon = named && tokens.is(of, "\u00e0", "a")
                && tokens.is(of + 1, "th\u00e9", "the", "soupe", "table");
        return spoon ? of + 2 : i;
    }
}
