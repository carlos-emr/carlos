/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
// Creates a popup upload window to upload a profile picture with a set URL
function popupUploadPage(varpage, dn) {
    var page = varpage + "?demographicNo=" + dn;
    windowprops = "height=500,width=500,location=no," 
    + "scrollbars=no,menubars=no,toolbars=no,resizable=yes,top=50,left=50";
    var popup = window.open(page, "", windowprops);
    popup.focus();
}

// Sets a timer before reseting the client image back to the default, this is only done if a client image is set
function delay(time, resetUrl) {
    setTimeout(() => {
        document.getElementById('ci').src = resetUrl;
    }, time);
}