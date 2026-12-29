# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Tests for scripts/legal/relicense_gpl3_headers.py (release/2026.08 GPL-2+ to GPL-3+ headers).

Every fixture is synthetic. The rule under test: a file-level notice that grants GPL version 2
*or any later version* becomes version 3 or any later version; a GPL-2-only, LGPL, AGPL, excluded
or below-the-header notice is never changed.
"""
from __future__ import annotations

import difflib
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import relicense_gpl3_headers as rl  # noqa: E402

# Assembled from pieces so scripts/ci/check_gpl2_only_compliance.py, which reads whole files for
# these markers, does not take this test's fixtures for real GPL-2.0-only notices.
GPL2_ONLY_SPDX = "GPL-2.0-" + "only"
INDIVICA_MARKER = "indivica" + ".ca/gplv2"

MCMASTER_HEADER = (
    "/**\n"
    " * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.\n"
    " * This software is published under the GPL GNU General Public License.\n"
    " * This program is free software; you can redistribute it and/or\n"
    " * modify it under the terms of the GNU General Public License\n"
    " * as published by the Free Software Foundation; either version 2\n"
    " * of the License, or (at your option) any later version.\n"
    " *\n"
    " * This program is distributed in the hope that it will be useful,\n"
    " * but WITHOUT ANY WARRANTY; without even the implied warranty of\n"
    " * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the\n"
    " * GNU General Public License for more details.\n"
    " *\n"
    " * You should have received a copy of the GNU General Public License\n"
    " * along with this program; if not, write to the Free Software\n"
    " * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.\n"
    " */\n"
    "package io.github.carlos_emr.carlos.fake;\n"
)


def changed_lines(before: bytes, after: bytes) -> list[str]:
    a = before.decode("latin-1").splitlines(keepends=True)
    b = after.decode("latin-1").splitlines(keepends=True)
    return [line for line in difflib.ndiff(a, b) if line.startswith(("- ", "+ "))]


class RewriteTest(unittest.TestCase):

    def assertRewrites(self, before: str, after: str, path: str = "src/main/java/Fake.java") -> None:
        data = before.encode("utf-8")
        verdict = rl.classify(path, data)
        self.assertEqual("rewrite", verdict.kind, verdict)
        self.assertEqual(after.encode("utf-8"), rl.rewrite(path, data))

    def assertUnchanged(self, text: str, kind: str, path: str = "src/main/java/Fake.java") -> None:
        data = text.encode("utf-8")
        self.assertEqual(kind, rl.classify(path, data).kind)
        self.assertEqual(data, rl.rewrite(path, data))

    def test_shouldRewriteVersionOnly_whenLongOscarHeader(self):
        data = MCMASTER_HEADER.encode()
        out = rl.rewrite("src/main/java/Fake.java", data)
        self.assertEqual(
            ["-  * as published by the Free Software Foundation; either version 2\n",
             "+  * as published by the Free Software Foundation; either version 3\n"],
            changed_lines(data, out))

    def test_shouldRewriteSpdx_whenTrailingPunctuation(self):
        for suffix in ("", ".", " --", ")", ". Copyright (C) 2026 CARLOS Contributors. --"):
            with self.subTest(suffix=suffix):
                self.assertRewrites(
                    f"# SPDX-License-Identifier: GPL-2.0-or-later{suffix}\necho hi\n",
                    f"# SPDX-License-Identifier: GPL-3.0-or-later{suffix}\necho hi\n",
                    path="scripts/fake.sh")

    def test_shouldRewriteSpdxPlusForm_toOrLater(self):
        self.assertRewrites("// SPDX-License-Identifier: GPL-2.0+\nvar a;\n",
                            "// SPDX-License-Identifier: GPL-3.0-or-later\nvar a;\n", path="fake.js")

    def test_shouldRewrite_whenNoticeWrapsAcrossCommentStyles(self):
        cases = {
            "fake.sh": "#!/bin/sh\n# either version 2\n# of the License, or (at your option) any later version.\n",
            "fake.sql": "-- either version 2\n-- of the License, or (at your option) any later version.\nSELECT 1;\n",
            "fake.jsp": "<%--\n    either version 2\n    of the License, or (at your option) any later version.\n--%>\n<html/>\n",
            "fake.xml": "<?xml version=\"1.0\"?>\n<!--\n either version 2\n of the License, or (at your option) any later version.\n-->\n<a/>\n",
            "Fake.java": "//  * as published by the Free Software Foundation; either version 2\n//  * of the License, or (at your option) any later version.\nclass A {}\n",
            "fake.properties": "# either version 2\n# of the License, or (at your option) any later version.\nkey=value\n",
            "fake.md": "<!--\neither version 2\nof the License, or (at your option) any later version.\n-->\n# Title\n",
        }
        for path, text in cases.items():
            with self.subTest(path=path):
                self.assertRewrites(text, text.replace("version 2\n", "version 3\n"), path=path)

    def test_shouldRewriteShortForms_forEachCatalogueVariant(self):
        cases = [
            ("under version 2 of the License, or (at your option) any later version.",
             "under version 3 of the License, or (at your option) any later version."),
            ("Foundation; version 2 of the License, or (at your option) any later version.",
             "Foundation; version 3 of the License, or (at your option) any later version."),
            ("Foundation, either version 2 of the License, or (at your option) any later version.",
             "Foundation, either version 3 of the License, or (at your option) any later version."),
            ("Copyright (c) 2026 CARLOS Contributors. GPL version 2 or later.",
             "Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later."),
            ("under the GNU General Public License, version 2 or later.",
             "under the GNU General Public License, version 3 or later."),
            ("under the GNU General Public License version 2 or (at your option) any later version.",
             "under the GNU General Public License version 3 or (at your option) any later version."),
            ("of the GNU General Public License version 2, or (at your option) any later version.",
             "of the GNU General Public License version 3, or (at your option) any later version."),
            ("under the GNU General Public License, version 2 or any later version.",
             "under the GNU General Public License, version 3 or any later version."),
            ("the GNU General Public Licence (GPL), version 2 or, at your option, any later version.",
             "the GNU General Public Licence (GPL), version 3 or, at your option, any later version."),
            ("All Rights Reserved. Published under GPL v2 or later.",
             "All Rights Reserved. Published under GPL v3 or later."),
            ("Licensed GPLv2 or later.", "Licensed GPLv3 or later."),
            ("Copyright Fake Person, GPL v2+.", "Copyright Fake Person, GPL v3+."),
            ("Released GPLv2+ and GPL2+.", "Released GPLv3+ and GPL3+."),
            ("Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.",
             "Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later."),
        ]
        for before, after in cases:
            with self.subTest(before=before):
                self.assertRewrites(f"/*\n * {before}\n */\nclass A {{}}\n", f"/*\n * {after}\n */\nclass A {{}}\n")

    def test_shouldRefuse_whenSpdxGpl2Only(self):
        self.assertUnchanged(f"# SPDX-License-Identifier: {GPL2_ONLY_SPDX}\nx=1\n", "gpl2-only", path="fake.py")

    def test_shouldRefuse_whenGplVersion2WithoutLater(self):
        self.assertUnchanged(
            "/*\n * modify it under the terms of the GNU General Public License\n"
            " * as published by the Free Software Foundation; version 2 of the License.\n */\nclass A {}\n",
            "gpl2-only")

    def test_shouldRefuseWholeFile_whenDualHeaderWithGpl2OnlyMarker(self):
        self.assertUnchanged(
            f"/* SPDX-License-Identifier: GPL-2.0-or-later\n * {INDIVICA_MARKER} */\nclass A {{}}\n",
            "gpl2-only")

    def test_shouldLeave_whenLgpl21(self):
        self.assertUnchanged(
            "/*\n    This library is free software; you can redistribute it under the terms of the\n"
            "    GNU Lesser General Public License as published\n"
            "    by the Free Software Foundation; either version 2.1 of the License,\n"
            "    or (at your option) any later version.\n*/\nvar a;\n",
            "other-licence", path="fake.js")

    def test_shouldLeave_whenAgplHeader(self):
        self.assertUnchanged(
            "/*\n * GNU Affero General Public License as published by the Free Software Foundation;"
            " either version 3\n * of the License, or (at your option) any later version.\n"
            " * SPDX-License-Identifier: AGPL-3.0-or-later\n */\nclass A {}\n",
            "no-notice")

    def test_shouldLeave_whenGpl2PlusMixedWithAgpl(self):
        self.assertUnchanged(
            "/*\n * GPL GNU General Public License; either version 2\n"
            " * of the License, or (at your option) any later version.\n"
            " * SPDX-License-Identifier: AGPL-3.0-or-later\n */\nvar a;\n",
            "other-licence", path="fake.js")

    def test_shouldLeave_whenMatchBelowHeaderRegion(self):
        text = ("# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later\n"
                "import x\n"
                'FIXTURE = b"/* GNU General Public License, version 2 or (at your option) any later version. */"\n'
                'SPDX = "SPDX-License-Identifier: GPL-2.0-or-later"\n')
        out = rl.rewrite("scripts/fake.py", text.encode()).decode()
        self.assertIn("SPDX-License-Identifier: GPL-3.0-or-later\nimport x", out)
        self.assertIn('b"/* GNU General Public License, version 2 or (at your option) any later version. */"', out)
        self.assertIn('SPDX = "SPDX-License-Identifier: GPL-2.0-or-later"', out)
        verdict = rl.classify("scripts/fake.py", text.encode())
        self.assertEqual([3, 4], verdict.residual_lines)

    def test_shouldLeave_whenMarkdownBulletMentionsLicence(self):
        self.assertUnchanged("# Notes\n\n* CARLOS was GPL v2 or later.\n", "no-notice", path="docs/fake.md")

    def test_shouldPreserveBytes_whenCrlfBomOrLatin1(self):
        crlf = b"\xef\xbb\xbf/*\r\n * Caf\xe9 either version 2\r\n * of the License, or (at your option) any later version.\r\n */\r\n"
        self.assertEqual(crlf.replace(b"version 2\r", b"version 3\r"), rl.rewrite("Fake.java", crlf))

    def test_shouldBeIdempotent_whenAppliedTwice(self):
        once = rl.rewrite("Fake.java", MCMASTER_HEADER.encode())
        self.assertEqual(once, rl.rewrite("Fake.java", once))
        self.assertEqual("no-notice", rl.classify("Fake.java", once).kind)

    def test_shouldIgnoreJavadocVersionTag_whenAfterPackageLine(self):
        text = MCMASTER_HEADER + "\n/**\n * Messenger action.\n * @version 2.0 Struts2 migration\n */\nclass A {}\n"
        self.assertRewrites(text, text.replace("either version 2\n", "either version 3\n"))

    def test_shouldRewrite_whenHeaderFollowsImports(self):
        text = ("package a;\nimport java.util.List;\nimport static a.B.*;\n/*\n either version 2\n"
                " of the License, or (at your option) any later version.\n*/\nclass A {}\n")
        self.assertRewrites(text, text.replace("version 2\n", "version 3\n"))

    def test_shouldRewrite_whenScriptletCommentOpener(self):
        text = "<%/*\n * either version 2\n * of the License, or (at your option) any later version.\n */%>\n<html/>\n"
        self.assertRewrites(text, text.replace("version 2\n", "version 3\n"), path="fake.jspf")

    def test_shouldRewrite_whenHeaderFollowsMultiLineDoctype(self):
        text = ('<?xml version="1.0"?>\n<!DOCTYPE taglib\n    PUBLIC "-//FAKE//DTD 1.2//EN"\n'
                '    "http://fake.example/fake.dtd">\n<!--\n either version 2 \n'
                ' of the License, or (at your option) any later version.\n-->\n<taglib/>\n')
        self.assertRewrites(text, text.replace("version 2 \n", "version 3 \n"), path="fake.tld")

    def test_shouldTreatWholeFileAsHeader_whenHeaderTemplate(self):
        text = "Copyright (c) FAKE.\nas published by the Free Software Foundation; either version 2\nof the License, or (at your option) any later version.\n"
        self.assertRewrites(text, text.replace("version 2\n", "version 3\n"), path="utils/headers/fake.txt")

    def test_shouldStopHeader_atFirstCodeLine(self):
        text = "class A {}\n// SPDX-License-Identifier: GPL-2.0-or-later\nclass B {}\n"
        self.assertUnchanged(text, "no-notice")
        self.assertEqual([2], rl.classify("Fake.java", text.encode()).residual_lines)

    def test_shouldRewriteEveryHeaderBlock_whenJspHasTwoBlocksAndDirectives(self):
        text = ('<%@ page contentType="text/html" %>\n<%--\n either version 2\n'
                ' of the License, or (at your option) any later version.\n--%>\n'
                "<%--\n Notes.\n--%>\n/*\n* either version 2\n* of the License, or (at your option) any later version. *\n*/\n"
                "<html/>\n")
        self.assertRewrites(text, text.replace("version 2\n", "version 3\n"), path="fake.jsp")

    def test_shouldRewrite_whenHeaderFollowsPackageLine(self):
        text = "package a.b;\n" + MCMASTER_HEADER.replace("package io.github.carlos_emr.carlos.fake;\n", "class A {}\n")
        self.assertRewrites(text, text.replace("either version 2\n", "either version 3\n"))

    def test_shouldRewrite_whenJspHeaderFollowsDirectivesOnSameLine(self):
        text = ('<%@ page import="a.B" %><%--\n\n either version 2\n'
                ' of the License, or (at your option) any later version.\n--%>\n'
                '<%@ taglib uri="carlos" prefix="carlos" %>\n<fmt:setBundle basename="oscarResources"/>\n'
                "<%--\n either version 2\n of the License, or (at your option) any later version.\n--%>\n<html/>\n")
        self.assertRewrites(text, text.replace("version 2\n", "version 3\n"), path="fake.jsp")

    def test_shouldNotRefuse_whenApacheLicenceVersion2(self):
        self.assertUnchanged(
            "<!--\n  The ASF licenses this file to You under the Apache License, Version 2.0\n-->\n<a/>\n",
            "no-notice", path="fake.xml")

    def test_shouldRefuse_whenDualMitGplVersion2(self):
        self.assertUnchanged("/*!\n * Dual licensed under the MIT or GPL Version 2 licenses.\n */\nvar a;\n",
                             "gpl2-only", path="fake.js")

    def test_shouldSkip_whenPathExcluded(self):
        for path in ("database/mysql/migration/common/V1.0.58__fake.sql",
                     "src/main/java/db/migration/common/V1_0_59_72__Convert_phone_numbers.java",
                     ".github/workflows/fake.yml",
                     "src/main/webapp/library/fake/fake.js",
                     "docs/legal/relicensing/fake.md"):
            with self.subTest(path=path):
                self.assertUnchanged("-- SPDX-License-Identifier: GPL-2.0-or-later\n", "excluded", path=path)

    def test_shouldSkip_whenBinary(self):
        self.assertEqual("excluded", rl.classify("fake.bin", b"\x00\x01GPL-2.0-or-later").kind)


if __name__ == "__main__":
    unittest.main()
