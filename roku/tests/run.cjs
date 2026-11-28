const { spawnSync } = require('node:child_process');
const path = require('node:path');

// The interpreter can print a runtime error without setting a failing exit code.
// Require the suite's final success marker as well as a successful process exit.
const result = spawnSync(process.execPath, [
  require.resolve('@rokucommunity/brs/bin/cli.js'),
  '--root', 'tests', 'components/Browse.brs', 'tests/browse.spec.brs',
], { cwd: path.resolve(__dirname, '..'), encoding: 'utf8' });
process.stdout.write(result.stdout || '');
process.stderr.write(result.stderr || '');
if (result.error) console.error(result.error.message);
if (result.status !== 0 || !result.stdout?.includes('PASS: status rows') || result.stdout.includes('FAIL:')) {
  process.exitCode = 1;
}
