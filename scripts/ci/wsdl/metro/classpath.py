# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Build an isolated Metro classpath from the extracted WAR, test dependencies and standalone POM."""
from pathlib import Path
import os
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from providers import classpath, inventory


def artifact(jar):
    # Match artifact names, including distinct ASM modules, regardless of the resolved version.
    return re.split(r"-(?=\d)", jar.stem, maxsplit=1)[0]


web, stage = map(Path, sys.argv[1:])
# Keep REST and the shared transports. Remove the entire CXF SOAP and WSDL stack.
rest = {"cxf-core", "cxf-rt-frontend-jaxrs", "cxf-rt-transports-http", "cxf-rt-security",
        "cxf-rt-features-logging", "cxf-rt-rs-client", "cxf-rt-transports-local"}
war = sorted((web / "lib").glob("*.jar"))
extras = classpath(stage / "extras.cp")
# Keep the WAR's shared versions, then resolve every remaining Metro runtime module
# (including PFL's ASM dependencies) before adding test/provided-only libraries.
shared = {artifact(jar) for jar in war}
runtime = [jar for jar in classpath(stage / "metro.cp") if artifact(jar) not in shared]
supplied = {artifact(jar) for jar in runtime}
added = [jar.name for jar in runtime if jar not in extras]
libs = []
removed = []
for jar in [*war, *runtime, *(jar for jar in extras if artifact(jar) not in supplied)]:
    if jar.name.startswith("wsdl4j-"):
        removed.append(jar.name)
        continue
    if jar.name.startswith("cxf-") and artifact(jar) not in rest:
        removed.append(jar.name)
        continue
    libs.append(jar)
(stage.parent / "libraries.txt").write_text(
    "".join(f"- {name}\n" for name in removed) + "".join(f"+ {name}\n" for name in added))
paths = [stage / "classes", Path("target/test-classes"), web / "classes", *libs]
for package, owners in inventory(paths).items():
    if owners:
        raise SystemExit(f"Unwanted provider for {package}: {list(owners)}")
print(os.pathsep.join(map(str, paths)))
