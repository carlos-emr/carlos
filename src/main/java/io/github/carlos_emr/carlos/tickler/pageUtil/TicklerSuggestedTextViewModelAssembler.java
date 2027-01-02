/**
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerSuggestedTextViewModel.Option;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerSuggestedTextViewModel.Settings;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Builds {@link TicklerSuggestedTextViewModel} for {@code tickler/ticklerSuggestedText.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class TicklerSuggestedTextViewModelAssembler {

    private final TicklerTextSuggestDao ticklerTextSuggestDao;

    public TicklerSuggestedTextViewModelAssembler(TicklerTextSuggestDao ticklerTextSuggestDao) {
        this.ticklerTextSuggestDao = ticklerTextSuggestDao;
    }

    /**
     * Assembles active and inactive suggested texts and localized editor settings.
     *
     * @param locale current display locale
     * @return immutable view model for the suggested text editor window
     */
    public TicklerSuggestedTextViewModel assemble(Locale locale) {
        List<Option> active = toOptions(ticklerTextSuggestDao.getActiveTicklerTextSuggests());
        List<Option> inactive = toOptions(ticklerTextSuggestDao.getInactiveTicklerTextSuggests());
        String emptyText = LocaleUtils.getMessage(locale, "encounter.oscarConsultationRequest.AttachDocPopup.empty");
        return new TicklerSuggestedTextViewModel(active, inactive, new Settings(emptyText));
    }

    private static List<Option> toOptions(List<TicklerTextSuggest> suggestions) {
        if (suggestions == null || suggestions.isEmpty()) {
            return List.of();
        }
        return suggestions.stream()
                .map(s -> new Option(s.getId() == null ? "" : s.getId().toString(),
                        s.getSuggestedText() == null ? "" : s.getSuggestedText()))
                .toList();
    }
}
