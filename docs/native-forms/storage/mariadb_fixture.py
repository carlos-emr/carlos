#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Run the native storage checks in an ephemeral isolated MariaDB only."""
from contextlib import contextmanager
import hashlib
from pathlib import Path
import re
import subprocess
import time


DOCKER = ["docker", "--host=unix:///var/run/docker.sock"]
OSCAR = {
    "o5036on": ("OscarON19.sql", "7ccd987304da4c92e9c3b531c5436b363d6b120754a4a700fecc94bb8c9775a5",
                "0badc7adef438887fad55fec4770288a13b4eb64c41da773569c5b44cba2cc89"),
    "o5040on": ("OscarON19.sql", "7ccd987304da4c92e9c3b531c5436b363d6b120754a4a700fecc94bb8c9775a5",
                "f91e15c860fbd65f88a6dfbf9101c8364428d2b994ccbfaa224b3d801a65e81a"),
    "o5040bc": ("OscarBC19.sql", "dc8f1b0f180418d15c0bc3871ceb5ad4673c5824a06063aeccc260475ce228fa",
                "f91e15c860fbd65f88a6dfbf9101c8364428d2b994ccbfaa224b3d801a65e81a"),
}
CARLOS = {"con": "on", "cbc": "bc"}
REVISION = "d09ece3dacb5cb3c127aa31cbb79ed88452aeb0c"


def demand(ok, detail):
    if not ok:
        raise ValueError(detail)


@contextmanager
def temporary_database():
    cid = subprocess.check_output(DOCKER + [
        "run", "--detach", "--rm", "--network=none", "--tmpfs", "/var/lib/mysql:rw,size=4096m",
        "--env", "MARIADB_ALLOW_EMPTY_ROOT_PASSWORD=1", "mariadb@sha256:2b25eed044d8a905fc485627cd479a424b44561ae5f5a39b63cc3e89edbb20d8",
        "--max-allowed-packet=256M", "--skip-log-bin",
        "--innodb-page-size=32768", "--sql-mode=", "--innodb-strict-mode=OFF",
    ], text=True).strip()
    try:
        demand(re.fullmatch("[0-9a-f]{64}", cid), "Unexpected Docker identifier")
        for _ in range(90):
            if subprocess.run(DOCKER + ["exec", cid, "healthcheck.sh", "--connect",
                                        "--innodb_initialized"], capture_output=True).returncode == 0:
                break
            time.sleep(1)
        else:
            raise RuntimeError("Isolated database did not start")
        def sql(stmt, db=None):
            args = DOCKER + ["exec", "-i", cid, "mariadb", "--protocol=socket", "-uroot",
                             "--batch", "--binary-mode", "--raw", "--skip-column-names",
                             "--default-character-set=utf8mb4"]
            if db:
                args += [db]
            data = stmt.encode() if isinstance(stmt, str) else stmt
            result = subprocess.run(args, input=data, capture_output=True, timeout=500)
            if result.returncode:
                raise RuntimeError(result.stderr.decode(errors="replace")[-800:])
            return [line.split("\t") for line in result.stdout.decode().splitlines()]
        yield sql
    finally:
        subprocess.run(DOCKER + ["stop", "--time", "6", cid], check=True, stdout=subprocess.DEVNULL)


def oscar_install(sql, db, directory):
    name, seed_digest, patch_digest = OSCAR[db]
    sql(f"CREATE DATABASE {db} DEFAULT CHARSET utf8mb3 COLLATE utf8mb3_general_ci;")
    for filename, digest in ((name, seed_digest), ("patch.sql", patch_digest)):
        data = (directory / filename).read_bytes()
        demand(hashlib.sha256(data).hexdigest() == digest, f"Check OSCAR files {db}/{filename}")
        print(db, filename, flush=True)
        sql(data, db)


def carlos_install(sql, db, carlos):
    migrations = Path("database/mysql/migration")
    prefix = ["git", "-C", carlos]
    indexes = subprocess.check_output(prefix + ["ls-tree", "-r", REVISION, "--", migrations],
                                      text=True).splitlines()
    git_tree = {Path(line.split("\t")[1]): line.split()[2] for line in indexes if line.endswith(".sql")}
    selected = [p for p in git_tree if p.parent.name in ("common", CARLOS[db])]
    demand(len(git_tree) == 130 and selected, "CARLOS migration list changed")
    def version(file):
        return tuple(map(int, file.name.split("__")[0][1:].split(".")))
    sql(f"CREATE DATABASE {db} DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_general_ci;")
    chain = []
    for path in sorted(selected, key=version):
        data = (carlos / path).read_bytes()
        digest = hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest()
        demand(digest == git_tree[path], f"Changed CARLOS file {path}")
        chain.append(data + b"\n")
    print(db, len(chain), "SQL migrations", flush=True)
    sql(b"\n".join(chain), db)
