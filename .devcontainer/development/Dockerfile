FROM tomcat:11.0.29-jdk25-temurin@sha256:94e91501407ed6da44f0fce35e20808922fdab488d9a1643994bdcdd4335d1cc

# bash with pipefail, not the default /bin/sh (dash), for EVERY RUN below.
#
# This is not style. `curl -fsSL <url> | bash -` under a shell without pipefail reports the exit
# status of the LAST command in the pipeline — bash, which happily exits 0 on empty input — so a
# curl that failed with 403 looked like success and the `&&` chain carried on. That is exactly how
# the Node install silently produced a container with no npm: NodeSource now answers 403 to CI
# runners, curl wrote nothing, bash succeeded, and apt fell back to Ubuntu's nodejs (which packages
# npm separately). The build then died several commands later on `npm: not found`, naming a symptom
# rather than the cause.
#
# With pipefail the pipeline fails at the curl, at the line that is actually wrong. Several other
# steps here use the same `curl | ...` shape and were masked the same way.
SHELL ["/bin/bash", "-o", "pipefail", "-c"]

# Compose selects amd64 for the browser/driver pair, including on Apple Silicon.
# Fail direct native ARM64 builds before downloading tools with misleading path errors.
RUN test "$(dpkg --print-architecture)" = amd64 || { \
      echo "ERROR: the CARLOS development browser requires linux/amd64; build with --platform=linux/amd64 or use .devcontainer/docker-compose.yml." >&2; \
      exit 1; \
    }

# Set environment variables for Tomcat
ENV CATALINA_HOME /usr/local/tomcat
ENV PATH $CATALINA_HOME/bin:$PATH
# ENV CATALINA_OPTS="--add-opens java.base/java.net=ALL-UNNAMED -agentlib:jdwp=transport=dt_socket,address=8000,server=y,suspend=n"
ENV CATALINA_OPTS="--add-opens java.base/java.net=ALL-UNNAMED -Djava.awt.headless=true -Dcarlos_override_properties=/root/carlos.properties -Djavamelody.system-actions-enabled=true"
# The eForm browser PDF renderer runs headless Chromium unsandboxed by default (Tomcat runs as root
# here and Chromium refuses to start its OS-level sandbox as root); this container IS the isolation
# boundary. No env var is needed for that default. To exercise Chromium's OS sandbox in a container
# that supports it (non-root user + unprivileged user namespaces), set EFORM_RENDER_SANDBOX=true;
# a sandboxed launch that cannot start then fails closed (see EFormBrowserPdfService.sandboxEnabled()).
ENV JPDA_OPTS="-agentlib:jdwp=transport=dt_socket,address=8000,server=y,suspend=n"
ENV JPDA_ADDRESS=8000
ENV JPDA_TRANSPORT=dt_socket

# Copy Tomcat installation from the official Tomcat image
COPY --from=tomcat:11.0.29-jdk25-temurin@sha256:94e91501407ed6da44f0fce35e20808922fdab488d9a1643994bdcdd4335d1cc /usr/local/tomcat $CATALINA_HOME

# Labels
LABEL author="CARLOS EMR Project" \
      version="1.0.0" \
      description="CARLOS EMR Docker Image for Development Environment"

ARG TOMCAT_PATH=/usr/local/tomcat
ARG DOCS_PATH='/home/oscar/development/volumes'
ARG OSCAR_DOCUMENT="${DOCS_PATH}/CarlosDocument"
ARG DB_DOCS="/db-data/documents"
ARG DOCS_DEST="/var/lib/CarlosDocument/carlos/document"
ARG EFORM_IMAGES_DIR="/var/lib/CarlosDocument/carlos/eform/images"

WORKDIR /workspace

# Retry wrapper for flaky package index mirrors in CI.
RUN cat <<'EOF' > /usr/local/bin/apt-install && chmod +x /usr/local/bin/apt-install
#!/usr/bin/env bash
set -eu
set -o pipefail

for attempt in 1 2 3; do
  if apt-get update -o Acquire::Retries=3 -o Acquire::http::Timeout=20 && \
     DEBIAN_FRONTEND=noninteractive apt-get install --no-install-recommends -y --fix-missing "$@"; then
    apt-get clean
    rm -rf /var/lib/apt/lists/*
    exit 0
  fi

  echo "apt install failed (attempt ${attempt}/3), retrying..."
  apt-get clean || true
  rm -rf /var/lib/apt/lists/*
  if [ "$attempt" -eq 3 ]; then
    exit 1
  fi
  sleep 5
done
EOF

# Install required packages including Playwright browser dependencies and clean up apt lists
# Note: Ubuntu 24.04 uses t64 packages (time_t 64-bit migration)
RUN /usr/local/bin/apt-install \
    dos2unix curl git wget apt-transport-https ca-certificates gnupg jq lsb-release \
    libjpeg-turbo8 \
    locales iputils-ping gettext fontconfig libc6 libfreetype6 libharfbuzz0b \
    libpng16-16t64 libssl-dev libstdc++6 libx11-6 libxcb1 libxext6 libxtst6 \
    libxrender1 libfontconfig1 libxi6 xfonts-75dpi xfonts-base zlib1g maven mariadb-client \
    nano openssh-client vim-tiny \
    python3 python3-pip \
    inotify-tools \
    fonts-roboto fonts-liberation fonts-noto-color-emoji

# Install Node.js from the official nodejs.org distribution, NOT NodeSource.
#
# deb.nodesource.com now answers 403 to CI runners (verified: 403 from the GitHub Actions build and
# from a developer machine), so `curl … | bash -` fetched nothing, added no apt repository, and
# `apt-install nodejs` quietly resolved to Ubuntu's nodejs 18. Ubuntu packages npm separately and
# apt-install passes --no-install-recommends, so npm was absent and the build failed later at
# `npm: not found`. Adding an apt repository over the network was the fragile part; this removes it.
#
# The official tarball is a fixed URL with a published checksum, so the install is reproducible and
# tamper-evident. `curl -f` turns an HTTP error into a non-zero exit, and the SHELL pipefail set at
# the top of this file means a failed download can no longer be masked by a later command in a pipe.
#
# Pinned deliberately: an unpinned "latest" reintroduces the moving target that broke this twice.
# Bumping it is a one-line change plus the matching per-arch checksums from
# https://nodejs.org/dist/v<version>/SHASUMS256.txt.
# .tar.gz, not .tar.xz: extracting xz needs the `xz` binary, which is not in this base image's
# default package set. A dry run of these exact commands failed on "xz: Cannot exec" — gzip is
# always present, so the gz tarball removes a dependency rather than adding one to apt.
# Keep the Node archive selection tied to the Docker build target architecture.
ENV NODE_VERSION=22.22.1
ENV NODE_SHA256_X64=07c8aafa60644fb81adefa1ee7da860eb1920851ffdc9a37020ab0be47fbc10e
ENV NODE_SHA256_ARM64=1d1690e9aba47e887a275abc6d8f7317e571a0700deaef493f768377e99155f5
RUN arch="$(dpkg --print-architecture)" \
    && case "$arch" in \
         amd64) node_arch=x64; node_sha256="${NODE_SHA256_X64}" ;; \
         arm64) node_arch=arm64; node_sha256="${NODE_SHA256_ARM64}" ;; \
         *) echo "ERROR: unsupported architecture for Node.js install: $arch" >&2; exit 1 ;; \
       esac \
    && curl -fsSLo /tmp/node.tar.gz "https://nodejs.org/dist/v${NODE_VERSION}/node-v${NODE_VERSION}-linux-${node_arch}.tar.gz" \
    && echo "${node_sha256}  /tmp/node.tar.gz" | sha256sum -c - \
    && tar -xzf /tmp/node.tar.gz -C /usr/local --strip-components=1 --no-same-owner \
    && rm /tmp/node.tar.gz \
    && node --version && npm --version \
    && case "$(node --version)" in \
         v${NODE_VERSION}) : ;; \
         *) echo "ERROR: expected Node v${NODE_VERSION}, got $(node --version)." >&2; exit 1 ;; \
       esac

# npm 10 resolves the pinned aliases and local argparse compatibility override.
# Keep this aligned with package.json and the script-regressions workflow.
RUN npm install --global npm@10.9.9 --ignore-scripts --no-audit --no-fund \
    && test "$(npm --version)" = 10.9.9

# Install GitHub CLI
RUN curl -fsSL https://cli.github.com/packages/githubcli-archive-keyring.gpg | dd of=/usr/share/keyrings/githubcli-archive-keyring.gpg \
    && chmod go+r /usr/share/keyrings/githubcli-archive-keyring.gpg \
    && echo "deb [arch=$(dpkg --print-architecture) signed-by=/usr/share/keyrings/githubcli-archive-keyring.gpg] https://cli.github.com/packages stable main" | tee /etc/apt/sources.list.d/github-cli.list > /dev/null \
    && /usr/local/bin/apt-install gh

# Install Go
RUN /usr/local/bin/apt-install golang-go

# Install javadoc2md utility for converting Javadoc to Markdown
RUN go install github.com/dburkart/javadoc2md/cmd/javadoc2md@latest

# Install Claude Code CLI (native binary) and Docusaurus
ENV PATH="${PATH}:/root/.local/bin"
RUN curl -fsSL https://claude.ai/install.sh | bash \
    && which npm && npm install -g @docusaurus/core @docusaurus/preset-classic

# Install Gemini CLI.
# The gemini-browser script intercepts xdg-open so OAuth URLs from any CLI
# (Gemini, Claude Code, etc.) display cleanly in the terminal for copy-paste
# (containers can't open desktop browsers). See the script header for
# details on OAuth handling and callback port forwarding.
RUN npm install -g @google/gemini-cli \
    && ln -sf /scripts/gemini-browser /usr/local/bin/xdg-open

# Install GitHub Copilot CLI (standalone coding agent with model selection)
RUN npm install -g @github/copilot && \
    echo "✅ GitHub Copilot CLI installed: $(copilot --version)"

# Install OpenAI Codex CLI (standalone coding agent)
ARG CODEX_CLI_VERSION=0.142.2
# Retry the npm fetch because CI occasionally hits transient ECONNRESET errors.
RUN for attempt in 1 2 3; do         npm install -g "@openai/codex@${CODEX_CLI_VERSION}" && break;         if [ "$attempt" -eq 3 ]; then exit 1; fi;         echo "Retrying @openai/codex install after transient npm failure (attempt $attempt)...";         sleep 5;     done &&     echo "✅ OpenAI Codex CLI installed: $(codex --version)"

ARG PLAYWRIGHT_VERSION=1.61.1

# Install Playwright globally first to ensure it's available.
# Keep this in sync with package.json, .mcp.json, and .devcontainer/PLAYWRIGHT_SETUP.md.
RUN npm install -g "playwright@${PLAYWRIGHT_VERSION}" && \
    echo "✅ Playwright CLI installed: $(playwright --version)"

# Install Playwright browsers (Chromium, Firefox) with system dependencies
# The CARLOS service uses amd64 so Playwright's Chrome for Testing and chromedriver match.
# Playwright 1.61+ supports the Ubuntu 26.04 base and its browser dependencies.
RUN playwright install --with-deps chromium firefox && \
    echo "✅ Playwright browsers installed (Chromium, Firefox)"

# chromedriver for the eForm PDF and measurement-chart renderer. CARLOS connects to a RUNNING
# chromedriver over loopback (eform_pdf_browser_service_url, default 127.0.0.1:9515) and no longer
# ships Selenium Manager to fetch one, so the devcontainer installs the driver that matches the
# Chrome for Testing build Playwright installed above (same version, same CDN) and `server start`
# runs it beside Tomcat. The browser path is config/shared/volumes/carlos.properties
# (eform_pdf_browser_chromium_path); keep its chromium-<revision> in step with PLAYWRIGHT_VERSION.
# The driver is pinned by version and SHA-256 like the Node archive above; Playwright 1.61.1 installs
# Chrome for Testing 149.0.7827.55. A Playwright bump fails here until both pins are updated.
ARG CHROMEDRIVER_VERSION=149.0.7827.55
ARG CHROMEDRIVER_SHA256=8684a9cb079391352021e93e6ddb2f2afa66feb327526f7c3ed316b5b1028aaf
RUN set -eu; \
    chrome="$(ls -d /root/.cache/ms-playwright/chromium-*/chrome-linux64/chrome | head -n 1)"; \
    version="$("$chrome" --version | grep -oE '[0-9]+(\.[0-9]+){3}')"; \
    if [ "$version" != "$CHROMEDRIVER_VERSION" ]; then \
      echo "ERROR: Playwright installed Chrome for Testing ${version}; set CHROMEDRIVER_VERSION and CHROMEDRIVER_SHA256 for it." >&2; \
      exit 1; \
    fi; \
    curl -fsSLo /tmp/chromedriver.zip "https://storage.googleapis.com/chrome-for-testing-public/${version}/linux64/chromedriver-linux64.zip"; \
    echo "${CHROMEDRIVER_SHA256}  /tmp/chromedriver.zip" | sha256sum -c -; \
    python3 -c "import zipfile; zipfile.ZipFile('/tmp/chromedriver.zip').extractall('/tmp/chromedriver')"; \
    install -m 0755 /tmp/chromedriver/chromedriver-linux64/chromedriver /usr/local/bin/chromedriver; \
    rm -rf /tmp/chromedriver /tmp/chromedriver.zip; \
    case "$(chromedriver --version)" in \
      "ChromeDriver ${version} "*) echo "✅ chromedriver ${version} installed" ;; \
      *) echo "ERROR: chromedriver does not match Chrome for Testing ${version}: $(chromedriver --version)" >&2; exit 1 ;; \
    esac

# Aider requires Python <3.13; Ubuntu 26.04 supplies Python 3.14. Let uv
# provide an isolated Python 3.12 instead of pip selecting an obsolete Aider.
ARG UV_VERSION=0.13.6
ARG AIDER_VERSION=0.86.2
RUN /usr/local/bin/apt-install pipx && \
    pipx install "uv==${UV_VERSION}" && \
    uv tool install --python 3.12 "aider-chat==${AIDER_VERSION}" && \
    aider --version && \
    pipx ensurepath

# Install Postfix and flock for local mail capture testing with default values.
RUN /usr/local/bin/apt-install postfix util-linux

# Give the Postfix pipe a dedicated identity and a tightly permissioned capture
# layout. The root-owned parent prevents the delivery user from replacing the
# lock or capture file; its private spool remains writable for atomic capture.
RUN groupadd --system carlos-mail && \
    useradd --system --gid carlos-mail --home-dir /nonexistent \
      --shell /usr/sbin/nologin carlos-mail && \
    install -d -o root -g carlos-mail -m 0750 /var/log/carlos-mail-capture && \
    install -d -o carlos-mail -g carlos-mail -m 0770 \
      /var/log/carlos-mail-capture/.spool && \
    install -o carlos-mail -g carlos-mail -m 0660 /dev/null \
      /var/log/carlos-mail-capture/messages.eml && \
    install -o carlos-mail -g carlos-mail -m 0660 /dev/null \
      /var/log/carlos-mail-capture/.lock

# Register a custom pipe transport that streams every accepted message to the
# capture script. ${sender}/${recipient} pass envelope metadata; the raw
# message body arrives on stdin.
RUN printf '%s\n%s\n' \
    'devcapture unix  -       n       n       -       -       pipe' \
    '  flags=q user=carlos-mail argv=/scripts/postfix-capture-mail ${sender} ${recipient}' \
    >> /etc/postfix/master.cf

# Route every recipient to the capture transport.
RUN printf '/.*/ devcapture:\n' > /etc/postfix/carlos-transport-regexp

# Opt-in real-delivery allowlist (see docs/postfix-mail-server.md). Recipients
# listed here are delivered for REAL, but ONLY when the container is started with
# CARLOS_MAIL_ALLOW_SEND=1 (the 'mail' helper wires the allowlist into
# transport_maps in that case). It ships EMPTY, so the env flag alone sends
# nothing — every message stays captured until an address is added here.
RUN printf '%s\n' \
    '# CARLOS dev mail allowlist (regexp transport map).' \
    '# Recipients matched here are delivered EXTERNALLY when the devcontainer is' \
    '# started with CARLOS_MAIL_ALLOW_SEND=1. Everything not matched is still' \
    '# captured locally. NEVER add a real patient address here — use only your own' \
    '# test inbox. Example (uncomment and edit):' \
    '# /^me@my-test-inbox\.example\.com$/  smtp:' \
    '# After editing, rerun CARLOS_MAIL_ALLOW_SEND=1 mail start to apply changes.' \
    > /etc/postfix/carlos-send-allowlist

# `mail start` renders the user-maintained allowlist above into this runtime
# transport map, adding CARLOS_MAIL_RELAYHOST to bare `smtp:` results.
RUN install -o root -g root -m 0644 /dev/null \
    /etc/postfix/carlos-send-allowlist.effective

# Configure Postfix for localhost-only operation with capture-everything delivery.
RUN postconf -e 'myhostname=openo-dev.local' && \
    postconf -e 'mydestination=openo-dev.local, localhost' && \
    postconf -e 'mynetworks=127.0.0.0/8' && \
    postconf -e 'inet_interfaces=loopback-only' && \
    postconf -e 'maillog_file=/var/log/mail.log' && \
    # Disable all authentication and encryption
    postconf -e 'smtpd_sasl_auth_enable=no' && \
    postconf -e 'smtpd_use_tls=no' && \
    postconf -e 'smtpd_tls_security_level=none' && \
    # Allow local connections without auth
    postconf -e 'smtpd_client_restrictions=permit_mynetworks,reject' && \
    # Defense in depth: route ALL mail to the capture transport so no accepted
    # message can ever use Postfix's normal outbound smtp delivery. The regexp
    # map matches every recipient; the *_transport overrides catch anything the
    # map somehow misses.
    postconf -e 'transport_maps=regexp:/etc/postfix/carlos-transport-regexp' && \
    postconf -e 'default_transport=devcapture:' && \
    postconf -e 'relay_transport=devcapture:' && \
    postconf -e 'local_transport=devcapture:' && \
    # Deliver one recipient per pipe invocation so the capture script's
    # ${recipient} (and the Envelope-To metadata) is always the single correct
    # address even when Postfix batches multiple recipients for a message.
    postconf -e 'devcapture_destination_recipient_limit=1'

# Create custom bashrc with tool reminders
COPY ./config/bashrc /root/.bashrc

# Remove unnecessary default www apps in Tomcat
RUN rm -rf $TOMCAT_PATH/webapps/ROOT/* \
    $TOMCAT_PATH/webapps/docs \
    $TOMCAT_PATH/webapps/examples \
    $TOMCAT_PATH/webapps/host-manager \
    $TOMCAT_PATH/webapps/manager

# Create ROOT folder
RUN mkdir -p /usr/local/tomcat/webapps/ROOT

# NOTE: DrugRef2 runs in a separate container (see .devcontainer/drugref/).
# It is a separate container because it is a separate webapp with its own
# lifecycle, NOT because it needs a different JDK: since the Java 25 migration
# both images are built from the same tomcat:11.0.29-jdk25-temurin base.
# DrugRef's own sources still COMPILE at a Java 21 language level, which is a
# floor on its pom, not a constraint on the runtime here.

# Copy scripts and config files
COPY ./scripts /scripts
COPY ./setup/setup.sh /setup-dir/setup.sh
COPY ./setup/setup-hot-reload.sh /setup-dir/setup-hot-reload.sh
COPY ./config/tomcat/conf/server.xml $TOMCAT_PATH/conf/server.xml
COPY ./config/shared/volumes/*.properties /root/

# Generate a self-signed certificate for the development-only HTTPS connector.
RUN keytool -genkeypair -noprompt \
    -alias localhost \
    -keyalg RSA \
    -keysize 2048 \
    -validity 3650 \
    -dname "CN=localhost, OU=Development, O=CARLOS, C=CA" \
    -ext "SAN=dns:localhost,ip:127.0.0.1" \
    -storetype PKCS12 \
    -keystore "$TOMCAT_PATH/conf/dev-localhost.p12" \
    -storepass changeit \
    -keypass changeit

# Copy configuration files
COPY ./openosp_files/index.jsp $TOMCAT_PATH/webapps/ROOT/index.jsp
COPY ./openosp_files/openosp_favicon.ico $TOMCAT_PATH/webapps/ROOT/openosp_favicon.ico
COPY ./openosp_files/logging.properties $TOMCAT_PATH/conf/logging.properties
COPY ./openosp_files/logging-servlet.properties $TOMCAT_PATH/conf/logging-servlet.properties
COPY ./openosp_files/tomcat-users.xml $TOMCAT_PATH/conf/tomcat-users.xml

# Set up document directories, including seeded document data for the database and the destination
# of all documents
RUN mkdir -p $OSCAR_DOCUMENT/carlos/document \
    $OSCAR_DOCUMENT/carlos/billing/download \
    $OSCAR_DOCUMENT/carlos/billing/invoices \
    $OSCAR_DOCUMENT/carlos/form/records \
    $OSCAR_DOCUMENT/carlos/onEDTDocs/inbox \
    $OSCAR_DOCUMENT/carlos/onEDTDocs/outbox \
    $OSCAR_DOCUMENT/carlos/onEDTDocs/sent \
    $OSCAR_DOCUMENT/carlos/onEDTDocs/archive \
    $OSCAR_DOCUMENT/carlos/encounter/oscarMeasurements/styles \
    $OSCAR_DOCUMENT/carlos/incomingdocs \
    $OSCAR_DOCUMENT/carlos/export \
    $DB_DOCS \
    $DOCS_DEST \
    $EFORM_IMAGES_DIR \
    && /scripts/bootstrap-property-directories /root/carlos.properties EFORM_IMAGES_DIR

# Set up GPG for PGP encryption (used by demographic export)
# Create the GNUPGHOME directory and generate a test key for development
RUN mkdir -p /usr/local/gnupg && chmod 700 /usr/local/gnupg \
    && gpg --homedir /usr/local/gnupg --batch --passphrase '' --quick-gen-key "OpenO Dev (Development) <dev@openosp.ca>" default default never \
    && chmod -R 700 /usr/local/gnupg

# Create GPG wrapper script to handle modern GPG argument requirements
# PGPEncrypt.java expects: bin cmd file recipient -> gpg -e file recipient
# Modern GPG needs: gpg -e -r recipient file
# Output file must use .pgp extension (not .gpg) to match Java code expectations
RUN echo '#!/bin/bash' > /usr/local/bin/gpg-encrypt-wrapper \
    && echo 'exec /usr/bin/gpg "$1" -r "$3" --batch --yes --trust-model always -o "$2.pgp" "$2"' >> /usr/local/bin/gpg-encrypt-wrapper \
    && chmod +x /usr/local/bin/gpg-encrypt-wrapper 

# Convert script files from DOS to Unix format, make executable, and set up PATH
RUN dos2unix /scripts/* /setup-dir/*.sh \
    && chmod +x /scripts/* /setup-dir/*.sh \
    && /setup-dir/setup.sh
ENV PATH="/scripts:${PATH}"

# Expose Tomcat HTTP and development HTTPS ports
EXPOSE 8080 8443

# Clean up
RUN apt-get autoclean && apt-get clean && apt-get autoremove

# Set up Maven repository directory
RUN mkdir -p /root/.m2 \
    && chown -R root:root /root/.m2 \
    && chmod -R 777 /root/.m2

# Development CMD
CMD ["tail", "-f", "/dev/null"]
