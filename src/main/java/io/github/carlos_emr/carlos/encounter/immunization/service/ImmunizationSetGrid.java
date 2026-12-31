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
package io.github.carlos_emr.carlos.encounter.immunization.service;

import io.github.carlos_emr.carlos.util.UtilXML;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;

/**
 * The grid of an immunization set: a heading for each column, and for each row the name of an immunization with the
 * columns in which a dose is due. Columns are counted from 1.
 */
public record ImmunizationSetGrid(List<String> headings, List<Row> rows) {

    public record Row(String name, List<Integer> columns) {
    }

    /**
     * Reads the fields {@code heading0D1}, {@code heading0D2}, … and {@code immunization1D0}, {@code immunization2D0}, …
     * up to the first that is missing, and the ticks {@code yearAge<row>D<column>}.
     *
     * @param fields gives the value of a field of the page, null for a field that it did not send
     */
    public static ImmunizationSetGrid of(UnaryOperator<String> fields) {
        List<String> headings = new ArrayList<>();
        for (String text; (text = fields.apply("heading0D" + (headings.size() + 1))) != null; ) {
            headings.add(text.trim().replace("\n", "<br>"));
        }
        List<Row> rows = new ArrayList<>();
        for (String text; (text = fields.apply("immunization" + (rows.size() + 1) + "D0")) != null; ) {
            String ticks = "yearAge" + (rows.size() + 1) + "D";
            rows.add(new Row(text.trim(), IntStream.rangeClosed(1, headings.size())
                    .filter(column -> fields.apply(ticks + column) != null).boxed().toList()));
        }
        return new ImmunizationSetGrid(headings, rows);
    }

    /** The set as it is stored, and as it is copied into the schedules of patients. */
    Document toXml(String setName) {
        Document document = UtilXML.newDocument();
        Element set = UtilXML.addNode(document, "immunizationSet");
        set.setAttribute("headers", String.valueOf(!headings.isEmpty()));
        set.setAttribute("name", setName);
        if (!headings.isEmpty()) {
            Element columnList = UtilXML.addNode(set, "columnList");
            headings.forEach(heading -> UtilXML.addNode(columnList, "column").setAttribute("name", heading));
        }
        Element rowList = UtilXML.addNode(set, "rowList");
        for (Row row : rows) {
            Element line = UtilXML.addNode(rowList, "row");
            line.setAttribute("name", row.name());
            row.columns().forEach(column -> UtilXML.addNode(line, "cell").setAttribute("index", column.toString()));
        }
        return document;
    }
}
