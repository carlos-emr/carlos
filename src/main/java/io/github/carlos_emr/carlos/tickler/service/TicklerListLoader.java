/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from TicklerList2Action.java.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.tickler.dto.TicklerCommentDTO;
import io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO;
import io.github.carlos_emr.carlos.tickler.service.TicklerListViewModel.Comment;
import io.github.carlos_emr.carlos.tickler.service.TicklerListViewModel.Row;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Reads one page of the list of ticklers. */
@Service
public class TicklerListLoader {

    static final int LARGEST_PAGE = 500;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final long MILLISECONDS_OF_A_DAY = 24L * 60 * 60 * 1000;

    private final TicklerManager ticklers;
    private final SecurityInfoManager security;
    private final TicklerAttachmentService attachments;

    public TicklerListLoader(TicklerManager ticklers, SecurityInfoManager security, TicklerAttachmentService attachments) {
        this.ticklers = ticklers;
        this.security = security;
        this.attachments = attachments;
    }

    /**
     * @param locale the language of the names of the states
     * @return the page, without the ticklers of patients whose record is closed to the user. That these ticklers were
     *         read is in the log before the page is sent
     */
    public TicklerListViewModel load(LoggedInInfo user, TicklerListQuery query, Locale locale) {
        CustomFilter filter = query.filter();
        Set<Integer> closed = PatientReadAccess.deniedPatients(security, user, "_tickler", SecurityInfoManager.READ);
        filter.setExcludedDemographicNos(closed);
        int length = query.length() < 0 ? LARGEST_PAGE : Math.min(query.length(), LARGEST_PAGE);

        String search = filter.getSearchTerm();
        filter.setSearchTerm(null);
        int total = ticklers.getNumTicklers(user, filter);
        filter.setSearchTerm(search);
        int found = StringUtils.isBlank(search) ? total : ticklers.getNumTicklersFiltered(user, filter);
        // To the query below, a length of 0 means no limit.
        List<TicklerListDTO> shown = length == 0 ? List.of() : ticklers.getTicklerDTOs(user, filter, query.start(), length)
                .stream().filter(tickler -> tickler.getDemographicNo() == null || !closed.contains(tickler.getDemographicNo()))
                .toList();

        TicklerLinkResolver links = new TicklerLinkResolver(security, attachments, user);
        int warningDays = warningDays();
        List<Row> rows = shown.stream().map(tickler -> row(tickler, links, warningDays, locale)).toList();
        note(user, query, length, total, shown);
        return new TicklerListViewModel(query.draw(), total, found, rows, comments(shown));
    }

    private static Row row(TicklerListDTO tickler, TicklerLinkResolver links, int warningDays, Locale locale) {
        return new Row(tickler.getId(), StringUtils.defaultString(tickler.getMessage()),
                text(tickler.getServiceDate(), DAY), text(tickler.getCreateDate(), DAY),
                tickler.getStatus() == null ? "" : tickler.getStatus().name(), tickler.getStatusDesc(locale),
                tickler.getPriority() == null ? "Normal" : tickler.getPriority().name(), tickler.getDemographicNo(),
                tickler.getDemographicFormattedName(), tickler.getCreatorFormattedName(), tickler.getAssigneeFormattedName(),
                isOverdue(tickler.getServiceDate(), warningDays), hasComments(tickler), links.linksOf(tickler));
    }

    private static Map<String, List<Comment>> comments(List<TicklerListDTO> ticklers) {
        Date today = new Date();
        Map<String, List<Comment>> comments = new HashMap<>();
        ticklers.stream().filter(TicklerListLoader::hasComments).forEach(tickler -> comments.put(
                String.valueOf(tickler.getId()), tickler.getComments().stream().map(comment -> comment(comment, today)).toList()));
        return comments;
    }

    private static Comment comment(TicklerCommentDTO comment, Date now) {
        boolean today = comment.isSameDayAs(now);
        return new Comment(comment.getId(), StringUtils.defaultString(comment.getMessage()),
                text(comment.getUpdateDate(), today ? TIME : DAY), comment.getProviderFormattedName(), today);
    }

    private static boolean hasComments(TicklerListDTO tickler) {
        return tickler.getComments() != null && !tickler.getComments().isEmpty();
    }

    private static String text(Date date, DateTimeFormatter format) {
        return date == null ? "" : format.format(Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()));
    }

    private static boolean isOverdue(Date serviceDate, int warningDays) {
        return serviceDate != null && warningDays > 0
                && (System.currentTimeMillis() - serviceDate.getTime()) / MILLISECONDS_OF_A_DAY >= warningDays;
    }

    /** After how many days a tickler gets a warning; 0 for never. */
    private static int warningDays() {
        return NumberUtils.toInt(CarlosProperties.getInstance().getProperty("tickler_warn_period"), 0);
    }

    /** A tickler without a patient is noted without one, whatever patient the list was asked for. */
    private static void note(LoggedInInfo user, TicklerListQuery query, int length, int total, List<TicklerListDTO> shown) {
        LogAction.addLogSynchronous(user, "TicklerList2Action",
                "draw=" + query.draw() + ",start=" + query.start() + ",length=" + length + ",total=" + total);
        List<OscarLog> reads = new ArrayList<>(shown.size());
        for (TicklerListDTO tickler : shown) {
            reads.add(LogAction.buildEntry(user, "read", "tickler", Objects.toString(tickler.getId(), null),
                    Objects.toString(tickler.getDemographicNo(), null), null));
        }
        LogAction.addLogsSynchronous(reads);
    }
}
