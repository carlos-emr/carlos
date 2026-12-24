/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;

public interface NoteDisplay {
    public static Comparator<NoteDisplay> noteProviderComparator = new Comparator<NoteDisplay>() {
        public int compare(NoteDisplay note1, NoteDisplay note2) {
            if (note1 == null || note2 == null) {
                return 0;
            }

            return note1.getProviderName().compareTo(note2.getProviderName());
        }
    };

    public static Comparator<NoteDisplay> noteProgramComparator = new Comparator<NoteDisplay>() {
        public int compare(NoteDisplay note1, NoteDisplay note2) {
            if (note1 == null || note1.getProgramName() == null || note2 == null || note2.getProgramName() == null) {
                return 0;
            }
            return note1.getProgramName().compareTo(note2.getProgramName());
        }
    };

    public static Comparator<NoteDisplay> noteRoleComparator = new Comparator<NoteDisplay>() {
        public int compare(NoteDisplay note1, NoteDisplay note2) {
            if (note1 == null || note2 == null) {
                return 0;
            }
            return note1.getRoleName().compareTo(note2.getRoleName());
        }
    };

    public static Comparator<NoteDisplay> noteObservationDateComparator = observationDateComparator(false);

    /** Keep unknown source dates last for both sort directions and give merged note IDs stable ties. */
    static Comparator<NoteDisplay> observationDateComparator(boolean ascending) {
        Comparator<Date> dates = ascending ? Comparator.naturalOrder() : Comparator.reverseOrder();
        return Comparator.nullsLast(Comparator.comparing(NoteDisplay::getObservationDate,
                        Comparator.nullsLast(dates))
                .thenComparing(NoteDisplay::getNoteId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(NoteDisplay::getUuid, Comparator.nullsLast(Comparator.naturalOrder())));
    }

    public Integer getNoteId();

    public boolean isSigned();

    public boolean isEditable();

    public Date getObservationDate();

    public String getRevision();

    public Date getUpdateDate();

    public String getProviderName();

    public String getProviderNo();

    public String getStatus();

    public String getProgramName();

    public String getLocation();

    public String getRoleName();

    public String getUuid();

    public boolean getHasHistory();

    public boolean isLocked();

    public String getNote();

    public boolean isDocument();

    public boolean isRxAnnotation();

    public boolean isEformData();

    public boolean isEncounterForm();

    public boolean isInvoice();

    public boolean isTicklerNote();

    public boolean isExternalNote();


    public boolean isEmailNote();

    public CaseManagementNoteLink getNoteLink();

    public RxPrescriptionData.Prescription getRxFromAnnotation(CaseManagementNoteLink cmnl);

    public String getEncounterType();

    public ArrayList<String> getEditorNames();

    public ArrayList<String> getIssueDescriptions();

    //not controlled by note attributes / business logic like "editable".
    //use this for a category of notes - like group notes
    public boolean isReadOnly();

    public boolean isGroupNote();

    /**
     * Whether this is an earlier version of a group note that was saved again in the chart it came from.
     *
     * @return {@code true} when this chart does not show the note's newest version
     */
    default boolean hasNewerRevision() {
        return false;
    }

    public boolean isCpp();

    public boolean containsIssue(String issueCode);

    public String getEncounterTime();

    public String getEncounterTransportationTime();

    public Integer getAppointmentNo();

    /**
     * Whether a provider typed this note's text in the encounter, so it may carry formatting marks
     * ({@code NoteMarkdown}, #4349). Documents, history (CPP), eForms, encounter forms, invoices and
     * email notes hold generated text and are always shown as stored.
     *
     * @return {@code true} for an encounter note a provider wrote
     */
    default boolean isTypedEncounterNote() {
        return !(isDocument() || isCpp() || isEformData() || isEncounterForm() || isInvoice() || isEmailNote());
    }
}
