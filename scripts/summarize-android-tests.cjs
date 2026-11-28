const fs = require('fs');
const path = require('path');

const flavors = ['testDevDebugUnitTest', 'testProdDebugUnitTest', 'testStagingDebugUnitTest'];

flavors.forEach(flavor => {
  const dir = path.resolve('android', 'waiter', 'build', 'test-results', flavor);
  if (!fs.existsSync(dir)) return;
  console.log(`\n=== FLAVOR: ${flavor} ===`);
  let total = 0;
  let failures = 0;
  const files = fs.readdirSync(dir).filter(f => f.endsWith('.xml'));
  files.forEach(f => {
    const filePath = path.join(dir, f);
    const content = fs.readFileSync(filePath, 'utf8');
    const testsM = content.match(/tests="(\d+)"/);
    const failM = content.match(/failures="(\d+)"/);
    const errM = content.match(/errors="(\d+)"/);
    if (testsM) {
      const t = parseInt(testsM[1], 10);
      const fail = (failM ? parseInt(failM[1], 10) : 0) + (errM ? parseInt(errM[1], 10) : 0);
      total += t;
      failures += fail;
      console.log(`  ${f.replace('TEST-com.spiraldine.waiter.', '').replace('.xml', '')}: ${t} tests (Failures: ${fail})`);
    }
  });
  console.log(`Total for ${flavor}: ${total} passed, ${failures} failed across ${files.length} test classes.`);
});
