export interface ReceiptCardImageInput {
  restaurantName: string;
  restaurantAddress: string;
  gstNumber: string;
  fssaiNumber: string;
  invoiceNo: string;
  dateStr: string;
  tableLabel: string;
  customerName: string;
  items: Array<{ name: string; quantity: number; amountFormatted: string }>;
  subtotalFormatted: string;
  discountFormatted?: string;
  taxFormatted: string;
  serviceChargeFormatted?: string;
  totalFormatted: string;
  settlementText: string;
  isSettled: boolean;
  qrDataUrl?: string;
}

function wrapTextLines(
  ctx: CanvasRenderingContext2D,
  text: string,
  maxWidth: number
): string[] {
  const words = String(text || '').trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return [];
  const lines: string[] = [];
  let current = words[0];
  for (let i = 1; i < words.length; i++) {
    const candidate = `${current} ${words[i]}`;
    if (ctx.measureText(candidate).width <= maxWidth) {
      current = candidate;
    } else {
      lines.push(current);
      current = words[i];
    }
  }
  lines.push(current);
  return lines;
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const radius = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.arcTo(x + w, y, x + w, y + h, radius);
  ctx.arcTo(x + w, y + h, x, y + h, radius);
  ctx.arcTo(x, y + h, x, y, radius);
  ctx.arcTo(x, y, x + w, y, radius);
  ctx.closePath();
}

function drawDashedLine(
  ctx: CanvasRenderingContext2D,
  x1: number,
  y: number,
  x2: number
) {
  ctx.save();
  ctx.strokeStyle = '#E2DDD5';
  ctx.lineWidth = 1.5;
  ctx.setLineDash([5, 5]);
  ctx.beginPath();
  ctx.moveTo(x1, y);
  ctx.lineTo(x2, y);
  ctx.stroke();
  ctx.restore();
}

function loadImageElement(src: string): Promise<HTMLImageElement | null> {
  if (!src) return Promise.resolve(null);
  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = src;
  });
}

/**
 * Renders the visual "Verified Settled Check" receipt card matching the SpiralDine
 * digital verification sheet as a high-DPI PNG Blob suitable for WhatsApp sharing.
 */
export async function renderReceiptPngBlob(input: ReceiptCardImageInput): Promise<Blob> {
  const width = 880;
  const outerPad = 36;
  const cardX = outerPad;
  const cardW = width - outerPad * 2;
  const innerPad = 40;
  const contentX = cardX + innerPad;
  const contentW = cardW - innerPad * 2;

  const measureCanvas = document.createElement('canvas');
  const mctx = measureCanvas.getContext('2d');
  if (!mctx) {
    throw new Error('Canvas 2D context unavailable');
  }

  mctx.font = '400 20px "Courier New", Courier, monospace';
  const addrLines = wrapTextLines(mctx, input.restaurantAddress, contentW - 20);
  const itemLinesWrapped = input.items.map((it) => {
    mctx.font = '600 21px "Segoe UI", system-ui, sans-serif';
    return {
      ...it,
      lines: wrapTextLines(mctx, `${it.quantity}x ${it.name}`, contentW - 180),
    };
  });
  mctx.font = '700 20px "Courier New", Courier, monospace';
  const settlementLines = wrapTextLines(mctx, input.settlementText, contentW - 40);

  let extraTotalsRows = 2; // Subtotal + Taxes
  if (input.discountFormatted) extraTotalsRows++;
  if (input.serviceChargeFormatted) extraTotalsRows++;

  const itemsHeight = itemLinesWrapped.reduce((sum, it) => sum + Math.max(1, it.lines.length) * 30 + 14, 0);
  const qrImg = input.qrDataUrl ? await loadImageElement(input.qrDataUrl) : null;
  const qrHeight = qrImg ? 200 : 0;

  const totalHeight =
    outerPad * 2 +
    (input.isSettled ? 116 : 24) +
    52 + // DIGITAL RECEIPT VERIFICATION badge
    44 + // Restaurant Name
    addrLines.length * 28 +
    38 + // GSTIN / FSSAI
    36 + // dashed divider
    76 + // meta grid (INVOICE/DATE, TABLE/GUEST)
    36 + // dashed divider
    42 + // ITEM / AMOUNT header
    itemsHeight +
    28 + // dashed divider
    extraTotalsRows * 36 +
    74 + // Grand Final Total row
    44 + settlementLines.length * 28 + 36 + // Settlement info box
    qrHeight +
    36;

  const scale = 2;
  const canvas = document.createElement('canvas');
  canvas.width = width * scale;
  canvas.height = totalHeight * scale;
  const ctx = canvas.getContext('2d');
  if (!ctx) {
    throw new Error('Canvas 2D context unavailable');
  }
  ctx.scale(scale, scale);

  // Outer warm cream surface
  ctx.fillStyle = '#FAF8F4';
  ctx.fillRect(0, 0, width, totalHeight);

  // Inner white rounded receipt card
  drawRoundedRect(ctx, cardX, outerPad, cardW, totalHeight - outerPad * 2, 24);
  ctx.fillStyle = '#FFFFFF';
  ctx.fill();
  ctx.strokeStyle = '#E5E0D9';
  ctx.lineWidth = 2;
  ctx.stroke();

  let y = outerPad + 28;

  // Verified Settled Check banner
  if (input.isSettled) {
    const bannerH = 92;
    drawRoundedRect(ctx, contentX, y, contentW, bannerH, 16);
    ctx.fillStyle = '#ECFDF5';
    ctx.fill();
    ctx.strokeStyle = '#A7F3D0';
    ctx.lineWidth = 1.5;
    ctx.stroke();

    // Green checkmark circle
    const cx = contentX + 42;
    const cy = y + bannerH / 2;
    ctx.beginPath();
    ctx.arc(cx, cy, 18, 0, Math.PI * 2);
    ctx.strokeStyle = '#059669';
    ctx.lineWidth = 2.5;
    ctx.stroke();
    ctx.beginPath();
    ctx.moveTo(cx - 7, cy + 1);
    ctx.lineTo(cx - 2, cy + 6);
    ctx.lineTo(cx + 8, cy - 5);
    ctx.stroke();

    ctx.textAlign = 'left';
    ctx.fillStyle = '#065F46';
    ctx.font = '700 22px "Segoe UI", system-ui, sans-serif';
    ctx.fillText('Verified Settled Check', contentX + 76, y + 38);

    ctx.fillStyle = '#047857';
    ctx.font = '500 16px "Segoe UI", system-ui, sans-serif';
    ctx.fillText('Authentic payment settlement confirmed on Spiral Dine servers.', contentX + 76, y + 66);

    y += bannerH + 28;
  } else {
    y += 8;
  }

  // Digital Receipt Verification eyebrow
  ctx.textAlign = 'center';
  ctx.fillStyle = '#C9533B';
  ctx.font = '700 15px "Segoe UI", system-ui, sans-serif';
  ctx.fillText('DIGITAL RECEIPT VERIFICATION', width / 2, y + 14);
  y += 42;

  // Restaurant Name
  ctx.fillStyle = '#18201D';
  ctx.font = '700 28px "Courier New", Courier, monospace';
  ctx.fillText(input.restaurantName.toUpperCase(), width / 2, y + 12);
  y += 38;

  // Restaurant Address
  ctx.fillStyle = '#52606D';
  ctx.font = '400 18px "Courier New", Courier, monospace';
  addrLines.forEach((line) => {
    ctx.fillText(line, width / 2, y + 12);
    y += 28;
  });

  // GSTIN / FSSAI
  ctx.fillStyle = '#52606D';
  ctx.font = '700 16px "Courier New", Courier, monospace';
  ctx.fillText(`GSTIN: ${input.gstNumber}  ·  FSSAI: ${input.fssaiNumber}`, width / 2, y + 10);
  y += 32;

  drawDashedLine(ctx, contentX, y, contentX + contentW);
  y += 28;

  // Invoice Meta Rows
  ctx.font = '600 18px "Courier New", Courier, monospace';
  ctx.textAlign = 'left';
  ctx.fillStyle = '#6B726E';
  ctx.fillText('INVOICE: ', contentX, y + 10);
  const invLabelW = ctx.measureText('INVOICE: ').width;
  ctx.fillStyle = '#18201D';
  ctx.font = '700 18px "Courier New", Courier, monospace';
  ctx.fillText(input.invoiceNo, contentX + invLabelW, y + 10);

  ctx.textAlign = 'right';
  ctx.fillStyle = '#6B726E';
  ctx.font = '600 18px "Courier New", Courier, monospace';
  const dateValW = ctx.measureText(input.dateStr).width;
  ctx.fillStyle = '#18201D';
  ctx.font = '700 18px "Courier New", Courier, monospace';
  ctx.fillText(input.dateStr, contentX + contentW, y + 10);
  ctx.fillStyle = '#6B726E';
  ctx.font = '600 18px "Courier New", Courier, monospace';
  ctx.fillText('DATE: ', contentX + contentW - dateValW - 4, y + 10);

  y += 34;

  ctx.textAlign = 'left';
  ctx.fillStyle = '#6B726E';
  ctx.fillText('TABLE: ', contentX, y + 10);
  const tblLabelW = ctx.measureText('TABLE: ').width;
  ctx.fillStyle = '#C9533B';
  ctx.font = '700 18px "Courier New", Courier, monospace';
  ctx.fillText(input.tableLabel, contentX + tblLabelW, y + 10);

  ctx.textAlign = 'right';
  ctx.fillStyle = '#18201D';
  const guestValW = ctx.measureText(input.customerName).width;
  ctx.fillText(input.customerName, contentX + contentW, y + 10);
  ctx.fillStyle = '#6B726E';
  ctx.font = '600 18px "Courier New", Courier, monospace';
  ctx.fillText('GUEST: ', contentX + contentW - guestValW - 4, y + 10);

  y += 32;
  drawDashedLine(ctx, contentX, y, contentX + contentW);
  y += 28;

  // ITEM / AMOUNT Table Header
  ctx.font = '700 15px "Courier New", Courier, monospace';
  ctx.fillStyle = '#6B726E';
  ctx.textAlign = 'left';
  ctx.fillText('ITEM', contentX, y + 10);
  ctx.textAlign = 'right';
  ctx.fillText('AMOUNT', contentX + contentW, y + 10);
  y += 26;

  drawDashedLine(ctx, contentX, y, contentX + contentW);
  y += 24;

  // Items Rows
  itemLinesWrapped.forEach((it) => {
    ctx.textAlign = 'left';
    ctx.fillStyle = '#18201D';
    ctx.font = '700 20px "Segoe UI", system-ui, sans-serif';
    it.lines.forEach((line, idx) => {
      ctx.fillText(line, contentX, y + 12 + idx * 28);
    });

    ctx.textAlign = 'right';
    ctx.font = '700 20px "Courier New", Courier, monospace';
    ctx.fillText(it.amountFormatted, contentX + contentW, y + 12);

    y += Math.max(1, it.lines.length) * 30 + 14;
  });

  drawDashedLine(ctx, contentX, y, contentX + contentW);
  y += 26;

  // Subtotals & Taxes
  const drawSummaryRow = (label: string, val: string) => {
    ctx.textAlign = 'left';
    ctx.fillStyle = '#52606D';
    ctx.font = '500 19px "Courier New", Courier, monospace';
    ctx.fillText(label, contentX, y + 10);
    ctx.textAlign = 'right';
    ctx.fillStyle = '#18201D';
    ctx.font = '600 19px "Courier New", Courier, monospace';
    ctx.fillText(val, contentX + contentW, y + 10);
    y += 34;
  };

  drawSummaryRow('Subtotal:', input.subtotalFormatted);
  if (input.discountFormatted) drawSummaryRow('Discount:', input.discountFormatted);
  drawSummaryRow('Taxes (CGST+SGST):', input.taxFormatted);
  if (input.serviceChargeFormatted) drawSummaryRow('Service Charge:', input.serviceChargeFormatted);

  y += 6;
  ctx.strokeStyle = '#E5E0D9';
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.moveTo(contentX, y);
  ctx.lineTo(contentX + contentW, y);
  ctx.stroke();
  y += 32;

  // Grand Final Total
  ctx.textAlign = 'left';
  ctx.fillStyle = '#18201D';
  ctx.font = '700 26px "Courier New", Courier, monospace';
  ctx.fillText('Grand Final Total:', contentX, y + 12);

  ctx.textAlign = 'right';
  ctx.fillStyle = '#16845B';
  ctx.font = '700 30px "Courier New", Courier, monospace';
  ctx.fillText(input.totalFormatted, contentX + contentW, y + 12);
  y += 42;

  // Settlement Info Box
  const settleBoxH = 44 + settlementLines.length * 28;
  drawRoundedRect(ctx, contentX, y, contentW, settleBoxH, 14);
  ctx.fillStyle = '#FAF8F4';
  ctx.fill();
  ctx.strokeStyle = '#E5E0D9';
  ctx.lineWidth = 1.5;
  ctx.stroke();

  ctx.textAlign = 'left';
  ctx.fillStyle = '#6B726E';
  ctx.font = '700 15px "Courier New", Courier, monospace';
  ctx.fillText('SETTLEMENT INFO', contentX + 18, y + 26);

  ctx.fillStyle = '#18201D';
  ctx.font = '700 19px "Courier New", Courier, monospace';
  settlementLines.forEach((line, idx) => {
    ctx.fillText(line, contentX + 18, y + 54 + idx * 26);
  });

  y += settleBoxH + 24;

  // Optional QR verification footer inside receipt card
  if (qrImg) {
    const qrBoxSize = 132;
    const qrX = (width - qrBoxSize) / 2;
    drawRoundedRect(ctx, qrX - 8, y - 4, qrBoxSize + 16, qrBoxSize + 16, 12);
    ctx.fillStyle = '#FFFFFF';
    ctx.fill();
    ctx.strokeStyle = '#E5E0D9';
    ctx.lineWidth = 1.5;
    ctx.stroke();
    ctx.drawImage(qrImg, qrX, y + 4, qrBoxSize, qrBoxSize);

    y += qrBoxSize + 30;
    ctx.textAlign = 'center';
    ctx.fillStyle = '#52606D';
    ctx.font = '700 13px "Courier New", Courier, monospace';
    ctx.fillText('SCAN TO VERIFY SETTLED CHECK', width / 2, y);
  }

  return new Promise<Blob>((resolve, reject) => {
    canvas.toBlob((blob) => {
      if (blob) resolve(blob);
      else reject(new Error('Failed to encode receipt image'));
    }, 'image/png');
  });
}
