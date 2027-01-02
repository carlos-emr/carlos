/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** The drugs of a fax: always the text of the record, in the order of the preview if that is an order of the record. */
final class RxFaxLines {

    private static final Logger log = MiscUtils.getLogger();

    private RxFaxLines() {
    }

    /**
     * One drug with the line breaks of its record.
     *
     * <p>{@code getFullOutLine()} joins the lines with a semicolon, which cannot be told from one that the prescriber typed, as
     * in "1 tab PO BID; hold if SBP&lt;100". So the lines come from {@code special}, and only what {@code getFullOutLine()}
     * added to it, the notes about refills and substitution, comes from there. A text that does not fit stays one line.</p>
     */
    static String ofRecord(RxPrescriptionData.Prescription drug, String newline) {
        String flat = drug.getFullOutLine();
        String special = drug.getSpecial();
        if (flat == null || flat.isBlank() || special == null || special.isBlank()) {
            return flat;
        }
        String flatSpecial = RxPrescriptionData.getFullOutLine(special);
        if (flatSpecial.isEmpty() || !flat.startsWith(flatSpecial)) {
            return flat;
        }
        List<String> lines = new ArrayList<>();
        for (String line : special.split("\n")) {
            if (!line.isBlank()) {
                lines.add(line.trim());
            }
        }
        String added = flat.substring(flatSpecial.length()).replaceFirst("^;\\s*", "").trim();
        if (!added.isEmpty()) {
            lines.add(added);
        }
        return lines.isEmpty() ? flat : String.join(newline, lines);
    }

    /**
     * Finds each line that the user reviewed exactly once in the record.
     *
     * @param reviewed the outlines of the preview, in its order
     * @param record the texts of {@code drugs}, in the same order
     * @throws StalePreviewException if the preview had other drugs than the record
     */
    static List<String> inReviewedOrder(List<String> reviewed, List<RxPrescriptionData.Prescription> drugs, List<String> record) {
        if (reviewed == null || reviewed.size() != drugs.size()) {
            throw new StalePreviewException();
        }
        Map<String, Deque<String>> byOutline = new HashMap<>();
        for (int i = 0; i < drugs.size(); i++) {
            byOutline.computeIfAbsent(drugs.get(i).getFullOutLine(), outline -> new ArrayDeque<>()).add(record.get(i));
        }
        List<String> ordered = new ArrayList<>(reviewed.size());
        for (String outline : reviewed) {
            Deque<String> matches = byOutline.get(outline);
            if (matches == null || matches.isEmpty()) {
                throw new StalePreviewException();
            }
            ordered.add(matches.removeFirst());
        }
        return ordered;
    }

    /** @return the record in the order of {@code shown}; in its own order if {@code shown} is anything but the same drugs */
    static List<String> inShownOrder(List<String> record, List<String> shown) {
        List<String> remaining = new ArrayList<>(record);
        List<String> ordered = new ArrayList<>();
        for (String drug : shown) {
            String wanted = normalized(drug);
            for (Iterator<String> candidates = remaining.iterator(); candidates.hasNext(); ) {
                String candidate = candidates.next();
                if (normalized(candidate).equals(wanted)) {
                    ordered.add(candidate);
                    candidates.remove();
                    break;
                }
            }
        }
        if (!remaining.isEmpty() || ordered.size() != shown.size()) {
            log.warn("Fax body did not match its prescription record; faxing the record instead");
            return record;
        }
        return ordered;
    }

    /** @return the drugs of a text that a page sent. Every empty line divides, also one with a carriage return. */
    static List<String> shown(String text, String newline) {
        List<String> drugs = new ArrayList<>();
        if (text == null) {
            return drugs;
        }
        StringBuilder drug = new StringBuilder();
        for (String line : text.split(newline)) {
            if (!line.isBlank()) {
                drug.append(line).append(newline);
            } else if (!drug.isEmpty()) {
                drugs.add(drug.toString());
                drug.setLength(0);
            }
        }
        if (!drug.isEmpty()) {
            drugs.add(drug.toString());
        }
        return drugs;
    }

    /** @return the text that {@link RxPrescriptionPdfComposer#drugs} divides again */
    static String text(List<String> drugs, String newline) {
        StringBuilder text = new StringBuilder();
        for (String drug : drugs) {
            text.append(drug.replace("\r\n", "\n").replace("\n", newline)).append(newline).append(newline);
        }
        return text.toString();
    }

    /** Semicolons and line breaks count as spaces. */
    private static String normalized(String drug) {
        return drug.replace(";", " ").replaceAll("\\s+", " ").trim();
    }
}
