/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.web;

/**
 * Result of assembling a form page view model.
 *
 * @param resolvedView optional logical view name (e.g., {@code form/formbcarpg1}) when a dispatcher view resolves to
 *                     a target page, or {@code null} to render the requested view directly
 * @param pageModel    immutable view-model object stored under request attribute {@code page}
 * @since 2027-01-01
 */
public record FormPageResolution(String resolvedView, Object pageModel) {

    /**
     * Wraps a view model for the requested view without changing the target JSP.
     *
     * @param pageModel Object immutable view-model record
     * @return FormPageResolution resolution with {@code resolvedView == null}
     */
    public static FormPageResolution ofModel(Object pageModel) {
        return new FormPageResolution(null, pageModel);
    }

    /**
     * Wraps a view model together with a dispatched target view name (e.g., {@code form/formbcarpg1}).
     *
     * @param resolvedView String logical view path
     * @param pageModel    Object immutable view-model record
     * @return FormPageResolution resolution redirecting rendering to {@code resolvedView}
     */
    public static FormPageResolution ofView(String resolvedView, Object pageModel) {
        return new FormPageResolution(resolvedView, pageModel);
    }
}
