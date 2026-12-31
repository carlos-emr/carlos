/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.model.CssStyle;

/**
 * The styles in which the billing page shows a service code. A deleted style stays in the table, and the codes that had it
 * have none.
 *
 * @since 2026-04-30
 */
@Service
public class BillingCodeStyleService {

    private final CSSStylesDAO styles;
    private final BillingServiceDao codes;

    public BillingCodeStyleService(CSSStylesDAO styles, BillingServiceDao codes) {
        this.styles = styles;
        this.codes = codes;
    }

    /** @return the styles that are not deleted, by name */
    public List<CssStyle> all() {
        return styles.findAll();
    }

    @Transactional
    public void add(String name, String declarations) {
        CssStyle style = new CssStyle();
        style.setStatus(CssStyle.ACTIVE);
        style.setName(name);
        style.setStyle(declarations);
        styles.persist(style);
    }

    /** @return {@code false} if there is no such style */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean change(Integer styleId, String name, String declarations) {
        CssStyle style = styles.findActiveForUpdate(styleId);
        if (style == null) {
            return false;
        }
        style.setName(name);
        style.setStyle(declarations);
        styles.merge(style);
        return true;
    }

    /** @return {@code false} if there is no such style */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean delete(Integer styleId) {
        CssStyle style = styles.findActiveForUpdate(styleId);
        if (style == null) {
            return false;
        }
        style.setStatus(CssStyle.DELETED);
        styles.merge(style);
        codes.clearDisplayStyle(styleId);
        return true;
    }
}
