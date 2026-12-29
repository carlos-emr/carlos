# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Check the JDBC payload supplied through CARLOS_WAR."""
import base64
import hashlib
import io
import json
import shutil
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[3]
CONFIG = 'WEB-INF/classes/spring_jpa.xml'
UTILITY = 'WEB-INF/classes/io/github/carlos_emr/carlos/utility/'
HIKARI = 'WEB-INF/lib/HikariCP-7.0.2.jar'
DBCP = 'WEB-INF/lib/commons-dbcp2-2.14.0.jar'


def archive(entries):
    data = io.BytesIO()
    with zipfile.ZipFile(data, 'w', zipfile.ZIP_DEFLATED) as output:
        for name, content in entries.items():
            output.writestr(name, content)
    return data.getvalue()


class CarlosJdbcWarTest(unittest.TestCase):
    def setUp(self):
        self.entries = {
            CONFIG: (ROOT / 'src/main/resources/spring_jpa.xml').read_bytes(),
            HIKARI: archive({'com/zaxxer/hikari/HikariDataSource.class': b'fixture'}),
        }
        for name in ('CarlosDataSource', 'CarlosConnectionFactory', 'CarlosDriverConnectionFactory',
                     'CarlosConnectionCheckout', 'CarlosHikariPoolBridge', 'ReportConnectionGate', 'ReportRun',
                     'ReportCapacityException', 'ForwardingConnection', 'ForwardingStatement',
                     'ForwardingPreparedStatement', 'ForwardingCallableStatement',
                     'ForwardingDatabaseMetaData', 'ForwardingResultSet'):
            self.entries[UTILITY + name + '.class'] = b'fixture'

    def check(self, entries, refusal=None, *, reference=None):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            war = root / 'carlos.war'
            war.write_bytes(archive(entries))
            # A tiny locked dependency keeps the packaging tests independent of Maven.
            digest = base64.b64encode(hashlib.sha512(self.entries[HIKARI]).digest()).decode('ascii')
            (root / 'dependencies-lock.json').write_text(json.dumps({'dependencies': [{
                'groupId': 'com.zaxxer', 'artifactId': 'HikariCP', 'integrity': 'sha512:' + digest
            }]}), encoding='utf-8')
            checker = root / 'debian/check-war-jdbc.py'
            checker.parent.mkdir()
            shutil.copyfile(ROOT / 'debian/check-war-jdbc.py', checker)
            config = root / 'src/main/resources/spring_jpa.xml'
            config.parent.mkdir(parents=True)
            config.write_bytes(self.entries[CONFIG] if reference is None else reference)
            result = subprocess.run([sys.executable, checker, war],
                                    capture_output=True, text=True)
            self.assertEqual(result.returncode, 1 if refusal else 0, result.stderr)
            if refusal:
                self.assertIn(refusal, result.stderr)

    def test_current_wiring_and_pool_are_accepted(self):
        self.check(self.entries)

    def test_rejects_a_document_type_in_either_spring_configuration(self):
        with_dtd = self.entries[CONFIG].replace(b'<beans ', b'<!DOCTYPE beans>\n<beans ', 1)
        self.check({**self.entries, CONFIG: with_dtd}, 'Unexpected NUL bytes or XML entities')
        self.check(self.entries, 'DTDForbidden', reference=with_dtd)

    def test_build_checks_the_selected_war(self):
        rules = (ROOT / 'debian/rules').read_text(encoding='utf-8')
        build = rules.split('override_dh_auto_build:', 1)[1].split('override_dh_auto_clean:', 1)[0]
        self.assertIn('\tpython3 $(CURDIR)/debian/check-war-jdbc.py $(BUILDDIR)/carlos.war\n', build)

    def test_old_wiring_is_refused_even_if_new_classes_are_present(self):
        old = self.entries[CONFIG].replace(b'CarlosDataSource', b'OscarTrackingBasicDataSource')
        self.check({CONFIG: old, UTILITY + 'OscarTrackingBasicDataSource.class': b'fixture',
                    DBCP: archive({})}, 'must bind dataSource')
        self.check({**self.entries, CONFIG: old}, 'must bind dataSource')

    def test_mixed_spring_properties_are_refused(self):
        for name in (b'maxIdle', b'validationQuery', b'removeAbandonedOnBorrow', b'poolPreparedStatements'):
            with self.subTest(legacy=name):
                config = self.entries[CONFIG].replace(b'</bean>', b'<property name="' + name + b'" value="1"/></bean>', 1)
                self.check({**self.entries, CONFIG: config}, 'JDBC property bindings')
        config = self.entries[CONFIG].replace(b'name="minIdle"', b'name="maxIdle"')
        self.check({**self.entries, CONFIG: config}, 'JDBC property bindings')
        config = self.entries[CONFIG].replace(b'name="minIdle"', b'name="other"')
        self.check({**self.entries, CONFIG: config}, 'JDBC property bindings')

    def test_retired_placeholders_and_stale_hikari_are_refused(self):
        for key, legacy in ((b'db_min_idle:0', b'db_max_idle'), (b'db_max_wait', b'db_remove_abandoned_timeout')):
            with self.subTest(legacy=legacy):
                config = self.entries[CONFIG].replace(key, legacy)
                self.check({**self.entries, CONFIG: config}, 'JDBC property bindings')
        stale = archive({'com/zaxxer/hikari/HikariDataSource.class': b'old API'})
        self.check({**self.entries, HIKARI: stale}, 'locked HikariCP')

    def test_incomplete_or_mixed_pool_is_refused(self):
        for name in self.entries.keys() - {CONFIG}:
            with self.subTest(missing=name):
                entries = self.entries.copy()
                del entries[name]
                self.check(entries, 'exactly one HikariCP' if name == HIKARI else 'Missing JDBC pool class')
        self.check({**self.entries, HIKARI: archive({})}, 'locked HikariCP')
        self.check({**self.entries, 'WEB-INF/lib/HikariCP-6.2.1.jar': archive({})}, 'exactly one HikariCP')
        for name in (DBCP, 'WEB-INF/lib/commons-pool2-2.13.1.jar'):
            with self.subTest(legacy=name):
                self.check({**self.entries, name: archive({})}, 'Commons DBCP or Pool2')
