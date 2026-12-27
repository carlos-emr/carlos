# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Build an isolated Metro classpath from the extracted WAR, test dependencies and standalone POM."""
from pathlib import Path
import os
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from providers import classpath, inventory

web, stage = map(Path, sys.argv[1:])
# Keep REST and the shared transports. Remove the entire CXF SOAP and WSDL stack.
rest = {"cxf-core", "cxf-rt-frontend-jaxrs", "cxf-rt-transports-http", "cxf-rt-security",
        "cxf-rt-features-logging", "cxf-rt-rs-client", "cxf-rt-transports-local"}
libs = []
removed = []
added = []
for jar in [*sorted((web / "lib").glob("*.jar")), *classpath(stage / "extras.cp")]:
    if jar.name.startswith("wsdl4j-"):
        removed.append(jar.name)
        continue
    if jar.name.startswith("cxf-") and jar.stem.rsplit("-", 1)[0] not in rest:
        removed.append(jar.name)
        continue
    libs.append(jar)
for jar in classpath(stage / "metro.cp"):
    if jar.name.startswith(("jaxws-rt-", "ha-api-", "management-api-", "gmbal-api-only-", "pfl-",
                            "streambuffer-", "mimepull-", "FastInfoset-")):
        libs.append(jar)
        added.append(jar.name)
(stage.parent / "libraries.txt").write_text(
    "".join(f"- {name}\n" for name in removed) + "".join(f"+ {name}\n" for name in added))
paths = [stage / "classes", Path("target/test-classes"), web / "classes", *libs]
for package, owners in inventory(paths).items():
    if owners:
        raise SystemExit(f"Unwanted provider for {package}: {list(owners)}")
print(os.pathsep.join(map(str, paths)))
