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
 */
package io.github.carlos_emr.carlos.schedule.service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.schedule.web.ScheduleTemplateCodeForm;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores the letters that stand for a kind of appointment in the day templates.
 *
 * <p>A letter is looked up in the database and not in the shared cache, which another server on the same database does
 * not keep up to date.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleTemplateCodeService {

    private final ScheduleTemplateCodeDao codes;

    public ScheduleTemplateCodeService(ScheduleTemplateCodeDao codes) {
        this.codes = codes;
    }

    /**
     * Changes the code with this letter, or adds it.
     *
     * @param colour the checked colour in the form in which it is stored
     */
    @Transactional
    public void save(char letter, ScheduleTemplateCodeForm form, String colour) {
        ScheduleTemplateCode stored = codes.findByCodeUncached(letter);
        ScheduleTemplateCode code = stored == null ? new ScheduleTemplateCode() : stored;
        code.setCode(letter);
        code.setDescription(form.description());
        code.setDuration(form.duration());
        code.setColor(colour);
        code.setConfirm(form.confirm());
        code.setBookinglimit(form.bookinglimit());
        if (stored == null) {
            codes.persist(code);
        } else {
            codes.merge(code);
        }
    }

    /** Removes the code with this letter, if there is one. */
    @Transactional
    public void delete(char letter) {
        ScheduleTemplateCode stored = codes.findByCodeUncached(letter);
        if (stored != null) {
            codes.remove(stored.getId());
        }
    }
}
