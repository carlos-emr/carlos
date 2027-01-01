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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Groups;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link MessageComposeViewModel} for {@code messenger/CreateMessage.jsp}, shared by
 * {@link MessageComposeController} and {@link MessageController}.
 *
 * @since 2026-12-31
 */
@Service
public class MessageComposeViewModelAssembler {

    private static final Set<String> SHIPPED_TOAST_I18N = Set.of("es-es", "fr-fr", "pl-pl", "pt-br");

    private final MessengerGroupManager groupManager;
    private final MessagingManager messagingManager;
    private final DemographicManager demographicManager;
    private final MessengerScheduleNavService scheduleNavService;

    /**
     * Creates a new compose view model assembler.
     *
     * @param groupManager       MessengerGroupManager used to load recipient groups and local contacts
     * @param messagingManager   MessagingManager used for lab recall subject and delegate preferences
     * @param demographicManager DemographicManager used to resolve a linked patient's display name
     * @param scheduleNavService MessengerScheduleNavService used to resolve schedule shell navigation
     */
    public MessageComposeViewModelAssembler(
            MessengerGroupManager groupManager,
            MessagingManager messagingManager,
            DemographicManager demographicManager,
            MessengerScheduleNavService scheduleNavService) {
        this.groupManager = groupManager;
        this.messagingManager = messagingManager;
        this.demographicManager = demographicManager;
        this.scheduleNavService = scheduleNavService;
    }

    /**
     * Builds the compose view model from the current request and model attributes prepared by
     * the calling controller handler.
     *
     * @param request              HttpServletRequest current request
     * @param user                 LoggedInInfo authenticated caller
     * @param locale               Locale negotiated bundle locale
     * @param modelAttachmentKey   String attachment key attribute prepared by the controller, or {@code null}
     * @param reSubject            String reply/forward/retry subject, or {@code null}
     * @param reText               String reply/forward/retry body text, or {@code null}
     * @param replyList            List&lt;ContactIdentifier&gt; recipients to pre-check, or {@code null}
     * @param archiveMessageId     Integer message ID for Send and Archive, or {@code null}
     * @param demographicNoAttr    String linked patient attribute, or {@code null}
     * @param chartPatientNoAttr   String chart patient attribute, or {@code null}
     * @param createMessageError   String error banner text on refused send, or {@code null}
     * @return MessageComposeViewModel ready for rendering
     */
    public MessageComposeViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo user,
            Locale locale,
            String modelAttachmentKey,
            String reSubject,
            String reText,
            List<ContactIdentifier> replyList,
            Integer archiveMessageId,
            String demographicNoAttr,
            String chartPatientNoAttr,
            String createMessageError) {
        String ctx = request.getContextPath() == null ? "" : request.getContextPath();
        HttpSession session = request.getSession(false);
        MessengerScheduleNav scheduleNav = scheduleNavService.resolve(
                request.getParameter(MessengerScheduleNavService.PARAM), user);

        String attachmentKey = modelAttachmentKey;
        if (!MsgAttachmentStaging.isKey(attachmentKey)) {
            attachmentKey = request.getParameter(MsgAttachmentStaging.KEY_PARAMETER);
        }
        if (!MsgAttachmentStaging.isKey(attachmentKey)) {
            attachmentKey = MsgAttachmentStaging.newKey();
        }
        MsgAttachmentStaging.Staged staged = session == null ? null : MsgAttachmentStaging.peek(session, attachmentKey);
        boolean hasStagedAttachments = staged != null && !staged.isEmpty();

        String formToken = session == null ? ""
                : FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.MESSENGER_SEND, null);
        int answeredMessageId = ConversionUtils.fromIntString(request.getParameter("messageNo"));

        String demographicNo = demographicNoAttr == null ? "" : demographicNoAttr;
        String demoName = lookupPatientName(user, demographicNo);

        boolean recall = request.getParameter("recall") != null;
        String subject = reSubject == null ? "" : reSubject;
        String delegate = "";
        String delegateName = "";
        if (recall) {
            subject = nullToEmpty(messagingManager.getLabRecallMsgSubjectPref(user));
            delegate = nullToEmpty(messagingManager.getLabRecallDelegatePref(user));
            if (!delegate.isEmpty()) {
                delegateName = nullToEmpty(messagingManager.getDelegateName(delegate));
            }
        }

        Set<String> checkedIds = new HashSet<>();
        if (replyList != null) {
            for (ContactIdentifier id : replyList) {
                if (id != null && id.getCompositeId() != null) {
                    checkedIds.add(id.getCompositeId());
                }
            }
        }

        List<MessageComposeViewModel.Group> groups = mapGroups(groupManager.getAllGroupsWithMembers(user));
        List<MessageComposeViewModel.Member> localMembers = mapMembers(
                groupManager.getAllLocalMembers(user), checkedIds);

        String inboxUrl = buildInboxUrl(ctx, scheduleNav);
        String clearUrl = buildClearUrl(ctx, attachmentKey, scheduleNav);
        String archiveId = archiveMessageId == null ? "" : archiveMessageId.toString();
        String chartPatientNo = chartPatientNoAttr == null ? "" : chartPatientNoAttr;

        String rawI18n = LocaleUtils.getMessage(locale, "global.i18nLanguagecode");
        String normalizedI18n = rawI18n == null ? "" : rawI18n.trim().toLowerCase(Locale.ROOT);
        String toastUiI18nCode = SHIPPED_TOAST_I18N.contains(normalizedI18n) ? normalizedI18n : null;

        MessageComposeViewModel.Settings settings = new MessageComposeViewModel.Settings(
                attachmentKey,
                answeredMessageId,
                chartPatientNo,
                demographicNo,
                demoName,
                createMessageError == null ? "" : createMessageError,
                ctx + "/demographic/DemographicLinkMsg",
                ctx + "/demographic/SearchDemographic",
                ctx + "/messenger/attachmentFrameset",
                MessageTbl.SUBJECT_MAX_LENGTH,
                nullToEmpty(LocaleUtils.getMessage(locale, "global.language.code")),
                "Rich text editor could not load. Using plain text mode.",
                LocaleUtils.getMessage(locale, "messenger.CreateMessage.msgEmptyMessage"),
                LocaleUtils.getMessage(locale, "messenger.CreateMessage.msgNoProvider"),
                LocaleUtils.getMessage(locale, "messenger.CreateMessage.msgSubjectTooLong"),
                LocaleUtils.getMessage(locale, "messenger.CreateMessage.msgSelectDemographic"));

        return new MessageComposeViewModel(
                scheduleNav,
                attachmentKey,
                FormSubmissionGuard.PARAMETER,
                formToken,
                archiveId,
                subject,
                reText == null ? "" : reText,
                demographicNo,
                demoName.isEmpty() ? "none" : demoName,
                recall,
                delegate,
                delegateName,
                hasStagedAttachments,
                inboxUrl,
                clearUrl,
                toastUiI18nCode,
                groups,
                localMembers,
                settings);
    }

    private String lookupPatientName(LoggedInInfo user, String demographicNo) {
        if (demographicNo == null || demographicNo.trim().isEmpty()) {
            return "";
        }
        if (ConversionUtils.fromIntString(demographicNo) <= 0) {
            return "";
        }
        Demographic demo = demographicManager.getDemographic(user, demographicNo);
        if (demo == null) {
            return "";
        }
        return demo.getLastName() + ", " + demo.getFirstName();
    }

    private static List<MessageComposeViewModel.Group> mapGroups(Map<Groups, List<MsgProviderData>> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<MessageComposeViewModel.Group> groups = new ArrayList<>(raw.size());
        for (Map.Entry<Groups, List<MsgProviderData>> entry : raw.entrySet()) {
            Groups group = entry.getKey();
            String id = group.getId() == null ? "" : group.getId().toString();
            groups.add(new MessageComposeViewModel.Group(
                    id,
                    id.replace(' ', '_'),
                    nullToEmpty(group.getGroupDesc()),
                    mapMembers(entry.getValue(), Set.of())));
        }
        return groups;
    }

    private static List<MessageComposeViewModel.Member> mapMembers(
            List<MsgProviderData> raw, Set<String> checkedIds) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<MessageComposeViewModel.Member> members = new ArrayList<>(raw.size());
        for (MsgProviderData data : raw) {
            String compositeId = data.getId() == null ? "" : nullToEmpty(data.getId().getCompositeId());
            members.add(new MessageComposeViewModel.Member(
                    compositeId.replace(' ', '_'),
                    compositeId,
                    nullToEmpty(data.getLastName()),
                    nullToEmpty(data.getFirstName()),
                    checkedIds.contains(compositeId)));
        }
        return members;
    }

    private static String buildInboxUrl(String ctx, MessengerScheduleNav scheduleNav) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/DisplayMessages");
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.toString();
    }

    private static String buildClearUrl(String ctx, String attachmentKey, MessengerScheduleNav scheduleNav) {
        LocalAddress addr = LocalAddress.of(ctx + "/messenger/ClearMessage")
                .with(MsgAttachmentStaging.KEY_PARAMETER, attachmentKey);
        if (scheduleNav.showScheduleNav()) {
            addr.with(MessengerScheduleNavService.PARAM, MessengerScheduleNavService.ENABLED);
        }
        return addr.toString();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
