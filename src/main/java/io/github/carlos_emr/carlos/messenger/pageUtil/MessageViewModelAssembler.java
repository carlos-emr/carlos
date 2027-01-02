/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link MessageViewModel} for {@code messenger/ViewMessage.jsp}, moving all
 * patient lookup, appointment lookup, and URL construction logic out of the JSP.
 *
 * @since 2026-12-31
 */
@Service
public class MessageViewModelAssembler {

    private final DemographicManager demographicManager;
    private final AppointmentManager appointmentManager;
    private final MessengerScheduleNavService scheduleNavService;

    /**
     * Creates a new message view model assembler.
     *
     * @param demographicManager DemographicManager used to resolve a pre-selected patient name
     * @param appointmentManager AppointmentManager used to look up next appointments for linked patients
     * @param scheduleNavService MessengerScheduleNavService used to resolve schedule shell navigation
     */
    public MessageViewModelAssembler(
            DemographicManager demographicManager,
            AppointmentManager appointmentManager,
            MessengerScheduleNavService scheduleNavService) {
        this.demographicManager = demographicManager;
        this.appointmentManager = appointmentManager;
        this.scheduleNavService = scheduleNavService;
    }

    /**
     * Builds the view model for a single displayed message.
     *
     * @param message              MsgDisplayMessage displayed message data
     * @param messageId            int positive message identifier
     * @param from                 String resolved view origin ({@code "encounter"} or {@code "messenger"})
     * @param boxType              String raw {@code boxType} parameter
     * @param searchString         String raw {@code searchString} parameter
     * @param orderby              String raw {@code orderby} parameter
     * @param scheduleNavParam     String raw {@code scheduleNav} parameter
     * @param chartPatientNo       String chart patient context when accessed via chart, or {@code null}
     * @param demographicNo        String linked/pre-selected patient number, or {@code null}
     * @param attachedDemographics Map&lt;Integer, String&gt; linked patient IDs to display names
     * @param forwardKey           String attachment staging forwarding key for this message view
     * @param user                 LoggedInInfo authenticated caller
     * @param locale               Locale negotiated bundle locale
     * @param contextPath          String servlet context path
     * @return MessageViewModel ready for rendering
     */
    public MessageViewModel assemble(
            MsgDisplayMessage message,
            int messageId,
            String from,
            String boxType,
            String searchString,
            String orderby,
            String scheduleNavParam,
            String chartPatientNo,
            String demographicNo,
            Map<Integer, String> attachedDemographics,
            String forwardKey,
            LoggedInInfo user,
            Locale locale,
            String contextPath) {
        String ctx = contextPath == null ? "" : contextPath;
        MessengerScheduleNav scheduleNav = scheduleNavService.resolve(scheduleNavParam, user);
        boolean fromEncounter = "encounter".equals(from);
        boolean fromSentBox = "1".equals(boxType);
        String mailboxSearch = searchString == null ? "" : searchString;
        String mailboxOrder = orderby == null ? "!date" : orderby;
        String safeChartPatient = chartPatientNo == null ? "" : chartPatientNo;
        String safeBoxType = boxType == null ? "" : boxType;
        String providerNo = user.getLoggedInProviderNo() == null ? "" : user.getLoggedInProviderNo();
        String messageIdStr = Integer.toString(messageId);

        String inboxUrl = buildMailboxUrl(ctx, "0", scheduleNav, mailboxSearch, mailboxOrder);
        String sentUrl = buildMailboxUrl(ctx, "1", scheduleNav, mailboxSearch, mailboxOrder);
        String composeUrl = buildComposeUrl(ctx, messageId, scheduleNav);

        String attachUrl = LocalAddress.of(ctx + "/messenger/ViewAttach")
                .with("attachId", messageIdStr)
                .with("chartPatientNo", safeChartPatient)
                .with("attachmentKey", forwardKey)
                .toString();
        String pdfAttachUrl = LocalAddress.of(ctx + "/messenger/ViewPDFAttach")
                .with("attachId", messageIdStr)
                .with("chartPatientNo", safeChartPatient)
                .toString();

        String safeDemoNo = "";
        String selectedDemoName = "none";
        if (!fromEncounter && demographicNo != null && !demographicNo.isEmpty()) {
            String resolvedName = lookupPatientName(user, demographicNo);
            if (!resolvedName.isEmpty()) {
                safeDemoNo = demographicNo;
                selectedDemoName = resolvedName;
            }
        } else if (fromEncounter && demographicNo != null) {
            safeDemoNo = demographicNo;
        }

        String rxPath = ctx + RxPageResolver.prescribe(user);
        List<MessageViewModel.LinkedPatient> patients = new ArrayList<>();
        if (attachedDemographics != null) {
            for (Map.Entry<Integer, String> entry : attachedDemographics.entrySet()) {
                String key = entry.getKey() == null ? "" : entry.getKey().toString();
                boolean writable = key.equals(demographicNo);
                String editUrl = LocalAddress.of(ctx + "/demographic/DemographicEdit")
                        .with("demographic_no", key)
                        .toString();
                String encounterUrl = LocalAddress.of(ctx + "/encounter/IncomingEncounter")
                        .with("demographicNo", key)
                        .with("curProviderNo", providerNo)
                        .toString();
                String rxUrl = LocalAddress.of(rxPath)
                        .with("providerNo", providerNo)
                        .with("demographicNo", key)
                        .toString();
                String apptHistoryUrl = LocalAddress.of(ctx + "/demographic/DemographicApptHistory")
                        .with("demographic_no", key)
                        .with("orderby", "appointment_date")
                        .with("dboperation", "appt_history")
                        .with("limit1", "0")
                        .with("limit2", "25")
                        .toString();
                String nextAppt = fromEncounter ? "" : lookupNextAppointment(entry.getKey());
                patients.add(new MessageViewModel.LinkedPatient(
                        key,
                        entry.getValue() == null ? "" : entry.getValue(),
                        writable,
                        editUrl,
                        encounterUrl,
                        rxUrl,
                        apptHistoryUrl,
                        nextAppt));
            }
        }

        MessageViewModel.Settings settings = new MessageViewModel.Settings(
                ctx + "/messenger/WriteToEncounter",
                ctx + "/messenger/LinkMessageToDemographic",
                ctx + "/demographic/DemographicLinkMsg",
                ctx + "/demographic/SearchDemographic",
                LocaleUtils.getMessage(locale, "provider.appointmentProviderAdminDay.apptProvider"),
                "Rich text viewer could not load. Using plain text mode.");

        return new MessageViewModel(
                scheduleNav,
                fromEncounter,
                fromSentBox,
                safeBoxType,
                mailboxSearch,
                mailboxOrder,
                inboxUrl,
                sentUrl,
                composeUrl,
                messageIdStr,
                providerNo,
                safeChartPatient,
                safeDemoNo,
                selectedDemoName,
                message.getSentby() == null ? "" : message.getSentby(),
                message.getSentto() == null ? "" : message.getSentto(),
                message.getThesubject() == null ? "" : message.getThesubject(),
                message.getThedate() == null ? "" : message.getThedate(),
                message.getThetime() == null ? "" : message.getThetime(),
                message.getMessageBody() == null ? "" : message.getMessageBody(),
                "1".equals(message.getAttach()),
                "1".equals(message.getPdfAttach()),
                attachUrl,
                pdfAttachUrl,
                patients,
                settings);
    }

    private String lookupPatientName(LoggedInInfo user, String demographicNo) {
        int id = ConversionUtils.fromIntString(demographicNo);
        if (id <= 0) {
            return "";
        }
        Demographic demo = demographicManager.getDemographic(user, demographicNo);
        if (demo == null) {
            return "";
        }
        return demo.getLastName() + ", " + demo.getFirstName();
    }

    private String lookupNextAppointment(Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) {
            return "";
        }
        try {
            String next = appointmentManager.getNextAppointmentDate(demographicNo);
            return next == null ? "" : next;
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Could not fetch next appointment{}", LogSafe.exceptionTrace(e));
            return "";
        }
    }

    private static String buildMailboxUrl(
            String ctx, String boxType, MessengerScheduleNav scheduleNav, String search, String order) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/DisplayMessages").with("boxType", boxType);
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.with("searchString", search).with("orderby", order).toString();
    }

    private static String buildComposeUrl(String ctx, int messageId, MessengerScheduleNav scheduleNav) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/ViewCreateMessage");
        if (messageId > 0) {
            addr.with("forwardMessage", messageId);
        }
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.toString();
    }
}
