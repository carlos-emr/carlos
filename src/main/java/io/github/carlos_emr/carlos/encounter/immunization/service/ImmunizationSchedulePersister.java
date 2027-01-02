/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.util.UtilXML;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Changes the immunization schedule of a patient. Every change stores a new version, by its author, and keeps the
 * version before. A change is only made to the version that its author has seen.
 */
// The version is read under a lock. With the default isolation MariaDB refuses that read (error 1020) when another save
// has just ended, instead of showing its version.
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ImmunizationSchedulePersister {

    public enum Outcome {
        STORED,
        /** Somebody else has stored a version in between; nothing is changed. */
        CHANGED_MEANWHILE,
        /** The clinic or the schedule has no such set; nothing is changed. */
        UNKNOWN_SET
    }

    private final ImmunizationsDao schedules;
    private final ConfigImmunizationDao sets;

    public ImmunizationSchedulePersister(ImmunizationsDao schedules, ConfigImmunizationDao sets) {
        this.schedules = schedules;
        this.sets = sets;
    }

    /** Copies sets of the clinic to the end of the schedule, which begins with them if the patient has none yet. */
    public Outcome addSets(int patient, String author, List<Integer> setIds) {
        List<ConfigImmunization> chosen = setIds.stream().map(sets::find).toList();
        if (chosen.stream().anyMatch(Objects::isNull)) {
            return Outcome.UNKNOWN_SET;
        }
        Immunizations current = current(patient);
        Document schedule = current == null ? UtilXML.newDocument() : parse(current.getImmunizations());
        Element root = current == null ? UtilXML.addNode(schedule, "immunizations") : schedule.getDocumentElement();
        for (ConfigImmunization set : chosen) {
            Node copy = parse(set.getXmlDoc()).getElementsByTagName("immunizationSet").item(0);
            root.appendChild(schedule.importNode(copy, true));
        }
        return store(patient, author, schedule, current == null ? 0 : current.getId());
    }

    /** Marks a set of the schedule as deleted, or takes the mark away. Its doses stay stored. */
    public Outcome markSet(int patient, String author, int version, int index, boolean deleted) {
        Immunizations current = current(patient);
        if (!isVersion(current, version)) {
            return Outcome.CHANGED_MEANWHILE;
        }
        Document schedule = parse(current.getImmunizations());
        Element set = index < 0 ? null : (Element) schedule.getElementsByTagName("immunizationSet").item(index);
        if (set == null) {
            return Outcome.UNKNOWN_SET;
        }
        if (deleted) {
            set.setAttribute("status", "deleted");
        } else {
            set.removeAttribute("status");
        }
        return store(patient, author, schedule, version);
    }

    /**
     * Stores the doses and the notes. Sets, rows and columns come from the stored version only, never from the page.
     *
     * @param fields gives the value of a field of the page, null for a field that it did not send, which changes nothing
     */
    public Outcome save(int patient, String author, int version, UnaryOperator<String> fields) {
        Immunizations current = current(patient);
        if (!isVersion(current, version)) {
            return Outcome.CHANGED_MEANWHILE;
        }
        Document schedule = parse(current.getImmunizations());
        NodeList setsOfPatient = schedule.getElementsByTagName("immunizationSet");
        for (int i = 0; i < setsOfPatient.getLength(); i++) {
            NodeList rows = ((Element) setsOfPatient.item(i)).getElementsByTagName("row");
            for (int j = 0; j < rows.getLength(); j++) {
                enter((Element) rows.item(j), "tdSet" + i + "_Row" + j, fields);
            }
        }
        return store(patient, author, schedule, version);
    }

    private static void enter(Element row, String id, UnaryOperator<String> fields) {
        if (row.getAttribute("name").isEmpty()) {
            set(row, "name", fields.apply(id + "_name_text"));
        }
        NodeList cells = row.getElementsByTagName("cell");
        for (int k = 0; k < cells.getLength(); k++) {
            Element cell = (Element) cells.item(k);
            String cellId = id + "_Col" + cell.getAttribute("index");
            set(cell, "givenDate", fields.apply(cellId + "_givenDate"));
            set(cell, "refusedDate", fields.apply(cellId + "_refusedDate"));
            set(cell, "lot", fields.apply(cellId + "_lot"));
            set(cell, "comments", fields.apply(cellId + "_comments"));
            String provider = fields.apply(cellId + "_provider");
            if (provider != null) {
                // Stored schedules have either spelling, and the readers accept both. Keep one attribute.
                cell.setAttribute("provider", provider);
                cell.removeAttribute("providers");
            }
        }
        enterNote(row, fields.apply(id + "_comments_text"));
    }

    private static void set(Element element, String attribute, String value) {
        if (value != null) {
            element.setAttribute(attribute, value);
        }
    }

    private static void enterNote(Element row, String submitted) {
        if (submitted == null) {
            return;
        }
        Node note = row.getElementsByTagName("comments").item(0);
        if (note == null) {
            UtilXML.addNode(row, "comments", submitted);
            return;
        }
        // A note that the page shows only as text has no field there, but an old page can send an empty one.
        var shown = UtilXML.getEditableText(note);
        // A single-line HTML input strips CR and LF, even when the user never edits it.
        // Compare the value the browser displays, retaining the original DOM on a match.
        if (shown.isPresent() && !shown.get().replace("\r", "").replace("\n", "").equals(submitted)) {
            note.setTextContent(submitted);
        }
    }

    private Immunizations current(int patient) {
        return schedules.findCurrentByDemographicNo(patient).stream()
                .max(Comparator.comparing(Immunizations::getId)).orElse(null);
    }

    private static boolean isVersion(Immunizations current, int version) {
        return current != null && current.getId() != null && current.getId() == version
                && current.getImmunizations() != null;
    }

    private Outcome store(int patient, String author, Document schedule, int version) {
        String xml = UtilXML.toXML(schedule);
        if (xml.isEmpty()) {
            throw new IllegalStateException("The immunization schedule cannot be written");
        }
        return schedules.replaceCurrent(patient, author, xml, version) ? Outcome.STORED : Outcome.CHANGED_MEANWHILE;
    }

    private static Document parse(String xml) {
        Document document = xml == null ? null : UtilXML.parseXML(xml);
        if (document == null) {
            throw new IllegalStateException("The stored immunization schedule or set cannot be read");
        }
        return document;
    }
}
