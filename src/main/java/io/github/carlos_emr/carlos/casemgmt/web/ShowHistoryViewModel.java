/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.model.Provider;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Immutable page model for {@code casemgmt/showHistory.jsp}.
 *
 * @param title    String popup heading (note history or issue history title)
 * @param demoName String patient display name
 * @param entries  List&lt;Entry&gt; ordered history entries
 * @since 2027-01-01
 */
public record ShowHistoryViewModel(String title, String demoName, List<Entry> entries) {

    public ShowHistoryViewModel {
        title = title == null ? "" : title;
        demoName = demoName == null ? "" : demoName;
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    /**
     * One rendered revision entry in the history popup.
     *
     * @param noteText             String note body text
     * @param removed              boolean true when marked removed relative to latest version
     * @param archived             boolean true when archived
     * @param observationDate      String formatted documentation date
     * @param signed               boolean true when signed
     * @param signingProviderName  String signing provider formatted name
     * @param recordedProviderName String recording provider formatted name
     * @param updateDate           String formatted native revision timestamp
     * @param historyText          String embedded cumulative history text
     * @param hasStoredHistory     boolean true when embedded history should be shown in a details block
     */
    public record Entry(
            String noteText,
            boolean removed,
            boolean archived,
            String observationDate,
            boolean signed,
            String signingProviderName,
            String recordedProviderName,
            String updateDate,
            String historyText,
            boolean hasStoredHistory) {
    }

    /**
     * Builds the history popup view model without exposing entities or managers to the JSP.
     *
     * @param title                 String popup heading
     * @param demoName              String patient display name
     * @param history               List&lt;CaseManagementNote&gt; revision rows
     * @param current               List&lt;Boolean&gt; optional flags indicating whether each row is current
     * @param showStoredNoteHistory boolean whether embedded history on the final row may be displayed
     * @param providerManager       ProviderManager used to resolve signing provider names
     * @param locale                Locale formatting locale for timestamps
     * @return ShowHistoryViewModel immutable view model
     */
    public static ShowHistoryViewModel assemble(
            String title,
            String demoName,
            List<CaseManagementNote> history,
            List<Boolean> current,
            boolean showStoredNoteHistory,
            ProviderManager providerManager,
            Locale locale) {
        if (history == null || history.isEmpty()) {
            return new ShowHistoryViewModel(title, demoName, List.of());
        }
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd-MMM-yyyy H:mm",
                locale == null ? Locale.ENGLISH : locale).withZone(ZoneId.systemDefault());
        List<Entry> entries = new ArrayList<>(history.size());
        for (int i = 0; i < history.size(); i++) {
            CaseManagementNote note = history.get(i);
            boolean removed = current != null && i < current.size() && Boolean.FALSE.equals(current.get(i));
            String signingName = "";
            if (note.isSigned() && providerManager != null && note.getSigning_provider_no() != null) {
                Provider signer = providerManager.getProvider(note.getSigning_provider_no());
                signingName = signer == null || signer.getFormattedName() == null ? "" : signer.getFormattedName();
            }
            Provider recorder = note.getProvider();
            String recordedName = recorder == null || recorder.getFormattedName() == null ? "" : recorder.getFormattedName();
            String noteText = note.getNote() == null ? "" : note.getNote();
            String historyText = note.getHistory() == null ? "" : note.getHistory();
            boolean isLast = i == history.size() - 1;
            boolean hasStoredHistory = showStoredNoteHistory && isLast && !historyText.isEmpty() && !historyText.equals(noteText);
            entries.add(new Entry(
                    noteText,
                    removed,
                    note.isArchived(),
                    formatDate(formatter, note.getObservation_date()),
                    note.isSigned(),
                    signingName,
                    recordedName,
                    formatDate(formatter, note.getUpdate_date()),
                    historyText,
                    hasStoredHistory));
        }
        return new ShowHistoryViewModel(title, demoName, entries);
    }

    private static String formatDate(DateTimeFormatter formatter, Date date) {
        return date == null ? "" : formatter.format(date.toInstant());
    }
}
