/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;

public interface ScheduleTemplateCodeDao extends AbstractDao<ScheduleTemplateCode> {
    List<ScheduleTemplateCode> findAll();

    /**
     * The code with this letter, through the shared cache. The letter is matched with its case, and
     * when it has more than one row the one with the highest id is returned, as
     * {@link #findByCodeUncached} returns it: the row in force on the schedule sheets, so an edit of
     * a letter changes the row they use and never the other case's.
     *
     * @param code the code letter
     * @return a detached copy of the code, or {@code null} when no code has that letter
     */
    ScheduleTemplateCode getByCode(char code);

    List<ScheduleTemplateCode> findTemplateCodes();

    ScheduleTemplateCode findByCode(String code);

    /**
     * The code with this letter as the database holds it, read past the shared cache and not added
     * to it.
     *
     * <p>For a rule decided inside a longer transaction. The cache is transaction-aware: a
     * {@code put} waits until the reading transaction commits, so a definition read there through
     * {@link #getByCode} or {@link #findAll} could be cached after a later save had already evicted
     * the entry, and then served to every reader until the entry expires. A save made through
     * another application server on the same database never evicts this server's copy at all.</p>
     *
     * <p>The letter is matched with its case, and when the letter has more than one row the one
     * with the highest id is returned: the row a schedule sheet's map, filled from
     * {@link #findAll} in id order, keeps. MariaDB's {@code code} column compares without case, so
     * a plain {@code code = ?} would also match the other case and return the first row.</p>
     *
     * @param code the code letter
     * @return a detached copy of the code, or {@code null} when no code has that letter
     * @since 2026-12-21
     */
    ScheduleTemplateCode findByCodeUncached(char code);
}
