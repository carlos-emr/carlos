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
 */

package io.github.carlos_emr.carlos.eform.web;

import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.eform.service.EFormAttachmentService.Selection;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

/**
 * What the window for the attachments of a letter sends.
 *
 * @param requestId    the number of the stored letter
 * @param demoNo       its patient
 * @param attachedDocs a selection in one list, each number behind a letter for its kind: {@code D}, {@code L},
 *                     {@code H}, {@code E} or {@code F}; a number alone is a document
 * @param shownLabNo   the laboratory reports that were attached when the window opened
 * @since 2001-01-01
 */
public record EFormAttachmentForm(@NotNull @PositiveOrZero Integer requestId, @NotNull @PositiveOrZero Integer demoNo,
        List<String> attachedDocs, List<String> docNo, List<String> labNo, List<String> hrmNo, List<String> eFormNo,
        List<String> formNo, List<String> shownLabNo) {

    /** @throws IllegalArgumentException if a laboratory report is named in a way that says nothing */
    Selection selection() {
        return new Selection(
                ids(Stream.concat(numbers(docNo), Stream.concat(numbers(attachedDocs), inOneList("D")))),
                ids(Stream.concat(named(labNo).map(EFormAttachmentForm::lab), inOneList("L"))),
                ids(Stream.concat(numbers(hrmNo), inOneList("H"))),
                ids(Stream.concat(numbers(eFormNo), inOneList("E"))),
                ids(Stream.concat(numbers(formNo), inOneList("F"))),
                shownLabNo);
    }

    private Stream<String> inOneList(String kind) {
        return numbers(named(attachedDocs).filter(id -> Strings.CS.startsWith(id, kind)).map(id -> id.substring(1)).toList());
    }

    private static String lab(String id) {
        return StringUtils.isNumeric(id) ? id : LabAttachmentReference.parse(id).key();
    }

    private static Stream<String> numbers(List<String> ids) {
        return named(ids).filter(StringUtils::isNumeric);
    }

    private static Stream<String> named(List<String> ids) {
        return Stream.ofNullable(ids).flatMap(List::stream);
    }

    private static List<String> ids(Stream<String> ids) {
        return ids.distinct().toList();
    }
}
