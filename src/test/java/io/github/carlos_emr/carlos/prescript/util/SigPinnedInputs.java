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
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.util.SigOutputFormat.Case;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The fixed set of inputs whose parser outputs are pinned: the validation corpus, every literal
 * direction found in the prescript tests under eight product contexts, and 10,000 generated
 * directions drawn with a fixed seed. The order is the same on every call and every JVM.
 *
 * <p>Reads the corpus CSV itself and uses only the JDK, so the file compiles against the earlier
 * parser that has no {@code prescript.sig} package. The literal lists and grammar branch weights are
 * those of the review harness the plan was measured with.
 *
 * @since 2026-12-20
 */
public final class SigPinnedInputs {

    private static final String CORPUS_RESOURCE = "/prescript/sig/sig-validation-corpus.csv";
    private static final String LITERALS_RESOURCE = "/prescript/sig/pinned/literal-sigs.txt";
    private static final long SEED = 7327L;
    private static final int GRAMMAR_DRAWS = 10_000;

    /** Product contexts {form, dosage, unit} the literal directions are parsed under. */
    private static final String[][] LITERAL_CONTEXTS = {
            {"", "", ""}, {"TABLET", "500.0mg", ""}, {"OPHTHALMIC SOLUTION", "", ""},
            {"CAPSULE", "250.0mg", ""}, {"SUSPENSION", "250.0mg/5.0ml", ""}, {"CREAM", "", "g"},
            {"TABLET", "1000.0iu", ""}, {"TABLET (EXTENDED-RELEASE)", "100.0mg", ""}};

    private static final String[][] GRAMMAR_CONTEXTS = {
            {"", "", ""}, {"TABLET", "500.0mg", ""}, {"OPHTHALMIC SOLUTION", "", ""},
            {"CAPSULE", "250.0mg", ""}, {"SUSPENSION", "250.0mg/5.0ml", ""}, {"CREAM", "", ""},
            {"TABLET", "1000.0iu", ""}, {"SOLUTION", "100.0unit/ml", ""}, {"TABLET", "", ""}};

    private static final String[] METHODS = {"", "Take ", "take ", "Apply ", "Instill ", "Inhale ", "Inject ",
            "Use ", "Insert ", "Give ", "Rub well in ", "Place ", "Chew "};
    private static final String[] DOSES = {"1", "2", "1/2", "0.5", ".5", "1-2", "1 to 2", "1 or 2", "one", "two",
            "1 1/2", "1 and 1/2", "one and a half", "\u00bd", "1\u00bd", "2.5", "10", "1 ou 2", "half", "a half",
            "1,000", "5-10", "0.25", "3/4", "1/2 to 1", "1 - 2", "2 x"};
    private static final String[] UNITS = {"", " tab", " tabs", " tablet", " tablets", " cap", " capsule", " puff",
            " puffs", " drop", " drops", " gtt", " gtts", " mL", "mL", " mg", "mg", " mcg", " g", "g", " units",
            " IU", " unit", " spray", " patch", " supp", " tab.", " vial", " mEq", " international units",
            " sachet", " application"};
    private static final String[] ROUTES = {"", " PO", " po", " p.o.", " SL", " IM", " SC", " OU", " OS", " OD",
            " O.U.", " O.S.", " O.D.", " by mouth", " orally", " TOP.", " topically", " INH", " PR",
            " in each eye", " in both eyes", " in the left eye", " in right eye", " to affected area", " per os",
            " subcut", " IV", " in the affected eye", " into each nostril"};
    private static final String[] FREQS = {"", " BID", " bid", " b.i.d.", " TID", " QID", " OD", " od", " daily",
            " once daily", " twice daily", " twice a day", " three times a day", " 3 times daily", " 2 x daily",
            " QHS", " qhs", " QAM", " q4h", " Q4H", " Q4-6H", " q6h", " q8h", " q12h", " every 4 hours",
            " every 6 hours", " every 4 to 6 hours", " every other day", " weekly", " once weekly", " once a week",
            " twice weekly", " monthly", " Q1Week", " q2week", " every morning", " at bedtime", " every 2 weeks",
            " every 12 hours", " 4 times a day", " q.i.d.", " every day", " once a day", " hourly", " every hour",
            " Q1H", " q3h", " five times daily", " 3x/day", " qd", " every 8 hrs", " every week", " every month",
            " 3 times a week", " once monthly"};
    private static final String[] PRNS = {"", " PRN", " prn", " as needed", " as needed for pain", " if needed",
            " when needed", " p.r.n."};
    private static final String[] DURATIONS = {"", " x 7 days", " x7d", " x 7d", " for 7 days", " for 2 weeks",
            " x 2 wks", " x 1 month", " for 3 months", " x 10 days", " 5/7", " x 5/7", " for 2/52", " x 3/12",
            " for 1 week", " x 30 days", " x 14 days", " x 6 weeks", " for 10 days then stop", " for seven days",
            " x 1 wk", " x 90 d", " x 3 mo", " until finished", " for 5 days only", " x 0 days", " x 1.5 weeks",
            " x 7 day", " x 2 w", " x 1 m", " for 28 days", " x 3 days", " for 1 day"};
    private static final String[] TAILS = {"", ".", " with food", ", take with food", ". Take with food.",
            " Dispense 30 tablets", ". Dispense 14 tablets.", " (max 8 tablets per day)",
            ". Maximum 4 tablets per day.", ". Do not exceed 8 per 24 hours", ". Hold if SBP < 100",
            ", hold if HR < 60", ". Check BP weekly", ", check INR in 3 days", " then 1 tab daily x 7 days",
            " then stop", ", then 2 tabs OD x 5 days", " then 1 drop BID x 7 days",
            " followed by 1 tab daily for 7 days", ". Skip the missed dose", ". Do not double the dose",
            " Qty: 30", " mitte 30", " #30", " (total 28 drops)", " (28 drops)",
            ". Use 1 strip to test blood glucose daily", " if INR > 3", " unless SBP > 180",
            ". Increase to 2 tabs if needed", " or as directed", " on Mondays",
            " on Monday, Wednesday and Friday", " 5 days/week", " 5 days on 2 days off", " for pain",
            " between 8 AM and 8 PM", " while awake", " before meals", " 30 minutes before breakfast",
            " until 2026-12-31", " starting 2026-12-01", ". Refill x 2", ", no repeats", " (1000 mg)",
            " (= 2 tabs)", " up to 4 times daily", " not to exceed 3 g/day", "\nDispense 30 tabs",
            "; then reassess", " alternate days", " every other week x 8 weeks"};
    private static final String[] GRAMMAR_UNIT_NAMES = {"bottle", "mL", "tabs", "days", "box", "g"};
    private static final String[] GRAMMAR_QUANTITIES_WITH_NAME = {"1", "30", "2.5"};
    private static final String[] GRAMMAR_QUANTITIES = {"30", "60", "1", "100", "0", "2.5", "1e5", "abc", "30 tabs"};
    private static final String[] GRAMMAR_ROUTE_FIELDS = {"PO", "OU", "TOP.", "SC"};

    private SigPinnedInputs() {
    }

    /**
     * Every pinned input in a fixed order, duplicates dropped with the first kept.
     *
     * @return the inputs: corpus rows, then literal directions in their contexts, then generated ones
     */
    public static List<Case> all() {
        Set<Case> seen = new LinkedHashSet<>();
        addCorpus(seen);
        addLiterals(seen);
        addGrammar(seen);
        return new ArrayList<>(seen);
    }

    private static void addCorpus(Set<Case> out) {
        for (String line : readLines(CORPUS_RESOURCE)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\\|", -1);
            if (f.length < 6) {
                continue;
            }
            add(out, f[1], f[2], f[3], f[4], f[5], "", "", false);
        }
    }

    private static void addLiterals(Set<Case> out) {
        List<String> sigs = new ArrayList<>();
        for (String line : readLines(LITERALS_RESOURCE)) {
            // The file stores a newline or tab inside a direction as a two-character escape.
            sigs.add(line.replace("\\n", "\n").replace("\\t", "\t"));
        }
        for (String sig : sigs) {
            for (String[] ctx : LITERAL_CONTEXTS) {
                add(out, sig, ctx[0], ctx[1], ctx[2], "", "", "", false);
            }
            add(out, sig, "TABLET", "500.0mg", "", "bottle", "1", "", false);
            add(out, sig, "", "", "", "", "30", "", false);
            add(out, sig, "", "", "", "", "", "", true);
        }
    }

    private static void addGrammar(Set<Case> out) {
        Random random = new Random(SEED);
        for (int i = 0; i < GRAMMAR_DRAWS; i++) {
            double order = random.nextDouble();
            String m = pick(random, METHODS);
            String d = pick(random, DOSES);
            String u = pick(random, UNITS);
            String r = pick(random, ROUTES);
            String f = pick(random, FREQS);
            String p = random.nextDouble() < 0.25 ? pick(random, PRNS) : "";
            String du = random.nextDouble() < 0.75 ? pick(random, DURATIONS) : "";
            String t = random.nextDouble() < 0.45 ? pick(random, TAILS) : "";
            String s;
            if (order < 0.75) {
                s = m + d + u + r + f + p + du + t;
            } else if (order < 0.85) {
                s = m + d + u + f + r + p + du + t;
            } else if (order < 0.93) {
                s = m + d + u + r + du + f + p + t;
            } else {
                s = d + u + r + f + du + " " + pick(random, TAILS).strip() + t;
            }
            String[] ctx = GRAMMAR_CONTEXTS[random.nextInt(GRAMMAR_CONTEXTS.length)];
            double extra = random.nextDouble();
            if (extra < 0.06) {
                add(out, s, ctx[0], ctx[1], ctx[2], pick(random, GRAMMAR_UNIT_NAMES),
                        pick(random, GRAMMAR_QUANTITIES_WITH_NAME), "", false);
            } else if (extra < 0.12) {
                add(out, s, ctx[0], ctx[1], ctx[2], "", pick(random, GRAMMAR_QUANTITIES), "", false);
            } else if (extra < 0.15) {
                add(out, s, ctx[0], ctx[1], ctx[2], "", "", "", true);
            } else if (extra < 0.2) {
                add(out, s, ctx[0], ctx[1], ctx[2], "", "", pick(random, GRAMMAR_ROUTE_FIELDS), false);
            } else {
                add(out, s, ctx[0], ctx[1], ctx[2], "", "", "", false);
            }
        }
    }

    private static void add(Set<Case> out, String sig, String form, String dosage, String unit,
                            String unitName, String quantity, String route, boolean customNote) {
        if (sig.isBlank()) {
            return;
        }
        out.add(new Case(sig.replace("\t", " "), form, dosage, unit, unitName, quantity, route, customNote));
    }

    private static String pick(Random random, String[] values) {
        return values[random.nextInt(values.length)];
    }

    private static List<String> readLines(String resource) {
        try (InputStream in = SigPinnedInputs.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing test resource " + resource);
            }
            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    lines.add(line);
                }
            }
            return lines;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
