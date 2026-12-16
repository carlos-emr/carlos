/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.on;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The OHIP fee codes whose B and C suffixes are flat fees of their own rather than unit counts.
 *
 * <p>A claim for a B (assistant) or C (anaesthetist) suffix normally counts time units: the
 * Ministry's technical specification requires its number of services to be greater than
 * {@code 01}, and the Fee Schedule Master's B/C columns for such a code hold base units priced at
 * the unit fee, not the amount of one claim. Section 4.11 "Fee Schedule Code Suffix B/C
 * Exceptions" of the MOH Technical Specification for Health Care Systems lists the codes exempt
 * from that rule (see {@code docs/billing/moh-tech-spec-health-care-systems-manual.md}, section
 * 4.11): for these B and C are flat fees of their own, such as the technical (B) and professional
 * (C) components of diagnostic services, so the fee schedule import takes them from the file
 * instead of from the operator's flat per-unit values (#7154 D2).</p>
 *
 * <p>Every X (radiology) code is exempt for both suffixes; the other codes are listed one by one
 * or as inclusive ranges, exactly as section 4.11 prints them.</p>
 *
 * @since 2026-12-10
 */
public final class FeeCodeSuffixExceptions {

    /** Codes exempt for both B and C. */
    private static final List<String> B_AND_C = List.of(
            "C998", "C999", "E400", "E401", "E450", "E451",
            "J402", "J403", "J405", "J406", "J407", "J408", "J422", "J425", "J427", "J428",
            "J435", "J438", "J459", "J462", "J463", "J464", "J480", "J482", "J483");

    /** Codes exempt for B only, plus {@link #B_AND_C}. */
    private static final Set<String> OWN_B = union(B_AND_C, List.of(
            "C983", "C988", "E101",
            "G176", "G177", "G178", "G179", "G249", "G254", "G261", "G262", "G263", "G265",
            "G266", "G267", "G286", "G288", "G289", "G290", "G291", "G292", "G294", "G296",
            "G297", "G298", "G299", "G300", "G301", "G305", "G306", "G321", "G322", "G366",
            "G509", "G518", "G519",
            "J894",
            "Z431", "Z434", "Z439", "Z440", "Z441", "Z442", "Z443", "Z448", "Z449"));

    /** Codes exempt for C only, plus {@link #B_AND_C}. */
    private static final Set<String> OWN_C = union(B_AND_C, List.of(
            "C985", "E005", "E008", "E049", "E052", "E054", "E055", "E056", "E100",
            "E475", "E505", "J400", "P015"));

    /** Inclusive ranges section 4.11 prints as "TO". */
    private static final List<SuffixRange> RANGES = List.of(
            new SuffixRange('J', 100, 399, true, true),
            new SuffixRange('J', 489, 498, false, true),
            new SuffixRange('J', 490, 498, true, false),
            new SuffixRange('J', 500, 507, true, true),
            new SuffixRange('J', 602, 689, true, true),
            new SuffixRange('J', 802, 889, true, true),
            new SuffixRange('Y', 602, 689, true, true),
            new SuffixRange('Y', 802, 889, true, true));

    private FeeCodeSuffixExceptions() {
    }

    /**
     * Whether {@code feeCode} with {@code suffix} is a section 4.11 exception, a flat fee the
     * Ministry file prices for that suffix.
     *
     * @param feeCode the four-character fee code without its suffix, such as {@code J102}
     * @param suffix  {@code 'B'} or {@code 'C'}; any other suffix is never an exception
     * @return {@code true} for a listed code and suffix; {@code false} for anything else,
     *         including a {@code null} code or one that is not four characters long
     */
    public static boolean hasOwnFee(String feeCode, char suffix) {
        if (feeCode == null || feeCode.length() != 4 || (suffix != 'B' && suffix != 'C')) {
            return false;
        }
        if (feeCode.charAt(0) == 'X') {
            return true;
        }
        if ((suffix == 'B' ? OWN_B : OWN_C).contains(feeCode)) {
            return true;
        }
        int number = codeNumber(feeCode);
        if (number < 0) {
            return false;
        }
        char letter = feeCode.charAt(0);
        return RANGES.stream().anyMatch(range -> range.covers(letter, number, suffix));
    }

    /** The code's three-digit part, or -1 when it is not three ASCII digits. */
    private static int codeNumber(String feeCode) {
        int number = 0;
        for (int i = 1; i < 4; i++) {
            char digit = feeCode.charAt(i);
            if (digit < '0' || digit > '9') {
                return -1;
            }
            number = number * 10 + (digit - '0');
        }
        return number;
    }

    private static Set<String> union(List<String> shared, List<String> own) {
        return Stream.concat(shared.stream(), own.stream()).collect(Collectors.toUnmodifiableSet());
    }

    private record SuffixRange(char letter, int from, int to, boolean b, boolean c) {
        boolean covers(char codeLetter, int number, char suffix) {
            return codeLetter == letter && number >= from && number <= to && (suffix == 'B' ? b : c);
        }
    }
}
