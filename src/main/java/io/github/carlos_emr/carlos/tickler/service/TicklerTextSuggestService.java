/**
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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The ready texts that the windows of a tickler offer. */
@Service
public class TicklerTextSuggestService {

    /** Marks a new text, so that a text of digits is not taken for the number of a stored one. */
    private static final String NEW_TEXT = "text:";

    private final TicklerTextSuggestDao ticklerTextSuggestDao;

    public TicklerTextSuggestService(TicklerTextSuggestDao ticklerTextSuggestDao) {
        this.ticklerTextSuggestDao = ticklerTextSuggestDao;
    }

    /**
     * Stores which texts are offered and which are not, all of them or none. An entry is the number of a stored text or a
     * new text; an entry without a text is skipped.
     *
     * @param marked whether new texts are marked with {@code text:}. Without the mark, an entry is a new text if it is not
     *               the number of a stored one, and {@code 0} stands for an empty list
     */
    @Transactional
    public void save(LoggedInInfo user, List<String> active, List<String> inactive, boolean marked) {
        active.forEach(entry -> save(user, entry, true, marked));
        inactive.forEach(entry -> save(user, entry, false, marked));
    }

    private void save(LoggedInInfo user, String entry, boolean active, boolean marked) {
        boolean isNew = marked && entry.startsWith(NEW_TEXT);
        String text = isNew ? entry.substring(NEW_TEXT.length()) : entry;
        if (text.isBlank() || (!isNew && "0".equals(text))) {
            return;
        }
        Integer number = isNew ? null : readNumber(text);
        if (number != null && ticklerTextSuggestDao.setActive(number, active)) {
            return;
        }
        TicklerTextSuggest suggestion = new TicklerTextSuggest();
        suggestion.setActive(active);
        suggestion.setCreateDate(new Date());
        suggestion.setCreator(user.getLoggedInProviderNo());
        suggestion.setSuggestedText(text);
        ticklerTextSuggestDao.persist(suggestion);
    }

    private static Integer readNumber(String text) {
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
