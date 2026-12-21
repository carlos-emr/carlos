#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The packaged upgrade profile leaves NEW_BC_TELEPLAN=no in the site's properties.
// It must expose the same menu, writer, downloads and submission tracking as a fresh install.
const { runWorkflow } = require('./lib/workflow-session');
const { workflow, preflight } = require('./billing-bc-teleplan-file-playwright-checks');

if (require.main === module) runWorkflow('billing-bc-legacy-teleplan', workflow, { openMaster: false, preflight });
module.exports = { workflow, preflight };
