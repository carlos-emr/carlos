# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Wait for the final daemon of an owned MariaDB container, not its init server."""
import time
import subprocess


def run_logged(command, log, *, check=True, capture=False, timeout=None):
    """Run a harness command with its diagnostics in the private log."""
    return subprocess.run(command, check=check, text=True, stdout=subprocess.PIPE if capture else log,
                          stderr=log, timeout=timeout)


def database_client(docker, database, defaults_file):
    # MariaDB's temporary initialization server accepts socket connections and
    # then exits. Only the final daemon accepts TCP on the container loopback.
    return list(docker) + ['exec', database, 'mariadb',
                          '--defaults-extra-file=' + defaults_file,
                          '--protocol=TCP', '--host=127.0.0.1']


def wait_for_database(client, execute, *, monotonic=time.monotonic, sleep=time.sleep):
    if '--protocol=TCP' not in client or '--host=127.0.0.1' not in client:
        raise RuntimeError('Owned database readiness requires its final TCP listener')
    deadline = monotonic() + 90
    while True:
        remaining = deadline - monotonic()
        if remaining <= 0:
            raise RuntimeError('Owned MariaDB startup timeout')
        try:
            result = execute(client + ['-e', 'SELECT 1'], check=False, timeout=remaining)
        except subprocess.TimeoutExpired as failure:
            raise RuntimeError('Owned MariaDB startup timeout') from failure
        remaining = deadline - monotonic()
        if remaining <= 0:
            raise RuntimeError('Owned MariaDB startup timeout')
        if result.returncode == 0:
            return
        sleep(min(1, remaining))
