// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Build a read-only spelling index from the DrugRef snapshot distributed with this release.
 * Only unambiguous Canadian human product and ingredient names are evidence of identity.
 * Never infer an ingredient from a brand prefix, ATC class, company or strength.
 */
final class GenerateSigCatalogue {
    private static final String INGREDIENTS = "INSERT INTO `cd_active_ingredients` VALUES ";
    private static final String PRODUCTS = "INSERT INTO `cd_drug_product` VALUES ";
    private static final Pattern NAME = Pattern.compile("[a-z]{3,}(?:[ -][a-z]+){0,3}");
    private final Map<String, Set<String>> ingredients = new HashMap<>();
    private final Map<String, Set<String>> ingredientNames = new HashMap<>();
    private final Map<String, String> names = new TreeMap<>();

    public static void main(String[] args) throws IOException {
        new GenerateSigCatalogue().generate(Path.of(args[0]), Path.of(args[1]));
    }

    private void generate(Path snapshot, Path output) throws IOException {
        try (var input = Files.newBufferedReader(snapshot)) {
            for (String line; (line = input.readLine()) != null;) {
                if (line.startsWith(INGREDIENTS)) {
                    rows(line, INGREDIENTS, this::ingredient);
                } else if (line.startsWith(PRODUCTS)) {
                    rows(line, PRODUCTS, this::product);
                }
            }
        }
        names.values().removeIf(String::isEmpty);
        if (ingredients.isEmpty() || names.isEmpty()) {
            throw new IOException("Missing DrugRef ingredient or product rows");
        }
        Files.createDirectories(output.getParent());
        try (var writer = Files.newBufferedWriter(output)) {
            for (var entry : names.entrySet()) {
                String code = entry.getValue();
                // Shared ingredient stems can rule out a conflict between related salts. They never
                // establish equivalence for dosing or strength conversion.
                String stem = ingredientNames.get(code).stream()
                        .map(name -> name.toLowerCase(Locale.ROOT).split("[ (]", 2)[0])
                        .min(String::compareTo).orElseThrow();
                writer.write(entry.getKey() + "\t" + code + "\t" + stem + "\n");
            }
        }
        System.out.println("Indexed " + names.size() + " DrugRef names");
    }

    private void ingredient(List<String> fields) {
        String id = fields.get(2);
        ingredients.computeIfAbsent(fields.get(1), ignored -> new HashSet<>()).add(id);
        ingredientNames.computeIfAbsent(id, ignored -> new HashSet<>()).add(fields.get(3));
    }

    private void product(List<String> fields) {
        if (!"Human".equals(fields.get(3))) {
            return;
        }
        Set<String> codes = ingredients.getOrDefault(fields.get(1), Set.of());
        // Suppress a name shared by a single-ingredient product and a combination or incomplete row.
        String id = codes.size() == 1 && "1".equals(fields.get(9)) ? codes.iterator().next() : "";
        register(fields.get(5), id);
        if (!id.isEmpty()) {
            ingredientNames.get(id).forEach(label -> register(label, id));
        }
    }

    private void register(String label, String code) {
        String key = label.toLowerCase(Locale.ROOT).strip();
        if (!key.equals("null") && NAME.matcher(key).matches()) {
            String valid = code.isEmpty() || code.equals("NULL") || code.equals("0") ? "" : code;
            names.merge(key, valid, (left, right) -> left.equals(right) ? left : "");
        }
    }

    /** Read the two mysqldump VALUES lists. Quoted fields may contain commas, parentheses and escaped quotes. */
    private static void rows(String line, String prefix, Consumer<List<String>> accept) {
        int at = prefix.length();
        while (at < line.length()) {
            if (line.charAt(at++) != '(') {
                throw new IllegalArgumentException("Unexpected DrugRef row format");
            }
            List<String> fields = new ArrayList<>();
            StringBuilder field = new StringBuilder();
            boolean quoted = false;
            while (at < line.length()) {
                char c = line.charAt(at++);
                if (quoted && c == '\\') {
                    field.append(line.charAt(at++));
                } else if (c == '\'') {
                    quoted = !quoted;
                } else if (!quoted && (c == ',' || c == ')')) {
                    fields.add(field.toString());
                    field.setLength(0);
                    if (c == ')') {
                        break;
                    }
                } else {
                    field.append(c);
                }
            }
            if (quoted || fields.size() != (prefix.equals(PRODUCTS) ? 13 : 12)) {
                throw new IllegalArgumentException("Unexpected DrugRef column count");
            }
            accept.accept(fields);
            char separator = line.charAt(at++);
            if (separator != (at == line.length() ? ';' : ',')) {
                throw new IllegalArgumentException("Unexpected DrugRef row delimiter");
            }
        }
    }
}
