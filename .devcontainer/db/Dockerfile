# Copyright (c) 2024. Magenta Health. All Rights Reserved.
#
# This software is published under the GPL GNU General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU General Public License
# as published by the Free Software Foundation; either version 3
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
# SPDX-License-Identifier: GPL-3.0-or-later

FROM mariadb:11.8.8

# Labels
LABEL author="OpenOSP"
LABEL version=0.0.2
LABEL description="OpenOSP-EMR Docker Image for Development Environment"

# Adding required files
# Currently this needs the database configuration for post-scripts from the OpenOSP-EMR
# repository it is building a database for; this build process could use fine tuning for
# building older versions with different DB schema.  This works, but further work here is
# something for later.

COPY ./.devcontainer/db/scripts/populate_db.sh /docker-entrypoint-initdb.d/populate_db.sh
RUN mkdir /scripts
COPY ./.devcontainer/db/scripts/development.sql /scripts/development.sql
COPY ./.devcontainer/db/scripts/reapply_security_migrations.sh /scripts/reapply_security_migrations.sh
COPY ./.devcontainer/db/scripts/development_privileges.sql /scripts/development_privileges.sql
COPY ./.devcontainer/db/scripts/demo-name-sanitization.sql /scripts/demo-name-sanitization.sql
COPY ./.devcontainer/db/scripts/demo-name-sanitization-on.sql /scripts/demo-name-sanitization-on.sql
COPY ./.devcontainer/db/scripts/demo-specialists.sql /scripts/demo-specialists.sql
COPY ./.devcontainer/db/scripts/demo-provider-links.sql /scripts/demo-provider-links.sql
COPY ./.devcontainer/db/scripts/demo-program-links.sql /scripts/demo-program-links.sql
COPY ./.devcontainer/db/scripts/demo-issue-codes.sql /scripts/demo-issue-codes.sql
COPY ./.devcontainer/db/scripts/demo-hrm-report.sql /scripts/demo-hrm-report.sql
COPY ./.devcontainer/db/scripts/admin_test_data.sql /scripts/admin_test_data.sql
COPY ./.devcontainer/db/scripts/admin_test_account.sql /scripts/admin_test_account.sql
# The Query by Example reporting-account grant list: the copy the WAR ships (issue #3372).
COPY ./src/main/resources/db/reporting/carlos_report_grants.sql /scripts/carlos_report_grants.sql
COPY ./database /database
COPY ./.devcontainer/development/config/shared/my.cnf /etc/mysql/my.cnf

# Change permissions
RUN chmod 744 /etc/mysql/my.cnf
RUN chmod 755 /scripts

RUN mkdir -p /var/lib/CarlosDocument && chown -R mysql:mysql /var/lib/CarlosDocument

# Normalize script line endings without requiring extra apt packages.
RUN sed -i 's/\r$//' /docker-entrypoint-initdb.d/populate_db.sh /database/mysql/*.sh /scripts/reapply_security_migrations.sh

# Ports
EXPOSE 3306
