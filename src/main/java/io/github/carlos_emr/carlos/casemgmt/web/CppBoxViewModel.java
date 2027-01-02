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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable fragment model for {@code casemgmt/viewNotes.jsp}.
 *
 * @since 2027-01-01
 */
public record CppBoxViewModel(
        String headerColor,
        String cmd,
        String titleKey,
        boolean canAdd,
        String addUrl,
        String identUrl,
        String cppIssue,
        String demographicNo,
        String issueIds,
        boolean compactBox,
        int numNotes,
        List<NoteRow> notes) {

    /** Request attribute name read by {@code casemgmt/viewNotes.jsp}. */
    public static final String ATTRIBUTE = "cppBox";

    public CppBoxViewModel {
        headerColor = Objects.toString(headerColor, "");
        cmd = Objects.toString(cmd, "");
        titleKey = Objects.toString(titleKey, "");
        addUrl = Objects.toString(addUrl, "");
        identUrl = Objects.toString(identUrl, "");
        cppIssue = Objects.toString(cppIssue, "");
        demographicNo = Objects.toString(demographicNo, "");
        issueIds = Objects.toString(issueIds, "");
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    /**
     * One rendered CPP note entry inside a sidebar or full CPP panel box.
     */
    public record NoteRow(
            long id,
            int index,
            boolean evenRow,
            String revision,
            String updateDate,
            String observationDate,
            String editors,
            String rawNote,
            String editNoteText,
            String displayText,
            boolean singleLine,
            String noteIssues,
            String noteExts) {
    }

    /**
     * Assembles the CPP panel model from the scoped request and loaded notes.
     *
     * @param request         HttpServletRequest scoped box request
     * @param loggedInInfo    LoggedInInfo authenticated viewer
     * @param notes           Collection&lt;CaseManagementNote&gt; notes to display
     * @param noteExts        List&lt;CaseManagementNoteExt&gt; note extension values
     * @param issueIds        String comma-delimited issue ids
     * @param addUrl          String base save endpoint URL (note id appended)
     * @param identUrl        String reload query string for the box
     * @param cppIssue        String encoded issue descriptor for editor population
     * @param userPropertyDao UserPropertyDAO used for {@code cpp_single_line} preference lookup
     * @return CppBoxViewModel immutable fragment model
     */
    public static CppBoxViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo loggedInInfo,
            Collection<CaseManagementNote> notes,
            List<CaseManagementNoteExt> noteExts,
            String issueIds,
            String addUrl,
            String identUrl,
            String cppIssue,
            UserPropertyDAO userPropertyDao) {
        String cmd = StringUtils.noNull(request.getParameter("cmd"));
        String demographicNo = StringUtils.noNull(request.getParameter("demographicNo"));
        String titleKey = StringUtils.noNull(request.getParameter("title"));
        String rawHc = StringUtils.noNull(request.getParameter("hc"));
        String headerColor = rawHc.matches("[0-9a-fA-F]{3,6}") ? rawHc : "";
        boolean compactBox = "encounter.oMeds.title".equals(titleKey)
                || "encounter.riskFactors.title".equals(titleKey)
                || "encounter.famHistory.title".equals(titleKey)
                || "true".equals(request.getParameter("noheight"));

        HttpSession session = request.getSession(false);
        String roleName = session == null ? "" : session.getAttribute("userrole") + "," + session.getAttribute("user");
        String issueCodeParam = request.getParameter("issue_code");
        String issueOverride = issueCodeParam != null && !issueCodeParam.isBlank() ? "_" + issueCodeParam : "";
        String canonicalDemoNo = demographicNo.isEmpty()
                ? null : OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(demographicNo);
        boolean validDemoParam = demographicNo.isEmpty() || canonicalDemoNo != null;
        boolean canAdd = validDemoParam && OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                loggedInInfo, roleName, "_casemgmt.notes", issueOverride, SecurityInfoManager.WRITE, canonicalDemoNo);

        List<NoteRow> rows = new ArrayList<>();
        if (notes != null && !notes.isEmpty()) {
            List<CaseManagementNote> noteList = notes instanceof List<CaseManagementNote> list
                    ? list : new ArrayList<>(notes);
            String providerNo = loggedInInfo.getLoggedInProviderNo();
            CppPreferencesUIBean prefsBean = new CppPreferencesUIBean(providerNo);
            prefsBean.loadValues();
            boolean singleLine = Boolean.parseBoolean(
                    CarlosProperties.getInstance().getProperty("echart.cpp.single_line", "false"));
            if (userPropertyDao != null) {
                UserProperty prop = userPropertyDao.getProp(providerNo, UserProperty.CPP_SINGLE_LINE);
                if (prop != null) {
                    singleLine = "yes".equals(prop.getValue());
                }
            }
            List<CaseManagementNoteExt> safeExts = noteExts == null ? List.of() : noteExts;
            for (int i = 0; i < noteList.size(); i++) {
                CaseManagementNote note = noteList.get(i);
                long id = note.getId() == null ? 0L : note.getId();
                String addlData = CppNoteDetails.getCppAdditionalData(id, cppIssue, safeExts, prefsBean);
                String strNoteExts = buildNoteExts(id, safeExts);

                StringBuilder editors = new StringBuilder();
                if (note.getEditors() != null) {
                    for (Provider p : note.getEditors()) {
                        if (p != null) {
                            editors.append(Objects.toString(p.getFormattedName(), "")).append(';');
                        }
                    }
                }

                String rawNote = Objects.toString(note.getNote(), "");
                String displayText = rawNote + Objects.toString(addlData, "");
                if (singleLine) {
                    int newline = displayText.indexOf('\n');
                    if (newline != -1) {
                        displayText = displayText.substring(0, newline) + "...";
                    }
                }
                String editNoteText = rawNote.replace("\"", "");

                StringBuilder noteIssues = new StringBuilder();
                Set<CaseManagementIssue> issueSet = note.getIssues();
                if (issueSet != null) {
                    for (CaseManagementIssue iss : issueSet) {
                        if (iss == null || iss.getIssue() == null) {
                            continue;
                        }
                        if (noteIssues.length() > 0) {
                            noteIssues.append(';');
                        }
                        noteIssues.append(iss.getIssue_id()).append(';')
                                .append(SafeEncode.forUriComponent(Objects.toString(iss.getIssue().getCode(), ""))).append(';')
                                .append(SafeEncode.forUriComponent(Objects.toString(iss.getIssue().getDescription(), "")));
                    }
                }

                rows.add(new NoteRow(
                        id,
                        i,
                        i % 2 == 0,
                        Objects.toString(note.getRevision(), ""),
                        Objects.toString(note.getUpdate_date(), ""),
                        Objects.toString(note.getObservation_date(), ""),
                        editors.toString(),
                        rawNote,
                        editNoteText,
                        displayText,
                        singleLine,
                        noteIssues.toString(),
                        strNoteExts));
            }
        }

        return new CppBoxViewModel(
                headerColor,
                cmd,
                titleKey,
                canAdd,
                addUrl,
                identUrl,
                cppIssue,
                demographicNo,
                issueIds,
                compactBox,
                rows.size(),
                rows);
    }

    private static String buildNoteExts(Long noteId, List<CaseManagementNoteExt> lcme) {
        StringBuilder strcme = new StringBuilder();
        for (CaseManagementNoteExt cme : lcme) {
            if (cme != null && Objects.equals(cme.getNoteId(), noteId)) {
                String key = Objects.toString(cme.getKeyVal(), "");
                String val;
                if (key.contains(" Date")) {
                    val = readPartialDate(cme);
                } else {
                    // Protect the semicolon-delimited transport; the view HTML-attribute encodes the dataset value.
                    val = SafeEncode.forUriComponent(Objects.toString(cme.getValue(), ""));
                }
                if (strcme.length() > 0) {
                    strcme.append(';');
                }
                strcme.append(key).append(';').append(val);
            }
        }
        return strcme.toString();
    }

    private static String readPartialDate(CaseManagementNoteExt cme) {
        String type = cme.getValue();
        if (type != null && !type.trim().isEmpty()) {
            if (type.equals(PartialDate.YEARONLY)) {
                return UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy");
            } else if (type.equals(PartialDate.YEARMONTH)) {
                return UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy-MM");
            }
            return UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy-MM-dd");
        }
        return UtilDateUtilities.DateToString(cme.getDateValue(), "yyyy-MM-dd");
    }
}
