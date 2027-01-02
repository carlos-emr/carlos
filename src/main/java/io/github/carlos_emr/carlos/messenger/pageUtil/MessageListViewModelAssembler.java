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
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link MessageListViewModel} instances for both {@code DisplayMessages.jsp} and
 * {@code DisplayDemographicMessages.jsp}, moving all bean queries, sorting, pagination, and
 * patient-label formatting out of the JSPs.
 *
 * @since 2026-12-31
 */
@Service
public class MessageListViewModelAssembler {

    private static final int RECORDS_TO_DISPLAY = 25;
    private static final int INITIAL_DEMOGRAPHIC_DISPLAY = 20;
    private static final Pattern VALID_ORDER = Pattern.compile("!?(status|from|subject|date|sentto|linked)");
    private static final Map<String, String> STATUS_KEYS = Map.of(
            "new", "messenger.DisplayMessages.msgStatusNew",
            "read", "messenger.DisplayMessages.msgStatusRead",
            "unread", "messenger.DisplayMessages.msgStatusUnread",
            "del", "messenger.DisplayMessages.msgStatusDel",
            "deleted", "messenger.DisplayMessages.msgStatusDeleted",
            "sent", "messenger.DisplayMessages.msgStatusSent");

    private final DemographicManager demographicManager;
    private final MessengerScheduleNavService scheduleNavService;
    private final OscarCommLocationsDao oscarCommLocationsDao;
    private final MessageListDao messageListDao;
    private final FormsDao formsDao;

    /**
     * Creates a new message list view model assembler.
     *
     * @param demographicManager    DemographicManager used to resolve patient names and age labels
     * @param scheduleNavService    MessengerScheduleNavService used to resolve schedule shell navigation
     * @param oscarCommLocationsDao OscarCommLocationsDao used to resolve the current clinic location
     * @param messageListDao        MessageListDao used to count mailbox messages
     * @param formsDao              FormsDao used to execute parameterized message list queries
     */
    public MessageListViewModelAssembler(
            DemographicManager demographicManager,
            MessengerScheduleNavService scheduleNavService,
            OscarCommLocationsDao oscarCommLocationsDao,
            MessageListDao messageListDao,
            FormsDao formsDao) {
        this.demographicManager = demographicManager;
        this.scheduleNavService = scheduleNavService;
        this.oscarCommLocationsDao = oscarCommLocationsDao;
        this.messageListDao = messageListDao;
        this.formsDao = formsDao;
    }

    /**
     * Builds the view model for the mailbox page ({@code DisplayMessages.jsp}).
     *
     * @param bean               MsgDisplayMessagesBean configured with provider and search filter
     * @param user               LoggedInInfo authenticated caller
     * @param contextPath        String servlet context path
     * @param boxTypeParam       String raw {@code boxType} parameter
     * @param demographicNoParam String raw {@code demographic_no} parameter
     * @param orderbyParam       String raw {@code orderby} parameter
     * @param pageParam          String raw {@code page} parameter
     * @param scheduleNavParam   String raw {@code scheduleNav} parameter
     * @param updateFailureCount Integer pending unchanged count from the prior bulk action, or {@code null}
     * @return MessageListViewModel ready for rendering
     */
    public MessageListViewModel assembleMailbox(
            MsgDisplayMessagesBean bean,
            LoggedInInfo user,
            String contextPath,
            String boxTypeParam,
            String demographicNoParam,
            String orderbyParam,
            String pageParam,
            String scheduleNavParam,
            Integer updateFailureCount) {
        String ctx = contextPath == null ? "" : contextPath;
        int pageType = parsePageType(boxTypeParam);
        String orderby = normalizeOrder(orderbyParam);
        int pageNum = parsePageNum(pageParam);
        String filter = bean.getFilter();
        MessengerScheduleNav scheduleNav = scheduleNavService.resolve(scheduleNavParam, user);
        String demoNo = demographicNoParam == null ? "" : demographicNoParam;
        String demoName = lookupPatientName(user, demographicNoParam);

        List<MsgDisplayMessage> messages = switch (pageType) {
            case 1 -> bean.estSentItemsInbox(oscarCommLocationsDao, formsDao, orderby, pageNum);
            case 2 -> bean.estDeletedInbox(oscarCommLocationsDao, formsDao, orderby, pageNum);
            case 3 -> bean.estDemographicInbox(formsDao, orderby, demographicNoParam);
            default -> bean.estInbox(oscarCommLocationsDao, formsDao, orderby, pageNum);
        };
        String msgCount = Integer.toString(messages.size());
        List<MessageListViewModel.MessageRow> rows = toRows(messages, user, ctx, pageType, orderby,
                filter, demoNo, msgCount, scheduleNav, false);

        String listBase = ctx + "/messenger/";
        String composeUrl = buildComposeUrl(ctx, scheduleNav);
        String inboxUrl = buildTabUrl(ctx, 0, scheduleNav, filter, orderby);
        String sentUrl = buildTabUrl(ctx, 1, scheduleNav, filter, orderby);
        String deletedUrl = buildTabUrl(ctx, 2, scheduleNav, filter, orderby);

        String listFormAction = buildActionUrl(listBase + "DisplayMessages", pageType, orderby, filter);
        String archiveAction = buildActionUrl(listBase + "ArchiveMessages", pageType, orderby, filter);
        String markReadAction = buildActionUrl(listBase + "MarkMessagesRead", pageType, orderby, filter);
        String markUnreadAction = buildActionUrl(listBase + "MarkMessagesUnread", pageType, orderby, filter);
        String restoreAction = buildActionUrl(listBase + "ReDisplayMessages", pageType, orderby, filter);

        String previousUrl = null;
        String nextUrl = null;
        if (pageType != 3) {
            int totalMsgs = bean.getTotalMessages(oscarCommLocationsDao, messageListDao, pageType);
            int totalPages = totalMsgs / RECORDS_TO_DISPLAY + (totalMsgs % RECORDS_TO_DISPLAY == 0 ? 0 : 1);
            if (pageNum > 1) {
                previousUrl = buildPageUrl(ctx, pageType, scheduleNav, filter, orderby, pageNum - 1);
            }
            if (pageNum < totalPages) {
                nextUrl = buildPageUrl(ctx, pageType, scheduleNav, filter, orderby, pageNum + 1);
            }
        }

        return new MessageListViewModel(
                scheduleNav,
                pageType,
                demoNo,
                demoName,
                orderby,
                filter,
                false,
                updateFailureCount,
                composeUrl,
                inboxUrl,
                sentUrl,
                deletedUrl,
                listFormAction,
                archiveAction,
                markReadAction,
                markUnreadAction,
                restoreAction,
                null,
                buildSortUrl(ctx, toggle(orderby, "status"), pageType, demoNo, scheduleNav, filter),
                buildSortUrl(ctx, toggle(orderby, "from"), pageType, demoNo, scheduleNav, filter),
                buildSortUrl(ctx, toggle(orderby, "sentto"), pageType, demoNo, scheduleNav, filter),
                buildSortUrl(ctx, toggle(orderby, "subject"), pageType, demoNo, scheduleNav, filter),
                buildSortUrl(ctx, toggle(orderby, "date"), pageType, demoNo, scheduleNav, filter),
                buildSortUrl(ctx, toggle(orderby, "linked"), pageType, demoNo, scheduleNav, filter),
                previousUrl,
                nextUrl,
                null,
                rows);
    }

    /**
     * Builds the view model for the patient-linked messages page ({@code DisplayDemographicMessages.jsp}).
     *
     * @param user              LoggedInInfo authenticated caller
     * @param contextPath       String servlet context path
     * @param demographicNo     String validated patient identifier
     * @param orderbyParam      String raw {@code orderby} parameter
     * @param moreMessagesParam String raw {@code moreMessages} parameter
     * @return MessageListViewModel ready for rendering
     */
    public MessageListViewModel assemblePatientList(
            LoggedInInfo user,
            String contextPath,
            String demographicNo,
            String orderbyParam,
            String moreMessagesParam) {
        String ctx = contextPath == null ? "" : contextPath;
        String safeDemoNo = demographicNo == null ? "" : demographicNo;
        String orderby = normalizeOrder(orderbyParam);
        boolean moreMessages = "true".equals(moreMessagesParam);
        String demoName = lookupPatientName(user, safeDemoNo);

        MsgDisplayMessagesBean bean = new MsgDisplayMessagesBean();
        bean.setProviderNo(user.getLoggedInProviderNo());
        List<MsgDisplayMessage> messages = bean.estDemographicInbox(formsDao, orderby, safeDemoNo);
        String msgCount = Integer.toString(messages.size());
        List<MessageListViewModel.MessageRow> rows = toRows(messages, user, ctx, 3, orderby,
                null, safeDemoNo, msgCount, MessengerScheduleNav.POPUP, true);

        String moreFlag = moreMessages ? "true" : "false";
        String unlinkAction = LocalAddress.of(ctx + "/messenger/UnlinkDemographicMessages")
                .with("demographic_no", safeDemoNo)
                .toString();
        String allMessagesUrl = !moreMessages && messages.size() >= INITIAL_DEMOGRAPHIC_DISPLAY
                ? buildPatientSortUrl(ctx, safeDemoNo, orderby, "true")
                : null;

        return new MessageListViewModel(
                MessengerScheduleNav.POPUP,
                3,
                safeDemoNo,
                demoName,
                orderby,
                "",
                moreMessages,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                unlinkAction,
                null,
                buildPatientSortUrl(ctx, safeDemoNo, toggle(orderby, "from"), moreFlag),
                null,
                buildPatientSortUrl(ctx, safeDemoNo, toggle(orderby, "subject"), moreFlag),
                buildPatientSortUrl(ctx, safeDemoNo, toggle(orderby, "date"), moreFlag),
                buildPatientSortUrl(ctx, safeDemoNo, toggle(orderby, "linked"), moreFlag),
                null,
                null,
                allMessagesUrl,
                rows);
    }

    private List<MessageListViewModel.MessageRow> toRows(
            List<MsgDisplayMessage> messages,
            LoggedInInfo user,
            String ctx,
            int pageType,
            String orderby,
            String filter,
            String demoNo,
            String msgCount,
            MessengerScheduleNav scheduleNav,
            boolean patientPage) {
        List<MessageListViewModel.MessageRow> rows = new ArrayList<>(messages.size());
        for (MsgDisplayMessage dm : messages) {
            String status = dm.getStatus();
            if (status == null || status.trim().isEmpty()) {
                MiscUtils.getLogger().debug("Message {} has null/empty status; defaulting to 'new'", dm.getMessageId());
                status = "new";
            }
            String statusKey = STATUS_KEYS.getOrDefault(status.trim().toLowerCase(Locale.ROOT),
                    "messenger.DisplayMessages.msgStatusNew");
            boolean unread = "messenger.DisplayMessages.msgStatusNew".equals(statusKey)
                    || "messenger.DisplayMessages.msgStatusUnread".equals(statusKey);
            boolean integrated = dm.getType() == 3;
            boolean hasFileAttach = "1".equals(dm.getAttach());
            boolean hasAttachment = hasFileAttach || "1".equals(dm.getPdfAttach());

            String viewUrl;
            if (patientPage) {
                viewUrl = LocalAddress.of(ctx + "/messenger/ViewMessage")
                        .with("from", "encounter")
                        .with("demographic_no", demoNo)
                        .with("msgCount", msgCount)
                        .with("orderBy", orderby)
                        .with("messageID", dm.getMessageId())
                        .with("messagePosition", dm.getMessagePosition())
                        .toString();
            } else {
                LocalAddress addr = LocalAddress.of(ctx + "/messenger/ViewMessage")
                        .with("messageID", dm.getMessageId())
                        .with("boxType", pageType)
                        .with("orderby", orderby);
                if (scheduleNav.showScheduleNav()) {
                    addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
                }
                addr.with("searchString", filter == null ? "" : filter);
                if (pageType == 3 && !demoNo.trim().isEmpty()) {
                    addr.with("demographic_no", demoNo).with("from", "encounter");
                }
                viewUrl = addr.toString();
            }

            String nameAge = "";
            String rowDemoNo = dm.getDemographic_no();
            if (rowDemoNo != null && !rowDemoNo.equalsIgnoreCase("null")) {
                nameAge = lookupNameAge(user, rowDemoNo);
            }

            rows.add(new MessageListViewModel.MessageRow(
                    dm.getMessageId(),
                    statusKey,
                    unread,
                    integrated,
                    hasAttachment,
                    hasFileAttach,
                    dm.getSentby(),
                    dm.getSentto(),
                    dm.getThesubject(),
                    dm.getThedate(),
                    dm.getThetime(),
                    viewUrl,
                    nameAge));
        }
        return rows;
    }

    private String lookupPatientName(LoggedInInfo user, String demographicNo) {
        if (demographicNo == null || demographicNo.trim().isEmpty()) {
            return "";
        }
        Demographic demo = demographicManager.getDemographic(user, demographicNo);
        if (demo == null) {
            return "";
        }
        return demo.getLastName() + ", " + demo.getFirstName();
    }

    private String lookupNameAge(LoggedInInfo user, String demographicNo) {
        int id = ConversionUtils.fromIntString(demographicNo);
        if (id <= 0) {
            return "";
        }
        Demographic demo = demographicManager.getDemographic(user, id);
        if (demo == null) {
            return "";
        }
        Locale locale = user != null && user.getLocale() != null ? user.getLocale() : Locale.getDefault();
        String age = UtilDateUtilities.calcAge(
                UtilDateUtilities.calcDate(demo.getYearOfBirth(), demo.getMonthOfBirth(), demo.getDateOfBirth()),
                locale);
        if (age == null) {
            age = "";
        }
        return demo.getLastName() + ", " + demo.getFirstName() + " " + demo.getSex() + " " + age;
    }

    private static int parsePageType(String boxType) {
        if ("1".equals(boxType)) {
            return 1;
        }
        if ("2".equals(boxType)) {
            return 2;
        }
        if ("3".equals(boxType)) {
            return 3;
        }
        return 0;
    }

    private static String normalizeOrder(String orderby) {
        if (orderby == null || !VALID_ORDER.matcher(orderby).matches()) {
            return "!date";
        }
        return orderby;
    }

    private static int parsePageNum(String pageParam) {
        if (pageParam == null) {
            return 1;
        }
        try {
            return Integer.parseInt(pageParam);
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private static String toggle(String current, String column) {
        return column.equals(current) ? "!" + column : column;
    }

    private static String buildComposeUrl(String ctx, MessengerScheduleNav scheduleNav) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/ViewCreateMessage");
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.toString();
    }

    private static String buildTabUrl(
            String ctx, int boxType, MessengerScheduleNav scheduleNav, String filter, String orderby) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/DisplayMessages").with("boxType", boxType);
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.with("searchString", filter == null ? "" : filter)
                .with("orderby", orderby)
                .toString();
    }

    private static String buildActionUrl(String path, int pageType, String orderby, String filter) {
        return LocalAddress.of(path)
                .with("boxType", pageType)
                .with("orderby", orderby)
                .with("searchString", filter == null ? "" : filter)
                .toString();
    }

    private static String buildPageUrl(
            String ctx, int pageType, MessengerScheduleNav scheduleNav, String filter, String orderby, int targetPage) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/DisplayMessages").with("boxType", pageType);
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.with("searchString", filter == null ? "" : filter)
                .with("orderby", orderby)
                .with("page", targetPage)
                .toString();
    }

    private static String buildSortUrl(
            String ctx, String nextOrder, int pageType, String demoNo, MessengerScheduleNav scheduleNav, String filter) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/DisplayMessages").with("orderby", nextOrder);
        if (pageType > 0) {
            addr.with("boxType", pageType);
        }
        if (pageType == 3 && demoNo != null && !demoNo.trim().isEmpty()) {
            addr.with("demographic_no", demoNo);
        }
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.with("searchString", filter == null ? "" : filter).toString();
    }

    private static String buildPatientSortUrl(String ctx, String demoNo, String orderby, String moreMessages) {
        return LocalAddress.of(ctx + "/messenger/DisplayDemographicMessages")
                .with("demographic_no", demoNo)
                .with("orderby", orderby)
                .with("moreMessages", moreMessages)
                .toString();
    }
}
