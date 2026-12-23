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
            "cuill\u00e8re", "cuill\u00e8res", "cuiller\u00e9e", "cuiller\u00e9es", "qt\u00e9", "quantit\u00e9");

    /** Codes between which {@code \u00e0} is a range: {@code DIE \u00e0 BID}. */
    private static final String[] CODES = {"die", "od", "bid", "tid", "qid"};

    private static final Map<String, String> ENGLISH = new HashMap<>();

    private static final Map<String, Integer> NUMBERS = Map.ofEntries(Map.entry("un", 1), Map.entry("une", 1),
            Map.entry("deux", 2), Map.entry("trois", 3), Map.entry("quatre", 4),
            Map.entry("cinq", 5), Map.entry("six", 6),
            Map.entry("sept", 7), Map.entry("huit", 8), Map.entry("neuf", 9), Map.entry("dix", 10),
            Map.entry("onze", 11),
            Map.entry("douze", 12), Map.entry("quatorze", 14), Map.entry("quinze", 15), Map.entry("vingt", 20),
            Map.entry("trente", 30));

    static {
        read("tablet", "comprim\u00e9 comprim\u00e9s comprime comprimes co");
        read("capsule", "g\u00e9lule g\u00e9lules gelule gelules");
        read("drops", "goutte gouttes");
        read("puffs", "bouff\u00e9e bouff\u00e9es inhalations");
        read("sprays", "pulv\u00e9risation pulv\u00e9risations vaporisation vaporisations");
        read("patch", "timbre timbres");
        read("suppository", "suppositoire suppositoires");
        read("mg", "milligramme milligrammes");
        read("mcg", "microgramme microgrammes");
        read("g", "gramme grammes");
        read("units", "unit\u00e9 unit\u00e9s");
        read("%", "pourcent");
        read("times", "fois");
        read("per", "par");
        read("day", "jour jr journ\u00e9e");
        read("days", "jours jrs jous");
        read("first", "premier premi\u00e8re");
        read("week", "semaine");
        read("weeks", "semaines sem");
        read("month", "mois");
        read("hour", "heure");
        read("hours", "heures");
        read("for", "pendant pendent durant pour");
        read("take", "prendre prenez prends");
        read("apply", "appliquer appliquez");
        read("instill", "instiller mettre");
        read("inhale", "inhaler");
        read("morning", "matin");
        read("noon", "midi");
        read("evening", "soir soirs");
        read("night", "nuit");
        read("nights", "nuits");
        read("bedtime", "coucher couch\u00e9");
        read("meals", "repas");
        read("breakfast", "d\u00e9jeuner");
        read("lunch", "d\u00eener");
        read("supper", "souper");
        read("another", "encore");
        read("except", "sauf");
        read("today", "aujourd'hui");
        read("now", "maintenant");
        read("stat", "imm\u00e9diatement immediatement");
        read("dispense", "servir remettre");
        read("refills", "renouvelable renouvelables renouvellement renouvellements");
        read("no", "sans aucun");
        read("ring", "anneau");
        read("rectally", "intrarectal");
        read("regularly", "r\u00e9gulier r\u00e9guli\u00e8rement");
        read("witnessed", "supervis\u00e9e supervis\u00e9");
        read("every", "aux tous toutes");
        read("before", "avant");
        read("after", "apr\u00e8s apres");
        read("in", "dans en");
        read("at", "au \u00e0");
        read("the", "le la les l");
        read("of", "de du des");
        read("with", "avec");
        read("if", "si");
        read("then", "puis ensuite");
        read("and", "et");
        read("or", "ou");
        read("half", "demi demie");
        read("mouth", "bouche");
        read("eye", "oeil \u0153il");
        read("eyes", "yeux");
        read("needed", "besoin");
        read("each", "chaque");
        read("nostril", "narine");
        read("nostrils", "narines");
        read("ear", "oreille");
        read("ears", "oreilles");
        read("only", "seulement");
        read("wean", "sevrage");
        read("gradually", "progressif progressivement graduellement");
        read("monday", "lundi lundis lun");
        read("tuesday", "mardi mardis mar");
        read("wednesday", "mercredi mercredis mer");
        read("thursday", "jeudi jeudis jeu");
        read("friday", "vendredi vendredis ven");
        read("saturday", "samedi samedis sam");
        read("sunday", "dimanche dimanches dim");
        read("release", "lib\u00e9ration");
        read("extended", "prolong\u00e9e prolong\u00e9");
        read("continue", "continuer continuez");
        read("treatment", "traitement");
        read("fasting", "jeun jeune");
        read("same", "m\u00eame");
        read("single", "seule seul");
        read("dose", "prise dose");
        read("doses", "prises doses");
        read("chew", "m\u00e2cher croquer");
        read("swallow", "avaler");
        read("do", "ne");
        read("not", "pas");
        read("stop", "arr\u00eat arret arr\u00eater arreter arr\u00eatez arretez cesser cessez");
        read("glass", "verre verres");
        read("water", "eau d'eau l'eau");
        read("juice", "jus");
        read("milk", "lait");
        read("qty", "qt\u00e9 qte quantit\u00e9 quantite");
        read("pregnant", "enceinte");
        read("skin", "peau");
        read("pain", "douleur douleurs");
    }

    private FrenchWords() {
    }

    private static void read(String english, String french) {
        for (String word : french.split(" ")) {
            ENGLISH.put(word, english);
        }
    }

    /**
     * Whether any word of a direction is clearly French.
     *
     * @param words List of String lower-case words of the direction
     * @return boolean {@code true} when the direction is read as French
     */
    static boolean appearIn(List<String> words) {
        for (String word : words) {
            if (MARKERS.contains(word)) {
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
        return MARKERS.contains(word) || NUMBERS.containsKey(word) || ENGLISH.containsKey(word);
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
        if (word.equals("non") && tokens.is(i + 1, "renouvelable", "renouvelables")) {
            return "no";                                                           // "no refills"
        }
        if (word.equals("soirs") && isNumber(tokens.at(i - 1))) {
            return "nights";                                                       // "x 3 soirs"
        }
        return inEnglish(word);
    }

    private static String inEnglish(String word) {
        return ENGLISH.getOrDefault(word, word);
    }

    private static boolean isNumber(SigToken token) {
        return token.isNumber() || NUMBERS.containsKey(token.word());
    }

    /**
     * Reads {@code un jour sur deux}: every other day.
     *
     * @param tokens SigTokens the direction before translation
     * @param i      int position
     * @return int the position after the phrase, or {@code i} when there is none
     */
    static int everyOtherDay(SigTokens tokens, int i) {
        boolean one = tokens.is(i, "un", "une") || tokens.at(i).wholeValue() == 1;
        boolean two = tokens.is(i + 3, "deux") || tokens.at(i + 3).wholeValue() == 2;
        return one && two && tokens.is(i + 1, "jour", "soir", "matin", "nuit") && tokens.is(i + 2, "sur") ? i + 4 : i;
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
     * The value of a French number word.
     *
     * @param word String lower-case word
     * @return Integer the value, or {@code null} when the word is not a number
     */
    static Integer numberOf(String word) {
        return NUMBERS.get(word);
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
