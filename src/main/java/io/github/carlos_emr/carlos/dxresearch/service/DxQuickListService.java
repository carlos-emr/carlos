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
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.dao.QuickListUserDao;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.commn.model.QuickListUser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the quick lists of the disease registry, which the whole clinic shares. A list is there as long as it has a
 * diagnosis.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class DxQuickListService {

    /** The table of the lists that were used takes no longer name. */
    private static final int USED_NAME_LENGTH = 10;

    private final QuickListDao quickLists;
    private final QuickListUserDao uses;
    private final CodeSystemDaoResolver codeSystems;

    public DxQuickListService(QuickListDao quickLists, QuickListUserDao uses, CodeSystemDaoResolver codeSystems) {
        this.quickLists = quickLists;
        this.uses = uses;
        this.codeSystems = codeSystems;
    }

    /** One diagnosis of a list, for example {@code icd9} and {@code 250}. */
    public record Item(String codingSystem, String code) {
    }

    /**
     * Adds diagnoses to a list. One that is on the list already is not added again.
     *
     * @return those whose code does not exist. The others are stored all the same
     */
    public List<Item> add(LoggedInInfo user, String quickListName, List<Item> items) {
        List<Item> unknown = new ArrayList<>();
        for (Item item : items) {
            if (codeSystems.resolve(item.codingSystem()).findByCode(item.code()) == null) {
                unknown.add(item);
            } else if (stored(quickListName, item).isEmpty()) {
                QuickList added = new QuickList();
                added.setQuickListName(quickListName);
                added.setCodingSystem(item.codingSystem());
                added.setDxResearchCode(item.code());
                added.setCreatedByProvider(user.getLoggedInProviderNo());
                quickLists.persist(added);
            }
        }
        return unknown;
    }

    /** Takes diagnoses off a list. */
    public void remove(String quickListName, List<Item> items) {
        for (Item item : items) {
            stored(quickListName, item).forEach(entry -> quickLists.remove(entry.getId()));
        }
    }

    /** Notes when a provider was shown a list for the last time. */
    public void noteUse(String providerNo, String quickListName) {
        String name = StringUtils.left(quickListName, USED_NAME_LENGTH);
        List<QuickListUser> known = uses.findByNameAndProviderNo(name, providerNo);
        for (QuickListUser use : known) {
            use.setLastUsed(new Date());
            uses.merge(use);
        }
        if (known.isEmpty()) {
            QuickListUser use = new QuickListUser();
            use.setQuickListName(name);
            use.setProviderNo(providerNo);
            use.setLastUsed(new Date());
            uses.persist(use);
        }
    }

    private List<QuickList> stored(String quickListName, Item item) {
        return quickLists.findByNameResearchCodeAndCodingSystem(quickListName, item.code(), item.codingSystem());
    }
}
