import type { VercelRequest, VercelResponse } from '@vercel/node';
import { adminDb, FirebaseAdminInitError } from '../_lib/firebaseAdmin.js';
import { handleAuthError } from '../_lib/authMiddleware.js';
import { enforceRateLimit } from '../_lib/rateLimiter.js';

/**
 * Returns non-PII reservation slot availability for a restaurant and date.
 * Never returns customer names, phone numbers, emails, UIDs, or private notes.
 */
export default async function handler(req: VercelRequest, res: VercelResponse) {
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');

  if (req.method === 'OPTIONS') {
    return res.status(200).end();
  }

  if (req.method !== 'GET') {
    return res.status(405).json({ error: 'Method Not Allowed' });
  }

  if (
    !enforceRateLimit(req, res, {
      keyPrefix: 'reservation_availability_get',
      maxRequests: 60,
      windowMs: 60_000,
    })
  ) {
    return;
  }

  const tenantId = typeof req.query.tenantId === 'string' ? req.query.tenantId.trim() : '';
  const date = typeof req.query.date === 'string' ? req.query.date.trim() : '';

  if (
    !tenantId ||
    !/^[A-Za-z0-9_-]{2,128}$/.test(tenantId) ||
    !date ||
    !/^\d{4}-\d{2}-\d{2}$/.test(date)
  ) {
    return res.status(400).json({ error: 'Valid tenantId and date (YYYY-MM-DD) are required.' });
  }

  try {
    const snap = await adminDb
      .collection('restaurants')
      .doc(tenantId)
      .collection('reservations')
      .where('date', '==', date)
      .get();

    const slots: Array<{
      id: string;
      tableId: string;
      tableNumber: string;
      date: string;
      time: string;
      status: string;
    }> = [];

    snap.forEach((docSnap) => {
      if (docSnap.id.startsWith('LOCK_')) return;
      const d = docSnap.data() || {};
      const status = String(d.status || 'Pending');
      const normalizedStatus = status.toLowerCase();
      if (normalizedStatus === 'cancelled' || normalizedStatus === 'rejected') {
        return;
      }
      slots.push({
        id: docSnap.id,
        tableId: String(d.tableId || d.assignedTableId || ''),
        tableNumber: String(d.tableNumber || d.assignedTableNumber || ''),
        date: String(d.date || date),
        time: String(d.time || ''),
        status,
      });
    });

    return res.status(200).json({
      success: true,
      tenantId,
      date,
      slots,
    });
  } catch (err: unknown) {
    if (err instanceof FirebaseAdminInitError) {
      return handleAuthError(res, err);
    }
    console.error('[api/reservations/availability] Error:', err);
    return res.status(500).json({ error: 'Unable to load table slot availability.' });
  }
}
