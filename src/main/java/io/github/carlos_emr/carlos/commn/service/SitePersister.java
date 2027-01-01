/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from SitesManage2Action.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;

/**
 * Stores the sites of a clinic that has several. A site that gets another name keeps its appointments and schedules,
 * which name it by that name: they change together with it or not at all.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class SitePersister {

    private final SiteDao siteDao;
    private final PhoneOriginalDao phoneOriginals;
    private final PlatformTransactionManager transactionManager;

    public SitePersister(SiteDao siteDao, PhoneOriginalDao phoneOriginals,
            PlatformTransactionManager transactionManager) {
        this.siteDao = siteDao;
        this.phoneOriginals = phoneOriginals;
        this.transactionManager = transactionManager;
    }

    /**
     * Adds a site.
     *
     * @param details puts the typed name and address into the site; the numbers follow rules of their own
     * @param request holds {@code phone} and {@code fax}
     */
    public void add(Consumer<Site> details, HttpServletRequest request) {
        store(new Site(), details, request);
    }

    /**
     * Changes a stored site; for the other parameters see {@link #add}.
     *
     * @return {@code false} if there is no such site; nothing is stored then
     */
    public boolean change(int siteId, Consumer<Site> details, HttpServletRequest request) {
        // The whole row is written back. Locked before it is read, it cannot undo what a colleague saves meanwhile.
        Site stored = siteDao.findForUpdate(siteId);
        if (stored == null) {
            return false;
        }
        // SiteDao.save finds a new name by comparing with the stored row, so it needs a copy that it does not manage.
        store(Site.copyOf(stored), details, request);
        return true;
    }

    private void store(Site site, Consumer<Site> details, HttpServletRequest request) {
        PhoneColumnForm phones = new PhoneColumnForm(request, "site", null);
        phones.add("phone", "phone", "admin.sitesAdminDetail.label.telephone", site.getPhone(), site::setPhone,
                () -> site.phoneAsNumber().stored());
        phones.add("fax", "fax", "admin.sitesAdminDetail.label.fax", site.getFax(), site::setFax,
                () -> site.faxAsNumber().stored());
        phones.save(phones.requireValid(), () -> {
            details.accept(site);
            siteDao.save(site);
        }, site::getSiteId, phoneOriginals, transactionManager);
    }
}
