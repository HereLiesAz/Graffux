// Regression test: a bundle file containing JSON `null` must be rejected, not crash onload.
//   node figma-plugin/ui.test.js
const fs = require('fs');
const path = require('path');
const assert = require('assert');
const html = fs.readFileSync(path.join(__dirname, 'ui.html'), 'utf8');
const m = html.match(/function isBundleObject\(value\) \{[\s\S]*?\n  \}/);
assert(m, 'isBundleObject not found in ui.html');
const isBundleObject = new Function(m[0] + '; return isBundleObject;')();
assert.strictEqual(isBundleObject(null), false);
assert.strictEqual(isBundleObject(5), false);
assert.strictEqual(isBundleObject('x'), false);
assert.strictEqual(isBundleObject([]), false);
assert.strictEqual(isBundleObject({ layers: [] }), true);
// The onload handler must call it before touching bundle.layers.
assert(html.indexOf('isBundleObject(bundle)') < html.indexOf('bundle.layers ?'));
console.log('ok');
