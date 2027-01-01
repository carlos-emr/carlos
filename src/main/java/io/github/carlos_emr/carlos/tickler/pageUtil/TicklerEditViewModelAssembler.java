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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditViewModel.AssigneeOption;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditViewModel.CommentRow;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditViewModel.Messages;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerEditViewModel.Settings;
import io.github.carlos_emr.carlos.tickler.service.TicklerEditVersion;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Builds {@link TicklerEditViewModel} for {@code tickler/ticklerEdit.jsp}.
 *
 * <p>Creator and assignee names are looked up by provider number via {@link ProviderDao#getProvider(String)} rather
 * than through lazy associations on {@link Tickler}, so missing or inactive provider rows never fail rendering.</p>
 *
 * @since 2027-01-01
 */
@Service
public class TicklerEditViewModelAssembler {

    private static final String ACTIVE_PROVIDER = "1";

    private final DemographicManager demographicManager;
    private final ProviderDao providerDao;
    private final TicklerTextSuggestDao ticklerTextSuggestDao;
    private final TicklerAttachmentService ticklerAttachmentService;

    public TicklerEditViewModelAssembler(DemographicManager demographicManager, ProviderDao providerDao,
            TicklerTextSuggestDao ticklerTextSuggestDao, TicklerAttachmentService ticklerAttachmentService) {
        this.demographicManager = demographicManager;
        this.providerDao = providerDao;
        this.ticklerTextSuggestDao = ticklerTextSuggestDao;
        this.ticklerAttachmentService = ticklerAttachmentService;
    }

    /**
     * Assembles the immutable edit-window view model for an already-authorized tickler.
     *
     * @param user         logged-in user
     * @param tickler      authorized tickler entity
     * @param parentAjaxId optional encounter panel id
     * @param locale       current display locale
     * @param contextPath  application context path
     * @return immutable view model for {@code ticklerEdit.jsp}
     */
    public TicklerEditViewModel assemble(LoggedInInfo user, Tickler tickler, String parentAjaxId,
            Locale locale, String contextPath) {
        String safeContextPath = StringUtils.defaultString(contextPath);
        Integer demographicNo = tickler.getDemographicNo();
        Demographic demographic = demographicNo == null ? null : demographicManager.getDemographicWithExt(user, demographicNo);

        DateFormat datetimeFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", locale);
        DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        String creatorNo = tickler.getCreator();
        Provider creator = StringUtils.isBlank(creatorNo) ? null : providerDao.getProvider(creatorNo);
        String creatorName = creator == null ? StringUtils.defaultString(creatorNo)
                : formatProviderName(creator);

        List<CommentRow> comments = buildComments(tickler.getComments(), datetimeFormat);
        List<String> suggestedTexts = buildSuggestedTexts(ticklerTextSuggestDao.getActiveTicklerTextSuggests());
        List<AssigneeOption> assignees = buildAssignees(tickler.getTaskAssignedTo());

        String statusCode = tickler.getStatus() == Tickler.STATUS.C ? "C"
                : tickler.getStatus() == Tickler.STATUS.D ? "D" : "A";
        String priorityName = tickler.getPriority() == Tickler.PRIORITY.High ? "High"
                : tickler.getPriority() == Tickler.PRIORITY.Low ? "Low" : "Normal";
        String serviceDateText = tickler.getServiceDate() == null ? "" : dateFormat.format(tickler.getServiceDate());
        String createDateText = tickler.getCreateDate() == null ? "" : datetimeFormat.format(tickler.getCreateDate());

        List<TicklerAttachmentData> attachmentList = ticklerAttachmentService.listAttachments(user, tickler);
        TicklerAttachmentsViewModel attachments = TicklerAttachmentsViewModel.of(
                user, String.valueOf(demographicNo), attachmentList, locale, safeContextPath);

        String demoIdText = demographicNo == null ? "" : String.valueOf(demographicNo);
        String demographicEditUrl = safeContextPath + "/demographic/DemographicEdit?demographic_no="
                + SafeEncode.forUriComponent(demoIdText);
        String suggestedTextUrl = safeContextPath + "/tickler/ViewTicklerSuggestedText";

        Messages messages = new Messages(
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.errorNetworkFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.errorSessionExpired"),
                LocaleUtils.getMessage(locale, "tickler.permission.denied"),
                LocaleUtils.getMessage(locale, "tickler.ticklerEdit.attachments.error"),
                LocaleUtils.getMessage(locale, "tickler.ticklerEdit.stale.error"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.errorSaveFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.msgMissingDate"));

        return new TicklerEditViewModel(
                tickler.getId(),
                TicklerEditVersion.PARAMETER,
                TicklerEditVersion.of(tickler),
                StringUtils.defaultString(parentAjaxId),
                demographicEditUrl,
                demographic == null ? "" : StringUtils.defaultString(demographic.getLastName()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getFirstName()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getAge()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getFormattedDob()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getPhone()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getPhone2()),
                demographic == null ? "" : StringUtils.defaultString(EchartHeaderViewModelAssembler.patientPhones(demographic).cell()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getChartNo()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getEmail()),
                StringUtils.defaultString(tickler.getMessage()),
                creatorName,
                createDateText,
                comments,
                suggestedTextUrl,
                suggestedTexts,
                statusCode,
                priorityName,
                assignees,
                serviceDateText,
                attachments,
                new Settings(demoIdText, messages));
    }

    private static List<CommentRow> buildComments(Set<TicklerComment> commentSet, DateFormat datetimeFormat) {
        if (commentSet == null || commentSet.isEmpty()) {
            return List.of();
        }
        List<CommentRow> rows = new ArrayList<>(commentSet.size());
        for (TicklerComment comment : commentSet) {
            // Preserve historical comments even when the author row no longer exists.
            Provider commentProvider = comment.getProvider();
            String author = commentProvider == null ? "" : formatProviderName(commentProvider);
            String updateDate = comment.getUpdateDate() == null ? "" : datetimeFormat.format(comment.getUpdateDate());
            rows.add(new CommentRow(StringUtils.defaultString(comment.getMessage()), author, updateDate));
        }
        return rows;
    }

    private static List<String> buildSuggestedTexts(List<TicklerTextSuggest> suggestions) {
        if (suggestions == null || suggestions.isEmpty()) {
            return List.of();
        }
        return suggestions.stream()
                .map(s -> StringUtils.defaultString(s.getSuggestedText()))
                .toList();
    }

    private List<AssigneeOption> buildAssignees(String assignedNo) {
        List<Provider> providers = providerDao.getActiveProviders();
        List<Provider> activeProviders = providers == null ? List.of() : providers;
        boolean assigneeOffered = activeProviders.stream()
                .anyMatch(p -> StringUtils.equals(p.getProviderNo(), assignedNo));

        List<AssigneeOption> options = new ArrayList<>(activeProviders.size() + 1);
        if (!assigneeOffered && StringUtils.isNotBlank(assignedNo)) {
            // Keep an inactive or missing assignee first and selected so saving never silently reassigns the tickler.
            Provider assignee = providerDao.getProvider(assignedNo);
            if (assignee == null) {
                options.add(new AssigneeOption(assignedNo, assignedNo, false, true));
            } else {
                boolean inactive = !ACTIVE_PROVIDER.equals(assignee.getStatus());
                options.add(new AssigneeOption(assignedNo, formatProviderName(assignee), inactive, true));
            }
        }
        for (Provider provider : activeProviders) {
            String providerNo = StringUtils.defaultString(provider.getProviderNo());
            options.add(new AssigneeOption(providerNo, formatProviderName(provider), false,
                    providerNo.equals(assignedNo)));
        }
        return options;
    }

    private static String formatProviderName(Provider provider) {
        return StringUtils.defaultString(provider.getLastName()) + ", " + StringUtils.defaultString(provider.getFirstName());
    }
}
