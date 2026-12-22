<!--
  Copyright (c) 2025. Magenta Health. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; either version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program; if not, write to the Free Software
  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

  This software was written for
  Magenta Health
  Toronto, Ontario, Canada

  SPDX-License-Identifier: GPL-3.0-or-later
-->

# Demo data files

Fake clinical files for the development database and for the optional demo data of the Debian package.

- `documents/` holds synthetic lab report PDFs. A PDF cannot carry a comment header, so the notice at the top of
  this file covers them.
- `hrm/` holds fictitious HRM report XML files. Each carries its own header.

`seed_data.sh` copies the files in both folders into the document directory, so keep notes like this one outside them.
