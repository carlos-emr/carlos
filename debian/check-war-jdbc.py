#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Reject prebuilt CARLOS WARs that still apply DBCP abandoned-lease settings."""
import sys
import xml.etree.ElementTree as ET
import zipfile

CLASSES = 'WEB-INF/classes/'
UTILITY = 'io/github/carlos_emr/carlos/utility/'
BEAN = '{http://www.springframework.org/schema/beans}bean'


def check(path):
    with zipfile.ZipFile(path) as war:
        names = war.namelist()
        config = war.read(CLASSES + 'spring_jpa.xml')
        if b'\x00' in config or b'<!DOCTYPE' in config or b'<!ENTITY' in config:
            raise ValueError('Unexpected NUL bytes or XML entities in spring_jpa.xml')
        sources = ET.fromstring(config).findall(BEAN + "[@id='dataSource']")
        if (len(sources) != 1 or sources[0].get('class') != UTILITY.replace('/', '.') + 'CarlosDataSource'
                or sources[0].get('destroy-method') != 'close'):
            raise ValueError('spring_jpa.xml must bind dataSource to CarlosDataSource with close on shutdown')
        properties = {item.get('name', '') for item in sources[0].findall('{*}property')}
        required = {'minIdle', 'maxLifetimeMillis', 'keepaliveTimeMillis', 'leakDetectionThresholdMillis'}
        legacy = {'maxIdle', 'validationQuery', 'maxOpenPreparedStatements', 'poolPreparedStatements'}
        if properties & legacy or any('abandoned' in name.lower() for name in properties):
            raise ValueError('Legacy JDBC property on CarlosDataSource')
        if required - properties:
            raise ValueError('Missing JDBC property: ' + ', '.join(sorted(required - properties)))
        for name in ('CarlosDataSource', 'CarlosConnectionFactory', 'CarlosDriverConnectionFactory',
                     'CarlosConnectionCheckout', 'CarlosHikariPoolBridge', 'ForwardingConnection',
                     'ForwardingStatement', 'ForwardingPreparedStatement', 'ForwardingCallableStatement',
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
        with war.open('WEB-INF/lib/' + hikari[0]) as member, zipfile.ZipFile(member) as jar:
            if 'com/zaxxer/hikari/HikariDataSource.class' not in jar.namelist():
                raise ValueError('Missing HikariDataSource in ' + hikari[0])


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit('Usage: check-war-jdbc.py WAR')
    try:
        check(sys.argv[1])
    except (KeyError, OSError, ValueError, RuntimeError, EOFError, ET.ParseError, zipfile.BadZipFile) as error:
        sys.exit(f'CARLOS JDBC packaging check failed: {error}. Rebuild the WAR.')
