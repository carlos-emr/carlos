// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

package io.github.carlos_emr.carlos.prescript.sig;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Exact product headings from the release's DrugRef snapshot. The build supplies a single ingredient
 * code only where the catalogue consistently identifies it. Unknown names supply no evidence.
 * No direction or patient data leaves the parser.
 */
final class ProductCatalogue {
    // Common salt, mineral and formulation words may qualify another product, e.g. rosuvastatin calcium.
    private static final Set<String> QUALIFIERS = Set.of("air", "calcium", "potassium", "sodium", "magnesium",
            "water", "iron", "zinc", "chloride", "phosphate", "hydrochloride", "sulfate", "sulphate");
    private static final Map<String, Ingredient> IDENTITIES = load();
    private static final int MAX_WORDS = 4;

    private ProductCatalogue() {
    }

    private record Ingredient(String code, String stem) {
        boolean conflictsWith(Ingredient other) {
            return !code.equals(other.code) && !stem.equals(other.stem);
        }
    }

    private static Map<String, Ingredient> load() {
        Map<String, Ingredient> names = new HashMap<>();
        try (var input = ProductCatalogue.class.getResourceAsStream("/prescript/sig/drugref-names.tsv")) {
            if (input == null) {
                throw new IOException("Missing DrugRef name index");
            }
            var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null;) {
                int first = line.indexOf('\t');
                int last = line.lastIndexOf('\t');
                if (first <= 0 || last <= first + 1 || last == line.length() - 1
                        || line.indexOf('\t', first + 1) != last) {
                    throw new IOException("Invalid DrugRef name index");
                }
                names.put(line.substring(0, first),
                        new Ingredient(line.substring(first + 1, last), line.substring(last + 1)));
            }
            if (names.isEmpty()) {
                throw new IOException("Empty DrugRef name index");
            }
        } catch (IOException e) {
            System.getLogger(ProductCatalogue.class.getName()).log(System.Logger.Level.ERROR,
                    "Cannot check product names. Directions require manual review.", e);
            return Map.of();
        }
        // Preserve the reviewed French spellings and the foreign brand absent from the Canadian snapshot.
        names.putIfAbsent("molsidomine", new Ingredient("molsidomine", "molsidomine"));
        names.putIfAbsent("corvasal", names.get("molsidomine"));
        Map.of("perindopril", "coversyl", "périndopril", "coversyl", "metformine", "metformin",
                "atorvastatine", "atorvastatin").forEach((alias, name) -> {
                    if (names.containsKey(name)) {
                        names.putIfAbsent(alias, names.get(name));
                    }
                });
        return Map.copyOf(names);
    }

    private record Match(Ingredient ingredient, int next) {
    }

    /** Quote both competing names, or the original heading that conflicts with a known selection. */
    static String conflict(SigTokens tokens, List<SigTokens> selected) {
        if (IDENTITIES.isEmpty() && tokens.size() > 0) {
            return tokens.span(0, tokens.size()).words();
        }
        Match first = heading(tokens, 0);
        if (first == null) {
            return "";
        }
        Match second = heading(tokens, first.next());
        if (second != null && first.ingredient().conflictsWith(second.ingredient())) {
            return tokens.span(0, second.next()).words();
        }
        // Free text before a colon or an indication before a dash may not be the prescribed drug.
        int end = second == null ? first.next() : second.next();
        if (!tokens.isNumber(end) && !tokens.in(end, SigVocabulary.METHODS)) {
            return "";
        }
        for (SigTokens name : selected) {
            Match choice = heading(name, 0);
            if (choice != null && completeSelection(name, choice.next())
                    && first.ingredient().conflictsWith(choice.ingredient())) {
                return tokens.span(0, end).words();
            }
        }
        return "";
    }

    /** A card may append one verified strength, but a second product or a combination needs more evidence. */
    private static boolean completeSelection(SigTokens tokens, int next) {
        if (tokens.isEnd(next)) {
            return true;
        }
        DoseUnit.Written unit = DoseUnit.of(tokens.at(next + 1).word());
        return tokens.isNumber(next) && unit != null && unit.unit().isStrength() && tokens.isEnd(next + 2);
    }

    /** Try the longest exact name first so a multiword product is never split into guessed ingredients. */
    private static Match heading(SigTokens tokens, int start) {
        if (!tokens.isWord(start) || SigVocabulary.hasMeaning(tokens.at(start).word())) {
            return null;
        }
        Match longest = null;
        StringBuilder name = new StringBuilder();
        for (int i = start; i < start + MAX_WORDS && tokens.isWord(i); i++) {
            if (i > start) {
                name.append(' ');
            }
            name.append(SigText.asciiLower(tokens.at(i).text()));
            String key = name.toString();
            Ingredient ingredient = IDENTITIES.get(key);
            if (ingredient != null && !QUALIFIERS.contains(key)) {
                longest = new Match(ingredient, i + 1);
            }
        }
        return longest;
    }
}
