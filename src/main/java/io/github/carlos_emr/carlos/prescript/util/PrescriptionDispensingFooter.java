/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.DoseText;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Recognizes dispensing metadata appended to stored prescription directions. */
public final class PrescriptionDispensingFooter {

    // Stored labels include translations emitted by WriteScript.jsp (WriteScript.msgQtyMitte and
    // WriteScript.msgRepeats) and the fixed English labels emitted by RxWriteScript2Action.
    private static final Pattern QUANTITY_LABEL = Pattern.compile(
            "(?:^|\\h)(?:Qty(?:/Mitte)?|Mitte|Qt\u00e9/Mitte|Cant/Mitte|Qtd/Mitte|Ilo\u015b\u0107/Mitte):");
    private static final Pattern REPEATS = Pattern.compile(
            "(?:^|\\h)(?:Repeats|R\u00e9p\u00e9titions|Repite|Repeti\u00e7\u00f5es|ponownie)"
                    + ":\\h*+\\p{Nd}++(?:\\h++No Subs)?+\\z");

    private PrescriptionDispensingFooter() {
    }

    /**
     * Removes a complete final quantity and repeat pair, on one line or two, when its amount
     * matches the recorded quantity or is a number with a recognized dispense unit.
     *
     * @param text stored prescription directions
     * @param storedQuantity structured quantity, which can include its unit
     * @param storedUnitName separate dispense unit, if present
     * @return the directions preceding the recognized footer, or the original text if none is found
     */
    public static String removeFrom(String text, String storedQuantity, String storedUnitName) {
        String trimmed = text.stripTrailing().replace("\r\n", "\n").replace('\r', '\n');
        int lastLineStart = trimmed.lastIndexOf('\n') + 1;
        Matcher repeats = REPEATS.matcher(trimmed).region(lastLineStart, trimmed.length());
        if (!repeats.find()) {
            return text;
        }

        int amountStart = lastLineStart;
        int amountEnd = repeats.start();
        if (trimmed.substring(lastLineStart, amountEnd).isBlank()) {
            // WriteScript.jsp puts the quantity on the line immediately before the repeat count.
            if (lastLineStart == 0) {
                return text;
            }
            amountEnd = lastLineStart - 1;
            amountStart = trimmed.lastIndexOf('\n', amountEnd - 1) + 1;
        }
        // Some saved directions put the generated pair at the end of the directions line.
        Matcher labels = QUANTITY_LABEL.matcher(trimmed).region(amountStart, amountEnd);
        int footerStart = -1;
        int labelEnd = -1;
        while (labels.find()) {
            footerStart = labels.start();
            labelEnd = labels.end();
        }
        if (footerStart >= 0 && isDispenseAmount(trimmed.substring(labelEnd, amountEnd).strip(), storedQuantity, storedUnitName)) {
            return trimmed.substring(0, footerStart).stripTrailing();
        }
        return text;
    }

    private static boolean isDispenseAmount(String amount, String storedQuantity, String storedUnitName) {
        if (matchesStoredDispenseAmount(amount, storedQuantity, storedUnitName)) {
            return true;
        }
        int numberEnd = dispenseNumberEnd(amount);
        return numberEnd > 0 && isDispenseUnit(amount.substring(numberEnd).strip());
    }

    private static boolean matchesStoredDispenseAmount(String amount, String storedQuantity, String storedUnitName) {
        if (StringUtils.isBlank(storedQuantity)) {
            return false;
        }
        String actual = DoseText.withPlainNumbers(StringUtils.normalizeSpace(amount));
        String qty = DoseText.withPlainNumbers(StringUtils.normalizeSpace(storedQuantity));
        String unit = DoseText.withPlainNumbers(StringUtils.normalizeSpace(storedUnitName));
        if (StringUtils.isEmpty(unit)) {
            return Objects.equals(actual, qty);
        }
        return Objects.equals(actual, qty + " " + unit) || Objects.equals(actual, qty + unit);
    }

    private static int dispenseNumberEnd(String amount) {
        int end = DoseText.numberEnd(amount, 0);
        if (end > 0 && end + 1 < amount.length() && amount.charAt(end) == '/'
                && StringUtils.isNumeric(amount.substring(0, end))) {
            int denomEnd = end + 1;
            while (denomEnd < amount.length() && amount.charAt(denomEnd) >= '0' && amount.charAt(denomEnd) <= '9') {
                denomEnd++;
            }
            if (denomEnd > end + 1 && (denomEnd == amount.length()
                    || (amount.charAt(denomEnd) != '/' && amount.charAt(denomEnd) != '.'))) {
                return denomEnd;
            }
        }
        return end;
    }

    private static final Set<String> CONTAINER_UNITS = Set.of(
            "bottle", "bottles", "tube", "tubes", "vial", "vials",
            "amp", "amps", "ampoule", "ampoules", "ampule", "ampules",
            "syringe", "syringes", "pen", "pens", "cartridge", "cartridges",
            "inhaler", "inhalers", "sachet", "sachets", "packet", "packets",
            "pkg", "pkgs", "pack", "packs", "package", "packages",
            "box", "boxes", "jar", "jars", "can", "cans", "canister", "canisters",
            "bag", "bags", "pouch", "pouches", "blister", "blisters",
            "kit", "kits", "tray", "trays", "carton", "cartons",
            "applicator", "applicators", "dropper", "droppers", "pump", "pumps",
            "flacon", "flacons", "boite", "boites", "bo\u00EEte", "bo\u00EEtes");

    private static final Set<String> DISPENSE_UNITS = Set.of(
            "tab", "tabs", "tablet", "tablets",
            "cap", "caps", "capsule", "capsules",
            "caplet", "caplets", "pill", "pills",
            "lozenge", "lozenges", "troche", "troches",
            "supp", "supps", "suppository", "suppositories",
            "patch", "patches", "wafer", "wafers", "film", "films", "strip", "strips",
            "gum", "gums", "pellet", "pellets", "granule", "granules",
            "insert", "inserts", "implant", "implants", "ring", "rings", "disk", "disks", "sponge", "sponges",
            "puff", "puffs", "spray", "sprays",
            "act", "actuation", "actuations", "inh", "inhalation", "inhalations",
            "dose", "doses", "drop", "drops", "gtt",
            "pad", "pads", "wipe", "wipes", "swab", "swabs", "stick", "sticks", "scoop", "scoops",
            "unit", "units", "iu", "u", "each", "ea", "pc", "pcs", "piece", "pieces",
            "ml", "l", "dl", "mcl", "ul", "\u00B5l", "\u03BCl", "cc",
            "g", "gm", "gram", "grams", "mg", "mcg", "kg", "oz", "tsp", "tbsp",
            "d", "day", "days", "w", "wk", "wks", "week", "weeks", "m", "mo", "mos", "month", "months",
            "comprime", "comprimes", "comprim\u00E9", "comprim\u00E9s",
            "gelule", "gelules", "g\u00E9lule", "g\u00E9lules",
            "jour", "jours", "semaine", "semaines", "mois");

    private static final Set<String> CONTAINER_SIZE_UNITS = Set.of(
            "ml", "l", "dl", "mcl", "ul", "\u00B5l", "\u03BCl", "cc", "oz",
            "g", "gm", "gram", "grams", "mg", "mcg", "kg",
            "tab", "tabs", "tablet", "tablets", "cap", "caps", "capsule", "capsules",
            "caplet", "caplets", "puff", "puffs", "dose", "doses", "spray", "sprays",
            "act", "actuation", "actuations", "inh", "inhalation", "inhalations",
            "patch", "patches", "drop", "drops", "gtt", "vial", "vials",
            "amp", "amps", "ampoule", "ampoules", "ampule", "ampules",
            "syringe", "syringes", "sachet", "sachets", "packet", "packets",
            "strip", "strips", "unit", "units", "iu", "u");

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static boolean isDispenseUnit(String unit) {
        if (unit.isEmpty()) return true;
        int wordEnd = lettersEnd(unit);
        if (wordEnd == 0) return false;
        String leadUnit = unit.substring(0, wordEnd).toLowerCase(Locale.ROOT);
        if (wordEnd == unit.length()) {
            return CONTAINER_UNITS.contains(leadUnit) || DISPENSE_UNITS.contains(leadUnit);
        }
        if (!CONTAINER_UNITS.contains(leadUnit)) return false;
        String rest = unit.substring(wordEnd).stripLeading();
        if (!rest.startsWith("(") || !rest.endsWith(")")) return false;
        String container = rest.substring(1, rest.length() - 1).strip();
        int numberEnd = DoseText.numberEnd(container, 0);
        if (numberEnd == 0) return false;
        return CONTAINER_SIZE_UNITS.contains(container.substring(numberEnd).strip().toLowerCase(Locale.ROOT));
    }

    private static int lettersEnd(String text) {
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            if (!Character.isLetter(codePoint)) break;
            index += Character.charCount(codePoint);
        }
        return index;
    }
}
