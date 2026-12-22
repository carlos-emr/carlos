#!/bin/bash
# Copyright (c) 2025. Magenta Health. All Rights Reserved.
#
# This software is published under the GPL GNU General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU General Public License
# as published by the Free Software Foundation; either version 2
# of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program; if not, write to the Free Software
# Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
#
# This software was written for
# Magenta Health
# Toronto, Ontario, Canada
#
# Modifications by CARLOS Contributors, 2026.
#
# SPDX-License-Identifier: GPL-2.0-or-later

set -e  # Exit on any error

echo "[Bootstrap] Seeding initial database files..."

# The MariaDB entrypoint only runs database initialization against an empty
# volume. Reapply the idempotent development privilege repair here so existing
# local volumes receive new Administration grants after a devcontainer rebuild.
export MYSQL_PWD="${MARIADB_ROOT_PASSWORD:-${MYSQL_ROOT_PASSWORD:-password}}"
# Migration-added security objects (issue #4369) are re-applied first, because the
# demo snapshot wipes them and an existing volume never re-runs populate_db.sh.
sh /workspace/.devcontainer/db/scripts/reapply_security_migrations.sh \
    /workspace/database/mysql/migration carlos -h db -u root
mariadb -h db -u root carlos \
    < /workspace/.devcontainer/db/scripts/development_privileges.sql

# The runtime document volume masks directories created in the image. Recreate
# the configured incoming-document root in that mounted volume so fresh
# devcontainers can render lazily-created queue children as empty queues.
mkdir -p /var/lib/CarlosDocument/carlos/incomingdocs

# Seeding initial database files for documents
cp -vn /db-data/documents/* /var/lib/CarlosDocument/carlos/document/
# HRM reports live in the same document directory. The snapshot's HRM rows name
# legacy filenames, including .xml.<timestamp>. Shipped synthetic reports cover
# every reference; never overwrite an existing document when bootstrapping.
cp -vn /db-data/hrm/*.xml* /var/lib/CarlosDocument/carlos/document/
echo "[Bootstrap] Finished copying documents."
