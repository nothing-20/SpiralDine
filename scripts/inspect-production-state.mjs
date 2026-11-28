import fs from 'fs';
import path from 'path';

const home = process.env.USERPROFILE || process.env.HOME;
const cfg = JSON.parse(fs.readFileSync(path.join(home, '.config', 'configstore', 'firebase-tools.json'), 'utf8'));
const token = cfg.tokens.access_token;
const projectId = 'spiral-restaurant-saas-v1';
const baseUrl = 'https://firestore.googleapis.com/v1/projects/' + projectId + '/databases/(default)/documents';

async function getDoc(p) {
  const res = await fetch(baseUrl + '/' + p, {
    headers: { Authorization: 'Bearer ' + token }
  });
  if (!res.ok) return { error: res.status + ' ' + res.statusText, text: await res.text() };
  return await res.json();
}

async function run() {
  const uids = [
    { id: 'Wj0Yh4RYsQcH9FrVToP8BScZKEE3', note: 'geethakrishnakumbha123@gmail.com' },
    { id: 'tyj91MAnuaeo51DgG54NNyTTQr93', note: 'geethakrishnakumbha20@gmail.com' },
    { id: 'ihbF3PPhABSk0gARt81fdWuPMd93', note: 'kumbhageethakrishna143@gmail.com' }
  ];
  for (const u of uids) {
    const d = await getDoc('users/' + u.id);
    console.log('=== users/' + u.id + ' (' + u.note + ') ===', JSON.stringify(d, null, 2));
  }

  const t = await getDoc('tenants/spiral-restaurant-ilpc');
  console.log('=== tenants/spiral-restaurant-ilpc ===', JSON.stringify(t, null, 2));

  const r = await getDoc('restaurants/spiral-restaurant-ilpc');
  console.log('=== restaurants/spiral-restaurant-ilpc ===', JSON.stringify(r, null, 2));
}

run().catch(console.error);
