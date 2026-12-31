# Minimal environment for building the CARLOS release WAR and CycloneDX SBOM.
#
# publish-release.yml builds this image from the TAGGED source and runs the
# release `mvn package` inside it. It used to build the full development
# container (.devcontainer/development) for that: the same JDK, but also
# Node, Playwright browsers, Go tooling and several AI CLIs fetched from the
# network at build time, none of which the WAR build uses, at ~5 minutes per
# release. This image keeps the two properties the release process relies on
#   * the toolchain comes from the tagged tree (this file), and
#   * the JDK is the digest-pinned base image below --
# and nothing else. Maven and git come from the base image's Ubuntu archive,
# exactly as they do in the development container.
#
# Lives under .github/ with the other CI-owned configuration (pmd/, spotbugs/,
# codeql/). The top-level release/ directory holds reference data and scripts.
#
# KEEP THE BASE DIGEST IN SYNC with .devcontainer/development/Dockerfile so the
# release and development builders declare the same JDK base image.
#
# License:
# This file is part of the CARLOS EMR project and is subject to the licensing
# terms outlined in the repository's LICENSE file.
# nosemgrep: java.vulnerable-components.docker-java-image-openjdk-avx512-base64-affected.docker-java-image-openjdk-avx512-base64-affected -- pinned digest contains patched Temurin jdk-25.0.5.1+2 (CVE-2026-114938)
FROM tomcat:11.0.29-jdk25-temurin@sha256:94e91501407ed6da44f0fce35e20808922fdab488d9a1643994bdcdd4335d1cc

# Keep the scanner exception tied to a runtime with the CVE-2026-114938 fix.
RUN set -eu; \
    java_properties="$(java -XshowSettings:properties -version 2>&1)"; \
    java_runtime_version="$(printf '%s\n' "$java_properties" | awk '$1 == "java.runtime.version" && $2 == "=" { print $3 }')"; \
    if ! dpkg --compare-versions "${java_runtime_version%-LTS}" ge '25.0.5.1+2'; then \
        echo 'The release builder requires Temurin 25.0.5.1+2 or newer.' >&2; \
        exit 1; \
    fi

ENV DEBIAN_FRONTEND=noninteractive \
    LANG=C.UTF-8

# Maven and git come from the base image's Ubuntu archive, unpinned, exactly
# as they do in the development container that verifies every PR. Pinning
# apt versions here would break the build the moment the archive supersedes
# them (Ubuntu keeps no old versions). The dependency lock and pom constrain
# artifacts and plugin versions; unpinned archive tooling still means builds
# are not guaranteed to produce identical WAR bytes across time.
RUN apt-get update \
    && apt-get install -y --no-install-recommends maven git ca-certificates \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /workspace
