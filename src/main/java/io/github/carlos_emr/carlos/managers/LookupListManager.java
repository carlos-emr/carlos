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
package io.github.carlos_emr.carlos.managers;

import java.util.List;
import java.util.UUID;

import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.LookupListItemDao;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.log.LogAction;

@Service
public class LookupListManager {

    @Autowired
    private LookupListDao lookupListDao;
    @Autowired
    private LookupListItemDao lookupListItemDao;
    @Autowired
    SecurityInfoManager securityInfoManager;

    public List<LookupList> findAllActiveLookupLists(LoggedInInfo loggedInInfo) {
        return lookupListDao.findAllActive();
    }

    public LookupList findLookupListByName(LoggedInInfo loggedInInfo, String name) {
        return lookupListDao.findByName(name);
    }

    @CacheEvict(value = CacheConfig.LOOKUP_LISTS, allEntries = true)
    public LookupList addLookupList(LoggedInInfo loggedInInfo, LookupList lookupList) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("Access Denied");
        }

        lookupListDao.persist(lookupList);
        LogAction.addLogSynchronous(loggedInInfo, "LookupListManager.addLookupList", "id=" + lookupList.getId());

        return (lookupList);
    }


    /**
     * Add a new lookupListItem
     * Ensure that the lookupListItem is associated to a list entry of the LookupList table.
     */
    @CacheEvict(value = CacheConfig.LOOKUP_LISTS, allEntries = true)
    public LookupListItem addLookupListItem(LoggedInInfo loggedInInfo, LookupListItem lookupListItem) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new RuntimeException("Access Denied");
        }

        lookupListItemDao.persist(lookupListItem);
        LogAction.addLogSynchronous(loggedInInfo, "LookupListManager.addLookupListItem", "id=" + lookupListItem.getId());

        return (lookupListItem);
    }

    /**
     * Adds an entry with a new value of its own behind the active entries of a list.
     *
     * @param lookupListId of the list that gets the entry
     * @param label what the pull-down menu shows
     */
    @Transactional
    @CacheEvict(value = CacheConfig.LOOKUP_LISTS, allEntries = true)
    public LookupListItem addLookupListItem(LoggedInInfo loggedInInfo, int lookupListId, String label) {
        List<LookupListItem> items = findLookupListItemsByLookupListId(loggedInInfo, lookupListId);
        LookupListItem item = new LookupListItem();
        item.setLookupListId(lookupListId);
        item.setValue(UUID.randomUUID().toString());
        item.setLabel(label);
        item.setActive(true);
        item.setDisplayOrder(items.isEmpty() ? 1 : items.getLast().getDisplayOrder() + 1);
        item.setCreatedBy(loggedInInfo.getLoggedInProviderNo());
        return addLookupListItem(loggedInInfo, item);
    }

    /**
     * Retrieve all the active select list option items by the lookUpList.id
     */
    public List<LookupListItem> findLookupListItemsByLookupListId(LoggedInInfo loggedInInfo, int lookupListId) {
        return lookupListItemDao.findActiveByLookupListId(lookupListId);
    }

    public LookupListItem findLookupListItemByLookupListIdAndValue(LoggedInInfo loggedInInfo, int lookupListId, String value) {
        return lookupListItemDao.findByLookupListIdAndValue(lookupListId, value);
    }


    /**
     * Find a specific lookupListItem by it's id
     */
    public LookupListItem findLookupListItemById(LoggedInInfo loggedInInfo, int lookupListItemId) {

        LookupListItem lookupListItem = null;
        if (lookupListItemId > 0) {
            lookupListItem = lookupListItemDao.find(lookupListItemId);
        }
        return lookupListItem;
    }

    /**
     * Update a lookupListItem that has been edited.
     */
    @CacheEvict(value = CacheConfig.LOOKUP_LISTS, allEntries = true)
    public Integer updateLookupListItem(LoggedInInfo loggedInInfo, LookupListItem lookupListItem) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.UPDATE, null)) {
            throw new RuntimeException("Access Denied");
        }

        lookupListItemDao.merge(lookupListItem);
        Integer id = lookupListItem.getId();
        LogAction.addLogSynchronous(loggedInInfo, "LookupListManager.updateLookupListItem", "Merged LookupListItem Id: " + id);

        return id;
    }

    /**
     * Remove a lookupListItem by it's id.
     */
    @Transactional
    @CacheEvict(value = CacheConfig.LOOKUP_LISTS, allEntries = true)
    public boolean removeLookupListItem(LoggedInInfo loggedInInfo, int lookupListItemId) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.DELETE, null)) {
            throw new RuntimeException("Access Denied");
        }

        LookupListItem lookupListItem = findLookupListItemById(loggedInInfo, lookupListItemId);
        Integer id = null;

        if (lookupListItem != null) {
            lookupListItem.setActive(Boolean.FALSE);
            id = updateLookupListItem(loggedInInfo, lookupListItem);
        }
        LogAction.addLogSynchronous(loggedInInfo, "LookupListManager.removeLookupListItem", "Removed lookupListItem Id: " + id);

        return id != null && id == lookupListItemId;
    }

    /**
     * Change the display order sequence of this lookupListItem
     *
     * @param lookupListItemId
     */
    @CacheEvict(value = CacheConfig.LOOKUP_LISTS, allEntries = true)
    public boolean updateLookupListItemDisplayOrder(LoggedInInfo loggedInInfo, int lookupListItemId, int lookupListItemDisplayOrder) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.UPDATE, null)) {
            throw new RuntimeException("Access Denied");
        }

        LookupListItem lookupListItem = findLookupListItemById(loggedInInfo, lookupListItemId);
        Integer id = null;

        if (lookupListItem != null) {
            lookupListItem.setDisplayOrder(lookupListItemDisplayOrder);
            id = updateLookupListItem(loggedInInfo, lookupListItem);
        }

        LogAction.addLogSynchronous(loggedInInfo, "LookupListManager.updateLookupListItemDisplayOrder",
                "Changed display order for lookupListItem Id: " + id + " To: " + lookupListItemDisplayOrder);

        return id != null && id == lookupListItemId;
    }


}
