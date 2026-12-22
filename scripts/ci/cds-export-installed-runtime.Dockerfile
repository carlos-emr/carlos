# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
FROM ubuntu:26.04@sha256:19fcd1bf268f02b60aca3bd30bd8a6d9a11759a430e32921833e65f16d87348a AS cli-builder
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential debhelper dpkg-dev python3 python3-bcrypt groff-base ca-certificates \
    && rm -rf /var/lib/apt/lists/*
COPY cli /tmp/carlos-ctl
WORKDIR /tmp/carlos-ctl
# This is the companion's actual Debian build, including its own tests.
RUN dpkg-buildpackage -us -uc -b

FROM ubuntu:26.04@sha256:19fcd1bf268f02b60aca3bd30bd8a6d9a11759a430e32921833e65f16d87348a
ENV DEBIAN_FRONTEND=noninteractive
# nosemgrep: java.vulnerable-components.docker-java-jdk-install-openjdk-avx512-base64.docker-java-jdk-install-openjdk-avx512-base64 -- build enforces openjdk-25-jre-headless >= 25.0.5.1+2-1~26.04.1 (USN-9157-1 / CVE-2026-114938)
RUN apt-get update && apt-get install -y --no-install-recommends \
    openjdk-25-jdk-headless tomcat11 openssl python3 python3-bcrypt python3-defusedxml \
    mariadb-client libxml2-utils util-linux procps strace ca-certificates \
    && jre_version="$(dpkg-query -W -f='${Version}' openjdk-25-jre-headless)" \
    && echo "Installed OpenJDK runtime: $jre_version" \
    && dpkg --compare-versions "$jre_version" ge '25.0.5.1+2-1~26.04.1' \
    && rm -rf /var/lib/apt/lists/*
COPY --from=cli-builder /tmp/carlos-ctl_*_all.deb /tmp/cli-package/
RUN apt-get update && apt-get install -y --no-install-recommends /tmp/cli-package/*.deb \
    && rm -rf /tmp/cli-package /var/lib/apt/lists/* \
    && groupadd --system carlos \
    && useradd --system --gid carlos --home-dir /var/lib/carlos-emr --create-home --shell /usr/sbin/nologin carlos
WORKDIR /workspace
# Match the actual installed CLI's deliberately minimal process locale. Tomcat
# separately matches the CLI bootstrap's explicit clinical default time zone.
ENV LANG=C.UTF-8 LC_ALL=C.UTF-8
USER carlos
CMD ["sleep", "infinity"]
