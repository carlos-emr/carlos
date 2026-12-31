/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appt.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.appt.web.AppointmentTypeForm;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;

/**
 * Stores the types of appointment that a clinic books.
 *
 * @since 2026-12-31
 */
@Service
public class AppointmentTypeService {

    private final AppointmentTypeDao types;

    public AppointmentTypeService(AppointmentTypeDao types) {
        this.types = types;
    }

    /**
     * Adds the type, or changes the stored one that the form names.
     *
     * @return false if the type to change is not stored; then nothing is written
     */
    @Transactional
    public boolean save(AppointmentTypeForm form) {
        AppointmentType type = form.id() == null ? new AppointmentType() : types.find(form.id());
        if (type == null) {
            return false;
        }
        type.setName(form.name());
        type.setDuration(form.duration());
        type.setReason(form.reason());
        type.setNotes(form.notes());
        type.setLocation(form.location());
        type.setResources(form.resources());
        if (form.id() == null) {
            types.persist(type);
        } else {
            types.merge(type);
        }
        return true;
    }

    /** @return false if there is no such type */
    @Transactional
    public boolean delete(int number) {
        return types.remove(number);
    }
}
