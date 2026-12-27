'use strict';
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const {pathToFileURL} = require('node:url');

const bundled = path.join(os.homedir(),'.cache','codex-runtimes','codex-primary-runtime','dependencies','node','node_modules','playwright');
const {chromium} = require(process.env.PLAYWRIGHT_PATH || (fs.existsSync(bundled) ? bundled : 'playwright'));
const url = pathToFileURL(path.join(__dirname,'..','ui','index.html')).href;
const edge = process.env.EDGE_PATH || [process.env['ProgramFiles(x86)'], process.env.ProgramFiles, process.env.LOCALAPPDATA]
  .filter(Boolean).map(dir=>path.join(dir,'Microsoft','Edge','Application','msedge.exe')).find(file=>fs.existsSync(file));
module.exports = {chromium, edge, url};
