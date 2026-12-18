// Regenerate offline APK assets. Install material-icon-theme@5.41.0 and
// @resvg/resvg-js@2.6.2 in a temporary directory, then set NODE_PATH to its node_modules.
const fs = require('node:fs');
const path = require('node:path');
const {execFileSync} = require('node:child_process');
const {Resvg} = require('@resvg/resvg-js');
const root = path.join(process.env.NODE_PATH, 'material-icon-theme');
const assets = path.resolve(__dirname, '../app/src/main/assets');
const manifest = require(path.join(root, 'dist/material-icons.json'));
const rules = [];
const used = new Set();
for (const [mode, source] of [['', manifest], ['light.', manifest.light]]) {
  for (const key of ['fileNames', 'fileExtensions', 'folderNames', 'folderNamesExpanded']) {
    for (const [name, id] of Object.entries(source[key] || {})) {
      rules.push([mode + key, name.toLowerCase(), id].join('\t'));
      used.add(id);
    }
  }
}
const temp = fs.mkdtempSync('/tmp/sidekick-icons-');
try {
  fs.writeFileSync(path.join(temp, 'rules'), rules.join('\n'));
  for (const id of used) {
    const src = path.resolve(root, 'dist', manifest.iconDefinitions[id].iconPath);
    const png = new Resvg(fs.readFileSync(src), {fitTo: {mode:'width', value:72}}).render().asPng();
    fs.writeFileSync(path.join(temp, id + '.png'), png);
  }
  execFileSync('python3', ['-c', `
import pathlib, sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w") as archive:
    for f in sorted(pathlib.Path(".").iterdir()):
        archive.writestr(zipfile.ZipInfo(f.name), f.read_bytes(), compress_type=zipfile.ZIP_DEFLATED)
`, path.join(assets, 'file-icons.zip')], {cwd:temp});
  fs.copyFileSync(path.join(root, 'LICENSE'), path.join(assets, 'licenses/material-icon-theme.txt'));
  console.log(used.size, 'icons,', rules.length, 'rules');
} finally {
  fs.rmSync(temp, {recursive:true});
}
