#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

// These authenticated and anonymous route checks run unchanged on both installed packages.
const {runLegacyCheck} = require('./lib/legacy-check');
const {checkApplicationHealth} = require('./application-health-playwright-checks');
runLegacyCheck('application-health-routes', checkApplicationHealth);
