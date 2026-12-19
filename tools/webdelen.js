/* De onderdelen van de interface zoals tools/web-samenvoegen.py ze samenvoegt (web/src/volgorde.txt): wat in web/src staat
 * én wat uit de kern komt (kern:… = kern/web/…). Voor tests en hulpscripts die de bron doorzoeken, zodat ze de kern niet
 * missen. Paden zijn relatief aan de hoofdmap van de repository. */
'use strict';
const fs = require('fs'), path = require('path');
const ROOT = path.join(__dirname, '..');
const KERN = 'kern:';
/** Het pad (vanaf de hoofdmap) van een regel uit volgorde.txt. */
function pad(deel){ return deel.startsWith(KERN) ? 'kern/web/' + deel.slice(KERN.length) : 'web/src/' + deel; }
/** Alle regels uit volgorde.txt, in volgorde. */
function volgorde(){
  return fs.readFileSync(path.join(ROOT, 'web/src/volgorde.txt'), 'utf8').split('\n').map(l => l.trim()).filter(l => l && !l.startsWith('#'));
}
/** De paden van alle scripts (.js) van de interface, kern en app, in volgorde; zonderTestbrug laat 01-testbrug.js weg. */
function scripts(zonderTestbrug){
  return volgorde().filter(d => d.endsWith('.js') && !(zonderTestbrug && d === 'script/01-testbrug.js')).map(pad);
}
/** Het pad van een script op naam: '02-kern.js' (web/src/script) of 'kern:script/regio.js'. */
function script(naam){ return naam.includes(':') ? pad(naam) : 'web/src/script/' + naam; }
module.exports = { ROOT, KERN, pad, volgorde, scripts, script };
