#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Reject prebuilt CARLOS WARs that still apply DBCP abandoned-lease settings."""
import base64
import hashlib
import json
from pathlib import Path
import sys
import zipfile

from defusedxml import ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
CLASSES = 'WEB-INF/classes/'
UTILITY = 'io/github/carlos_emr/carlos/utility/'
BEAN = '{http://www.springframework.org/schema/beans}bean'


def bindings(source):
    # Include both sides of each binding. A new setter can still read a retired DBCP key.
    return sorted((item.get('name', ''), item.get('value', '')) for item in source.findall('{*}property'))


def check(path):
    with zipfile.ZipFile(path) as war:
        names = war.namelist()
        config = war.read(CLASSES + 'spring_jpa.xml')
        if b'\x00' in config or b'<!DOCTYPE' in config or b'<!ENTITY' in config:
            raise ValueError('Unexpected NUL bytes or XML entities in spring_jpa.xml')
        sources = ET.fromstring(config, forbid_dtd=True).findall(BEAN + "[@id='dataSource']")
        if (len(sources) != 1 or sources[0].get('class') != UTILITY.replace('/', '.') + 'CarlosDataSource'
                or sources[0].get('destroy-method') != 'close'):
            raise ValueError('spring_jpa.xml must bind dataSource to CarlosDataSource with close on shutdown')
        reference = ET.parse(ROOT / 'src/main/resources/spring_jpa.xml', forbid_dtd=True)
        expected = reference.find(BEAN + "[@id='dataSource']")
        if expected is None or bindings(sources[0]) != bindings(expected):
            raise ValueError('JDBC property bindings differ from the packaged Spring configuration')
        for name in ('CarlosDataSource', 'CarlosConnectionFactory', 'CarlosDriverConnectionFactory',
                     'CarlosConnectionCheckout', 'CarlosHikariPoolBridge', 'ReportConnectionGate', 'ReportRun',
                     'ReportCapacityException', 'ForwardingConnection', 'ForwardingStatement',
                     'ForwardingPreparedStatement', 'ForwardingCallableStatement',
                     'ForwardingDatabaseMetaData', 'ForwardingResultSet'):
            if CLASSES + UTILITY + name + '.class' not in names:
                raise ValueError('Missing JDBC pool class: ' + name)

        jars = [name.removeprefix('WEB-INF/lib/') for name in names
                if name.startswith('WEB-INF/lib/') and name.count('/') == 2 and name.endswith('.jar')]
        if any(name.startswith(('commons-dbcp', 'commons-pool2-')) for name in jars):
            raise ValueError('WAR still ships Commons DBCP or Pool2')
        hikari = [name for name in jars if name.startswith('HikariCP-')]
        if len(hikari) != 1:
            raise ValueError('WAR must ship exactly one HikariCP jar')
        # HikariDataSource also exists in versions without the return-policy API.
        lock = json.loads((ROOT / 'dependencies-lock.json').read_text(encoding='utf-8'))
        expected_hashes = [dep['integrity'] for dep in lock['dependencies']
                           if dep['groupId'] == 'com.zaxxer' and dep['artifactId'] == 'HikariCP']
        with war.open('WEB-INF/lib/' + hikari[0]) as member:
            digest = hashlib.file_digest(member, 'sha512').digest()
        if expected_hashes != ['sha512:' + base64.b64encode(digest).decode('ascii')]:
            raise ValueError('WAR must contain the locked HikariCP jar')


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit('Usage: check-war-jdbc.py WAR')
    try:
        check(sys.argv[1])
    except (KeyError, OSError, ValueError, RuntimeError, EOFError, ET.ParseError, zipfile.BadZipFile) as error:
        sys.exit(f'CARLOS JDBC packaging check failed: {error}. Rebuild the WAR.')
