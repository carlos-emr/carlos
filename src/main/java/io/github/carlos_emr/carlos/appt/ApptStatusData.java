/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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


/*
 *
 */
package io.github.carlos_emr.carlos.appt;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;

import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


/**
 * Class ApptStatusData : set appt status and get the icon name and link
 * 2003-01-11
 */
public final class ApptStatusData {

    /** getStr kind for the next status in the schedule click-through cycle. */
    private static final String NEXT_STATUS = "nextstatus";

    /** The colour of a visit whose status gives it none: white, which every sheet's text reads on. */
    private static final String NO_STATUS_COLOUR = "#FFFFFF";

    CarlosProperties pros = CarlosProperties.getInstance();
    boolean statusEditable = pros.isAppointmentStatusEditingEnabled();
    String apptStatus = null;
    String[] aStatus = {"t", "T", "H", "P", "E", "N", "C", "B", "tS", "TS", "HS", "PS", "ES", "NS", "CS", "BS", "tV", "TV", "HV", "PV", "EV", "NV", "CV", "BV"};
    String[] aNextStatus = {"T", "H", "P", "E", "N", "C", "t", "", "TS", "HS", "PS", "ES", "NS", "CS", "tS", "", "TV", "HV", "PV", "EV", "NV", "CV", "tV", ""};
    String[] aImageName = {"starbill.gif", "todo.gif", "here.gif", "picked.gif", "empty.gif", "noshow.gif", "cancel.gif", "billed.gif", "lts.gif", "uts.gif", "hs.gif", "ps.gif", "es.gif", "noshow.gif", "cancel.gif", "bs.gif", "ltv.gif", "utv.gif", "hv.gif", "pv.gif", "ev.gif", "noshow.gif", "cancel.gif", "bv.gif"};
    /* Here we have the keys for the message on oscarResource_*.properties 
       The page need take this String to call the i18n message             */
    String[] aTitle = {
            "oscar.appt.ApptStatusData.msgTodo",
            "oscar.appt.ApptStatusData.magDaySheetPrinted",
            "oscar.appt.ApptStatusData.msgHere",
            "oscar.appt.ApptStatusData.msgPicked",
            "oscar.appt.ApptStatusData.msgEmpty",
            "oscar.appt.ApptStatusData.msgNoShow",
            "oscar.appt.ApptStatusData.msgCanceled",
            "oscar.appt.ApptStatusData.msgBilled",
            "oscar.appt.ApptStatusData.msgSignedTodo",
            "oscar.appt.ApptStatusData.msgSignedDaysheet",
            "oscar.appt.ApptStatusData.msgSignedHere",
            "oscar.appt.ApptStatusData.msgSignedPicked",
            "oscar.appt.ApptStatusData.msgSignedEmpty",
            "oscar.appt.ApptStatusData.msgSignedNoShow",
            "oscar.appt.ApptStatusData.msgSignedCanceled",
            "oscar.appt.ApptStatusData.msgSignedBilled",
            "oscar.appt.ApptStatusData.msgVerifiedTodo",
            "oscar.appt.ApptStatusData.msgVerifiedDaySheet",
            "oscar.appt.ApptStatusData.msgVerifiedHere",
            "oscar.appt.ApptStatusData.msgVerifiedPicked",
            "oscar.appt.ApptStatusData.msgVerifiedEmpty",
            "oscar.appt.ApptStatusData.msgVerifiedNoShow",
            "oscar.appt.ApptStatusData.msgVerifiedCanceled",
            "oscar.appt.ApptStatusData.msgVerifiedBilled",
    };
    String[] aBgColor = {"#FDFEC7", "#FDFEC7", "#00ee00", "#FFBBFF", "#FFFF33", "#cccccc", "#999999", "#3ea4e1", "#FDFEC7", "#FDFEC7", "#00ee00", "#FFBBFF", "#FFFF33", "#cccccc", "#999999", "#3ea4e1", "#FDFEC7", "#FDFEC7", "#00ee00", "#FFBBFF", "#FFFF33", "#cccccc", "#999999", "#3ea4e1"};
    //"S",          "V","",          "", "signed.gif", "verified.gif", "Signed", "Verified",   "#FFBBFF", "#FFBBFF",

    public void setApptStatus(String status) {
        apptStatus = status;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getImageName() {
        if (statusEditable)
            return getStr("icon");
        else
            return getStr(aStatus, aImageName);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getNextStatus() {
        if ("h".equals(apptStatus)) {
            return "H";
        } else if (statusEditable)
            return getStr(NEXT_STATUS);
        else
            return getStr(aStatus, aNextStatus);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getTitle() {
        if (statusEditable)
            return getStr("desc");
        else
            return getStr(aStatus, aTitle);
    }

    /**
     * Converts the title which is the reference to the resource file to the actual value for this locale
     *
     * @return
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getTitleString(Locale locale) {
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);

        if (statusEditable) {
            // Callers (the day sheet) call length() on this; an unknown status has no row.
            String desc = getStr("desc");
            return desc == null ? "" : desc;
        }
        String value = "";
        if (bundle != null) {
            String keyName = getStr(aStatus, aTitle);
            if (keyName != null && !keyName.isEmpty()) {
                value = bundle.getString(keyName);
            }
        }

        return value;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getBgColor() {
        String colour = statusEditable ? getStr("color") : getStr(aStatus, aBgColor);
        // A visit with no status, or one whose status has no row or no colour. The day sheet writes
        // this straight into bgcolor, where a browser reads "null" as black, under dark text.
        return colour == null || colour.isBlank() ? NO_STATUS_COLOUR : colour;
    }

    /**
     * Pulls in the short letters which represent the appointment status.
     *
     * @Author Trimara Corp.
     * @Return Short letters or null
     **/
    public String getShortLetters() {
        return getStr("short_letters");
    }

    /**
     * Pulls in the colour for the short letters of the appointment.
     *
     * @Author Trimara Corp.
     * @Return An integer representing the hex code for the colour. Null if there is no colour.
     **/
    public String getShortLetterColour() {
        return getStr("short_letter_colour");
    }

    private String getStr(String[] str, String[] tar) {
        String rstr = null;

        for (int i = 0; i < str.length; i++) {
            if (apptStatus.equals(aStatus[i])) {
                rstr = tar[i];
                break;
            }
        }
        return rstr;
    }

    /**
     * The status of a visit once its chart note is signed.
     *
     * @return the current status with the signed mark; a missing or blank status unchanged, because
     *         there is nothing to mark and the note must still save
     */
    public String signStatus() {
        return appendStatus(apptStatus, "S");
    }

    /**
     * The status of a visit once its chart note is verified.
     *
     * @return the current status with the verified mark; a missing or blank status unchanged
     */
    public String verifyStatus() {
        return appendStatus(apptStatus, "V");
    }

    /**
     * The status of a visit once it is billed.
     *
     * @param fstatus the visit's status before billing; may be {@code null} or blank
     * @return {@code B}, with the signed or verified mark {@code fstatus} carries. A visit with no
     *         status becomes {@code B} too: left blank, it would still be offered for billing
     */
    public String billStatus(String fstatus) {
        String billed = preStatus(fstatus, "B");
        return billed.isEmpty() ? "B" : billed;
    }

    /**
     * The status of a visit once its bill is deleted.
     *
     * @param fstatus the visit's status before; may be {@code null} or blank
     * @return {@code P}, with the signed or verified mark {@code fstatus} carries; blank for a visit with
     *         no status
     */
    public String unbillStatus(String fstatus) {
        return preStatus(fstatus, "P");
    }

    public String[] getAllStatus() {
        return this.aStatus;
    }

    public String[] getAllTitle() {
        return this.aTitle;
    }

    private String appendStatus(String status, String s) {
        return status == null || status.isBlank() ? status : status.substring(0, 1) + s;
    }

    private String preStatus(String status, String s) {
        if (status == null || status.isBlank()) {
            return "";
        }
        return status.length() == 1 ? s : s + status.substring(1, 2);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getStr(String kind) {
        String rstr = null;
        String strOtherIcon = "";
        String strStatus = "";


        // The status cycle walks active rows only; display metadata (icon, title, colour,
        // short letters) must also resolve a status that was deactivated after appointments
        // were booked with it, or the day sheet renders null metadata.
        List<AppointmentStatus> apptStatuses = kind.equals(NEXT_STATUS)
                ? AppointmentStatusMgrImpl.getCachedActiveStatuses()
                : AppointmentStatusMgrImpl.getCachedAllStatuses();


        // Collections.sort(apptStatuses, new BeanComparator("id"));

        if (apptStatus.length() >= 2) {
            strOtherIcon = apptStatus.substring(1, 2);
            strStatus = apptStatus.substring(0, 1);
        } else {
            strStatus = apptStatus;
        }

        int i = 0;
        while (i < apptStatuses.size()) {
            AppointmentStatus s = apptStatuses.get(i);

            if (kind.equals(NEXT_STATUS)) {
                if (strStatus.equals("C")) {
                    i = 0;
                    s = apptStatuses.get(i);

                    rstr = s.getStatus();
                    if (strOtherIcon.length() == 1)
                        return rstr + strOtherIcon;
                    else
                        return rstr;
                }

                if (strStatus.equals("B")) {
                    return "";
                }

                if (strStatus.equals(s.getStatus())) {
                    // Next active row; past the last one the cycle wraps to the first, as the
                    // Cancelled branch above does. Bounds-checked: with status editing on by
                    // default, a custom terminal status (anything but B) is the last row.
                    AppointmentStatus next = null;
                    for (int j = i + 1; j < apptStatuses.size(); j++) {
                        if (apptStatuses.get(j).getActive() != 0) {
                            next = apptStatuses.get(j);
                            break;
                        }
                    }
                    s = next != null ? next : apptStatuses.get(0);

                    rstr = s.getStatus();

                    if (strOtherIcon.length() == 1) {
                        return rstr + strOtherIcon;
                    } else {
                        return rstr;
                    }
                }

            }

            if (kind.equals("desc")) {
                if (strStatus.equals(s.getStatus())) {
                    rstr = s.getDescription();
                    if (strOtherIcon.length() == 1)
                        return rstr + "/" + (strOtherIcon.equals("S") ? "Signed" : "Verified");
                    else
                        return rstr;
                }
            }

            if (kind.equals("icon")) {
                if (strStatus.equals(s.getStatus())) {
                    rstr = s.getIcon();
                    if (strOtherIcon.length() == 1)
                        return strOtherIcon + rstr;
                    else
                        return rstr;
                }
            }
            // get the short letters, they're just a string
            if (kind.equals("short_letters")) {
                if (strStatus.equals(s.getStatus())) {
                    rstr = s.getShortLetters();
                    return rstr;
                }
            }

            // get the short letter colour.  It comes back as an int.
            if (kind.equals("short_letter_colour")) {
                if (strStatus.equals(s.getStatus())) {
                    // The column is nullable and free text: a status row with short letters but no
                    // (or no numeric) colour has none, rather than failing every schedule that
                    // draws an appointment in that status.
                    String stored = s.getShortLetterColour();
                    if (stored == null || stored.isBlank()) {
                        return null;
                    }
                    int colour;
                    try {
                        colour = Integer.parseInt(stored.trim());
                    } catch (NumberFormatException notANumber) {
                        return null;
                    }

                    // convert it to a hex number and add a hex code in front
                    return "#" + Integer.toHexString(colour).toUpperCase();

                }
            }
            if (kind.equals("color")) {
                if (strStatus.equals(s.getStatus())) {
                    rstr = s.getColor();
                    return rstr;
                }
            }
            i++;
        }


        return rstr;
    }


}
