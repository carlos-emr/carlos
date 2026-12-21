/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const fs=require('node:fs'),path=require('node:path');
process.on('SIGTERM',()=>{
  fs.writeFileSync(path.join(process.env.PROFILE_TEST_DIR,'cleaned'),'yes');
  process.exit(0);
});
require('../../lib/property-profiles').verifyActiveProfile('address-lock',{file:path.join(process.env.PROFILE_TEST_DIR,'properties'),env:process.env.PROFILE_TEST_REJECT_HANDOFF?{...process.env,CARLOS_PROPERTY_PROFILE_FD:''}:process.env}).then(()=>{
  fs.writeFileSync(path.join(process.env.PROFILE_TEST_DIR,'ready'),String(process.pid));
  setInterval(()=>{},1000);
},error=>{console.error(error.message);process.exitCode=1;});
