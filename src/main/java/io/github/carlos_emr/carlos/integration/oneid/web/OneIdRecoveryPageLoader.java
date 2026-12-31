/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountNameResolver;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Reads what the recovery page of ONE ID shows: the linked accounts, the first links that wait for a confirmation, and
 * the notices that were not sent.
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class OneIdRecoveryPageLoader {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OneIdAccountLinkDao links;
    private final OneIdAccountNameResolver accountNames;
    // These need the key of the ONE ID store. The page has to come without it, so each is created where it is asked.
    private final ObjectProvider<OneIdSupervisedLinkService> supervisedLinks;
    private final ObjectProvider<OneIdNotificationOutboxService> notices;

    public OneIdRecoveryPageLoader(OneIdAccountLinkDao links, OneIdAccountNameResolver accountNames,
            ObjectProvider<OneIdSupervisedLinkService> supervisedLinks,
            ObjectProvider<OneIdNotificationOutboxService> notices) {
        this.links = links;
        this.accountNames = accountNames;
        this.supervisedLinks = supervisedLinks;
        this.notices = notices;
    }

    /**
     * Reads the page.
     *
     * @param settings      the settings in force; reading them can fail
     * @param administrator the login of the user, whose own request is not listed
     * @return what the page reads, by name
     */
    Map<String, Object> load(String deploymentId, Supplier<Optional<OneIdProfileConfig>> settings,
            Integer administrator) {
        Map<String, Object> page = new LinkedHashMap<>();
        List<OneIdAccountLink> linked = links.findAllByDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
        page.put("oneIdActiveLinks", linked);
        page.put("oneIdAccountNames",
                accountNames.describe(linked.stream().map(OneIdAccountLink::getSecurityNo).toList()));
        addWaitingLinks(settings, administrator, page);
        addUnsentNotices(deploymentId, page);
        return page;
    }

    private void addWaitingLinks(Supplier<Optional<OneIdProfileConfig>> settings, Integer administrator,
            Map<String, Object> page) {
        try {
            settings.get().ifPresent(active -> page.put("oneIdWaitingLinks",
                    supervisedLinks.getObject().findWaitingLinks(active, administrator)));
        } catch (RuntimeException unreadable) {
            // An emergency unlink has to work while the ONE ID settings or keys are damaged.
            LOGGER.warn("The waiting link requests of ONE ID could not be read: {}", LogSafe.exceptionTrace(unreadable));
            page.put("oneIdWaitingLinksUnreadable", Boolean.TRUE);
        }
    }

    private void addUnsentNotices(String deploymentId, Map<String, Object> page) {
        try {
            page.put("oneIdUnsentNotices", notices.getObject().findUnsentNotices(deploymentId));
        } catch (RuntimeException unreadable) {
            // The other functions of the page do not depend on the notices.
            LOGGER.warn("The unsent notices of ONE ID could not be read: {}", LogSafe.exceptionTrace(unreadable));
            page.put("oneIdUnsentNoticesUnreadable", Boolean.TRUE);
        }
    }
}
