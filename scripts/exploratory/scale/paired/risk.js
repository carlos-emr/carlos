// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
'use strict';
const { record, run } = require('./local');
const { plan, expected, measure } = require('../coronary');
run({ plan, visit: async (ctx, t) => record(t.key, 'coronary', expected(t), await measure(ctx, t)) });
