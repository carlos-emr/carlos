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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSearchValidator;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * The period a DHDR page searches first: the user's own default, then the clinic's, then 120
 * days back. A default that would not be accepted as a search today, for example a stored range
 * that now starts before 1900, is passed over for the next one, so the page's first search is
 * never refused.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
@Transactional(readOnly = true)
public class DhdrSearchDefaultResolver {

    /** The user preference ({@code property} table) holding a user's default. */
    public static final String PROPERTY_NAME = "dhdr.searchDefault";

    private final UserPropertyDAO userPropertyDao;
    private final DhdrSearchValidator validator;

    /**
     * @param userPropertyDao UserPropertyDAO reads the user's preference
     * @param validator       DhdrSearchValidator checks that a default can be searched today
     */
    public DhdrSearchDefaultResolver(UserPropertyDAO userPropertyDao, DhdrSearchValidator validator) {
        this.userPropertyDao = Objects.requireNonNull(userPropertyDao, "userPropertyDao");
        this.validator = Objects.requireNonNull(validator, "validator");
    }

    /**
     * @param providerNo    String the signed-in user
     * @param clinicDefault DhdrSearchDefault the clinic's default from the DHDR settings, or {@code null}
     * @param today         LocalDate today's date at the clinic
     * @return DhdrSearchDefault the default to search with; never {@code null}
     */
    public DhdrSearchDefault resolve(String providerNo, DhdrSearchDefault clinicDefault, LocalDate today) {
        Objects.requireNonNull(today, "today");
        Optional<DhdrSearchDefault> own = userDefault(providerNo);
        if (own.isPresent() && searchable(own.get(), today)) {
            return own.get();
        }
        if (clinicDefault != null && searchable(clinicDefault, today)) {
            return clinicDefault;
        }
        return DhdrSearchDefault.STANDARD;
    }

    /**
     * @param providerNo String the signed-in user
     * @return Optional&lt;DhdrSearchDefault&gt; the user's own default, when one is stored and readable
     */
    public Optional<DhdrSearchDefault> userDefault(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return Optional.empty();
        }
        UserProperty property = userPropertyDao.getProp(providerNo, PROPERTY_NAME);
        return property == null ? Optional.empty() : DhdrSearchDefault.fromStoredValue(property.getValue());
    }

    private boolean searchable(DhdrSearchDefault value, LocalDate today) {
        return validator.validate(value.toPeriod(today), today).isEmpty();
    }
}
