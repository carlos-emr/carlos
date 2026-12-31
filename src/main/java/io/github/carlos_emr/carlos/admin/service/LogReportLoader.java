/*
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.service;

import java.sql.Timestamp;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Reads the audit log for the report of the administrators. A user who is restricted to the own sites
 * ({@link SiteChoice#isSiteAccessRestricted}) is offered the providers of these sites and gets only their rows, whatever
 * provider the request names.
 *
 * @since 2026-12-31
 */
@Service
public class LogReportLoader {

    private static final String EVERY_CONTENT = "%";
    private static final String LOGINS = "login";

    private final OscarLogDao log;
    private final ProviderDataDao providers;
    private final SecurityInfoManager rights;

    public LogReportLoader(OscarLogDao log, ProviderDataDao providers, SecurityInfoManager rights) {
        this.log = log;
        this.providers = providers;
        this.rights = rights;
    }

    /** A provider whose log the user may read. */
    public record ReportProvider(String number, String name) {
    }

    /**
     * What the report shows.
     *
     * @param provider the number of one provider, or null for all of them
     * @param logins   only logins, or every content type
     * @param until    the end of the period; it is not part of it
     */
    public record Question(String provider, boolean logins, Date from, Date until) {
    }

    /** One entry of the log. Missing values are empty; {@code providerName} is empty for a provider the user cannot choose. */
    public record Row(String time, String action, String content, String contentId, String ip, String providerName,
            String demographicNo, String data) {
    }

    /** The providers whose log the user may read, by first and last name without regard to capitals. */
    @Transactional(readOnly = true)
    public List<ReportProvider> providersFor(LoggedInInfo user) {
        List<ProviderData> readable = SiteChoice.isSiteAccessRestricted(rights, user)
                ? providers.findByProviderSite(user.getLoggedInProviderNo()) : providers.findAllOrderByLastName();
        return readable.stream()
                .sorted(Comparator
                        .comparing(ProviderData::getFirstName, Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(ProviderData::getLastName, Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER)))
                .map(LogReportLoader::choice)
                .toList();
    }

    private static ReportProvider choice(ProviderData provider) {
        String name = StringUtils.defaultString(provider.getFirstName()) + " "
                + StringUtils.defaultString(provider.getLastName());
        return new ReportProvider(StringUtils.defaultString(provider.getId()), name.trim());
    }

    /** @param readable the answer of {@link #providersFor} for the same user */
    @Transactional(readOnly = true)
    public List<Row> rows(LoggedInInfo user, List<ReportProvider> readable, Question question) {
        List<String> ownSites = null;
        if (SiteChoice.isSiteAccessRestricted(rights, user)) {
            ownSites = readable.stream().map(ReportProvider::number).filter(StringUtils::isNotBlank).distinct().toList();
            if (question.provider() != null && !ownSites.contains(question.provider())) {
                return List.of();
            }
        }
        Map<String, String> names = readable.stream()
                .collect(Collectors.toMap(ReportProvider::number, ReportProvider::name, (first, second) -> second));
        return log.findForReport(question.from(), question.until(), question.logins() ? LOGINS : EVERY_CONTENT,
                        question.provider(), ownSites).stream()
                .map(entry -> row(entry, names))
                .toList();
    }

    private static Row row(OscarLog entry, Map<String, String> names) {
        return new Row(entry.getCreated() == null ? "" : new Timestamp(entry.getCreated().getTime()).toString(),
                StringUtils.defaultString(entry.getAction()),
                StringUtils.defaultString(entry.getContent()),
                StringUtils.defaultString(entry.getContentId()),
                StringUtils.defaultString(entry.getIp()),
                names.getOrDefault(StringUtils.defaultString(entry.getProviderNo()), ""),
                entry.getDemographicId() == null ? "" : entry.getDemographicId().toString(),
                StringUtils.defaultString(entry.getData()));
    }
}
