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
package io.github.carlos_emr.carlos.mds.web;

import java.util.List;

/**
 * What the choice of the providers shows to whom a lab or document is forwarded.
 *
 * @param favourites the providers whom the user has kept for forwarding, in the order in which they were added
 * @param window     whether this is a window of its own, with its own button; the dialog of the Inbox has another one
 * @since 2026-12-31
 */
public record ForwardRecipientsViewModel(List<Favourite> favourites, boolean window) {

    public ForwardRecipientsViewModel {
        favourites = List.copyOf(favourites);
    }

    public record Favourite(String providerNo, String name) { }
}
