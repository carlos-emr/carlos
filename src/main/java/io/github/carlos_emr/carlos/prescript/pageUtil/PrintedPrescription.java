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

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.text.StringEscapeUtils;

/**
 * What a printed or faxed prescription shows, except the signature and the QR code.
 *
 * <p>A print shows what the preview sent. A fax shows what the record says, see {@link RxFaxContentLoader}.</p>
 *
 * @param prescriber the name below the signature
 * @param medications the drugs, with an empty line between two of them
 * @param reprint {@code null} for a first print
 */
public record PrintedPrescription(Clinic clinic, Patient patient, String prescriber, String practitionerNo, String date,
                                  String medications, String notes, Reprint reprint) {

    /** @param satellite another clinic than the prescriber's own; its fax number is always printed */
    public record Clinic(String name, String phone, String fax, boolean satellite) {

        /** Parts of a block after the prescriber: an empty one, three clinic lines, telephone and fax. Each can be empty. */
        private static final int PARTS = 6;
        private static final String END_OF_PRESCRIBER = "</b>";
        private static final String LINE = "<br>";

        /** @return whether the block has every part that {@link #satellite(String)} reads */
        static boolean isSatellite(String block) {
            if (block == null) {
                return false;
            }
            String[] sections = block.split(END_OF_PRESCRIBER, 2);
            return sections.length == 2 && sections[1].startsWith(LINE) && sections[1].split(LINE, -1).length >= PARTS;
        }

        /** Reads a block that {@code RxSatelliteClinicAddress} composed. */
        static Clinic satellite(String block) {
            List<String> parts = new ArrayList<>(List.of(block.split(END_OF_PRESCRIBER, 2)[1].split(LINE, -1)));
            // A value may itself contain <br>, </b> or the text of an entity. The composed structure is divided first, then
            // every part is decoded exactly once.
            parts.replaceAll(StringEscapeUtils::unescapeHtml4);
            return new Clinic(parts.get(1) + "\n" + parts.get(2) + "\n" + parts.get(3), withoutLabel(parts.get(4)),
                    withoutLabel(parts.get(5)), true);
        }

        /** The block has the labels of the page's language, and the printed heading adds its own. */
        private static String withoutLabel(String part) {
            return part.replaceFirst("^[^:]*:\\s*", "");
        }
    }

    public record Patient(String name, String birthDate, String address, String cityPostal, String healthNumber, String phone,
                          String chartNo) {
    }

    public record Reprint(String originalDate, String count) {
    }
}
