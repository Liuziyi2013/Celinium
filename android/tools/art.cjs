// Export the desktop paths, text and coordinates without embedding JS in the APK.
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const root = path.resolve(__dirname, '../..');
const read = name => fs.readFileSync(path.join(root, 'ui', name + '.js'), 'utf8');
const { Art, shapes, solidShapes } = vm.runInNewContext(read('icons') + '\n' + read('art') + '\n;({Art,shapes,solidShapes})');
const output = path.join(root, 'android/app/src/main/assets');
fs.mkdirSync(output, {recursive: true});
const drawings = [];
const add = (name, svg) => {
  const box = svg.match(/viewBox="0 0 ([\d.]+) ([\d.]+)"/);
  const body = svg.slice(svg.indexOf('>') + 1, svg.lastIndexOf('</'));
  drawings.push('<scene name="' + name + '" width="' + box[1] + '" height="' + box[2] + '">\n' +
    body.replaceAll('><', '>\n<') + '\n</scene>');
};
const film = Art.film();
for (const match of film.matchAll(/<symbol id="cover-(\w+)"[^>]*>.*?<\/symbol>/g)) add(match[1], match[0]);
for (const name of ['files','inbox','paste']) add(name, Art.cover(name));
for (const name of ['library','settings','stats']) add(name, Art.banner(name));
for (const name of ['cards','check','star','clock']) add(name, Art.badge(name).match(/<svg.*?<\/svg>/)[0]);
add('finish', Art.finish());
if (drawings.length !== 19) throw Error('Unexpected artwork count');
const xml = '<art>\n' + film.match(/<defs>([\s\S]*?)<symbol/)[1].trim() + '\n' + drawings.join('\n') + '\n</art>\n';
fs.writeFileSync(path.join(output,'art.xml'), xml.replace(/ +$/gm, ''));
fs.writeFileSync(path.join(output,'icons.json'),JSON.stringify({shapes,solidShapes}, null, 2) + '\n');
