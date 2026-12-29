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


package io.github.carlos_emr.carlos.prescript.pageUtil;

/**
 * The fields of a request to {@link RxSearchDrugController}.
 *
 * @since 2026-12-29
 */
public class RxSearchDrugForm {

    private String searchString = null;
    private String searchRoute = null;
    private String genericString = null;
    private String otcExcluded = null;
    private String ahfsString = null;

    public String getAhfsSearch() {
        return ahfsString;
    }

    public void setAhfsSearch(String str) {
        ahfsString = str;
    }

    public String getOtcExcluded() {
        return otcExcluded;
    }

    public void setOtcExcluded(String str) {
        otcExcluded = str;
    }

    public String getSearchString() {
        return (this.searchString);
    }

    public void setSearchString(String searchString) {
        this.searchString = searchString;
    }

    public String getSearchRoute() {
        return (this.searchRoute);
    }

    public void setSearchRoute(String searchRoute) {
        this.searchRoute = searchRoute;
    }

    public String getGenericSearch() {
        return genericString;
    }

    public void setGenericSearch(String str) {
        genericString = str;
    }
}
