import { initializeApp } from 'firebase/app';
import { getFirestore, doc, getDoc } from 'firebase/firestore';
import fs from 'fs';
import { resolve, dirname } from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = dirname(__filename);

const envContent = fs.readFileSync(resolve(__dirname, '../.env'), 'utf-8');
const env = {};
envContent.split('\n').forEach(line => {
  const trimmed = line.trim();
  if (trimmed && !trimmed.startsWith('#') && trimmed.includes('=')) {
    const parts = trimmed.split('=');
    env[parts[0].trim()] = parts.slice(1).join('=').trim().replace(/^["']|["']$/g, '');
  }
});

const app = initializeApp({
  apiKey: env.VITE_FIREBASE_API_KEY,
  authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
  projectId: env.VITE_FIREBASE_PROJECT_ID,
  storageBucket: env.VITE_FIREBASE_STORAGE_BUCKET,
  messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID,
  appId: env.VITE_FIREBASE_APP_ID,
});

const db = getFirestore(app);

const uids = [
  { id: 'Wj0Yh4RYsQcH9FrVToP8BScZKEE3', email: 'geethakrishnakumbha123@gmail.com' },
  { id: 'tyj91MAnuaeo51DgG54NNyTTQr93', email: 'geethakrishnakumbha20@gmail.com' },
  { id: 'qGyz79CHp3cL7lHh008BB3MSuNp2', email: 'geethakrishnakumbha11@gmail.com' },
  { id: 'fli4NqDOJ3eVBO4uCEYQaYwcjgy1', email: 'kumbhageethakrishna1@gmail.com' },
  { id: 'ihbF3PPhABSk0gARt81fdWuPMd93', email: 'kumbhageethakrishna143@gmail.com' },
];

async function checkUsers() {
  for (const u of uids) {
    try {
      const snap = await getDoc(doc(db, 'users', u.id));
      if (snap.exists()) {
        console.log(`[USER ${u.email} (${u.id})]:`, JSON.stringify(snap.data(), null, 2));
      } else {
        console.log(`[USER ${u.email} (${u.id})]: DOES NOT EXIST in /users/`);
      }
    } catch (e) {
      console.log(`[USER ${u.email} (${u.id}) Error]:`, e.message);
    }
  }

  // Also check restaurant spiral-restaurant-ilpc in /restaurants/
  try {
    const snap = await getDoc(doc(db, 'restaurants', 'spiral-restaurant-ilpc'));
    if (snap.exists()) {
      console.log(`[RESTAURANT spiral-restaurant-ilpc]:`, JSON.stringify(snap.data(), null, 2));
    } else {
      console.log(`[RESTAURANT spiral-restaurant-ilpc]: DOES NOT EXIST in /restaurants/`);
    }
  } catch (e) {
    console.log(`[RESTAURANT spiral-restaurant-ilpc Error]:`, e.message);
  }

  process.exit(0);
}

checkUsers().catch(e => { console.error(e); process.exit(1); });
