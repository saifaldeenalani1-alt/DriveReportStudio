/* توليد التقرير: نفس قالب HTML المستخدم في report.py (نسخة سطح المكتب)
   مع خيارين للتصدير:
   - PDF : عبر نافذة الطباعة (نفس محرك Chromium الذي يستخدمه Edge على ويندوز)
   - PNG : رسم مباشر على <canvas> بمقاسات مطابقة لنسخة سطح المكتب */
"use strict";

const WEEKDAYS_REPORT_AR = ["الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد"];

function escapeHtml(s) {
  return String(s)
    .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
}

function pad2(n) { return String(n).padStart(2, "0"); }

function fmtDMY(d) { return `${pad2(d.getDate())}/${pad2(d.getMonth() + 1)}/${d.getFullYear()}`; }

function stampNow() {
  const n = new Date();
  return `${n.getFullYear()}-${pad2(n.getMonth() + 1)}-${pad2(n.getDate())}_${pad2(n.getHours())}-${pad2(n.getMinutes())}-${pad2(n.getSeconds())}`;
}

/* ========== 1) قالب HTML مطابق حرفياً لـ report.py ========== */
function buildReportHtml(projects, days, statuses) {
  const today = days[days.length - 1];
  const toIso = (d) => `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;

  const dayHeaders = [];
  for (const d of days) {
    const isToday = d.getTime() === today.getTime();
    const cls = isToday ? ' class="today"' : "";
    const mark = isToday ? " • اليوم" : "";
    dayHeaders.push(
      `<th${cls}><div class="d-date">${fmtDMY(d)}</div>` +
      `<div class="d-day">${WEEKDAYS_REPORT_AR[d.getDay() === 0 ? 6 : d.getDay() - 1]}${mark}</div></th>`
    );
  }

  let okCount = 0, badCount = 0, emptyCount = 0;
  const bodyRows = [];
  projects.forEach((p, i) => {
    const idx = i + 1;
    const tds = [];
    for (const d of days) {
      const val = statuses[`${p.id}|${toIso(d)}`];
      let symcls, cellcls, sym;
      if (val === true) { okCount++; symcls = "ok"; cellcls = "cell-ok"; sym = "✓"; }
      else if (val === false) { badCount++; symcls = "bad"; cellcls = "cell-bad"; sym = "✗"; }
      else { emptyCount++; symcls = "empty"; cellcls = "cell-empty"; sym = ""; }
      if (d.getTime() === today.getTime()) cellcls += " today";
      tds.push(`<td class="${cellcls}"><span class="${symcls}">${sym}</span></td>`);
    }
    bodyRows.push(
      `<tr><td class="num">${idx}</td><td class="name">${escapeHtml(p.name)}</td>${tds.join("")}</tr>`
    );
  });

  const period = `${fmtDMY(days[0])} — ${fmtDMY(today)}`;
  const now = new Date();
  const issued = `${fmtDMY(now)} ${pad2(now.getHours())}:${pad2(now.getMinutes())}`;

  // WEEKDAYS_AR في بايثون تبدأ بالاثنين — d.getDay()=0 هو الأحد، لذا نُزيح يومين للأمام
  return `<!doctype html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<title>التقرير اليومي للمشاريع</title>
<style>
  * { box-sizing: border-box; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
  body { font-family: Arial, Tahoma, sans-serif; direction: rtl; margin: 0; padding: 26px 30px; background: #fff; color: #1b2430; }
  .header { text-align: center; border-bottom: 3px solid #1a3c6e; padding-bottom: 12px; }
  h1 { margin: 0 0 8px; font-size: 30px; color: #1a3c6e; letter-spacing: 0.5px; }
  .meta { font-size: 15px; color: #444; }
  table { border-collapse: collapse; width: 100%; margin-top: 16px; table-layout: fixed; }
  th, td { border: 1.5px solid #5a6b85; padding: 9px 6px; text-align: center; font-size: 16px; word-wrap: break-word; }
  thead th { background: #1a3c6e; color: #fff; font-size: 15px; }
  th.serial-h { width: 8%; }
  th.name-h { width: 32%; }
  td.name { text-align: right; padding-right: 14px; font-weight: bold; font-size: 16px; }
  td.num { color: #1a3c6e; font-weight: bold; }
  tbody tr:nth-child(even) td { background: #f4f7fb; }
  td.cell-ok { background: #d4edda !important; }
  td.cell-bad { background: #f8d7da !important; }
  td.cell-empty { background: #ffffff !important; }
  .ok { color: #157347; font-size: 24px; font-weight: bold; }
  .bad { color: #c0392b; font-size: 24px; font-weight: bold; }
  .empty { color: #6b7686; font-size: 20px; }
  thead th.today { background: #d98b00 !important; color: #fff; }
  td.today { border: 2.5px solid #d98b00; }
  .d-date { font-size: 15px; }
  .d-day { font-size: 12.5px; font-weight: normal; margin-top: 2px; }
  .footer { margin-top: 14px; font-size: 14px; color: #555; display: flex; justify-content: space-between; }
  @page { size: A4 landscape; margin: 8mm; }
  @media print { body { padding: 0; } }
</style>
</head>
<body>
  <div class="header">
    <h1>التقرير اليومي للمشاريع</h1>
    <div class="meta">الفترة: ${period} &nbsp;|&nbsp; تاريخ الإصدار: ${issued}</div>
  </div>
  <table>
    <thead>
      <tr>
        <th class="serial-h">التسلسل</th>
        <th class="name-h">اسم المشروع</th>
        ${dayHeaders.join("")}
      </tr>
    </thead>
    <tbody>${bodyRows.join("")}</tbody>
  </table>
  <div class="footer">
    <span>عدد المشاريع: ${projects.length}</span>
    <span>النتائج: ${okCount} صح &nbsp;|&nbsp; ${badCount} خطأ &nbsp;|&nbsp; ${emptyCount} فارغة</span>
  </div>
</body>
</html>`;
}

/* ملاحظة: قالب CSS أعلاه يستخدم { } كما في f-string البايثوني؛
   هنا نستبدلهما بأقواس عادية لأنه نص عادي وليس f-string */

/* ========== 2) رسم التقرير على Canvas (نسخة PNG) ========== */
function wrapNameLines(ctx, name, maxWidth) {
  const words = String(name).split(/\s+/).filter(Boolean);
  const lines = [];
  let current = "";
  const pushBroken = (word) => {
    let piece = "";
    for (const ch of word) {
      if (ctx.measureText(piece + ch).width > maxWidth && piece) {
        lines.push(piece);
        piece = ch;
      } else {
        piece += ch;
      }
    }
    return piece;
  };
  for (const word of words) {
    const candidate = current ? current + " " + word : word;
    if (ctx.measureText(candidate).width <= maxWidth) { current = candidate; continue; }
    if (current) { lines.push(current); current = ""; }
    if (ctx.measureText(word).width > maxWidth) { current = pushBroken(word); }
    else { current = word; }
  }
  if (current) lines.push(current);
  return lines.length ? lines : [""];
}

function renderReportPngBlob(projects, days, statuses) {
  const toIso = (d) => `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
  const today = days[days.length - 1];
  const W = Math.max(1000, 240 + 190 * days.length);

  // قياس أولي لتحديد ارتفاع الصفوف حسب عدد الأسطر
  const measure = document.createElement("canvas").getContext("2d");
  measure.font = "bold 16px Arial, Tahoma, sans-serif";
  const nameColW = Math.floor((W - 60) * 0.32);
  const rowLines = projects.map((p) => wrapNameLines(measure, p.name, nameColW - 28));
  const rowHeights = rowLines.map((ls) => Math.max(46, ls.length * 21 + 16));

  const headerH = 64;
  const headBlock = 26 + 40 + 26;      // padding + h1 + meta
  const tableTop = headBlock + 16;
  const tableH = headerH + rowHeights.reduce((a, b) => a + b, 0);
  const footerY = tableTop + tableH + 16;
  const H = Math.max(520, footerY + 26 + 10);

  const canvas = document.createElement("canvas");
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext("2d");

  // الخلفية
  ctx.fillStyle = "#ffffff";
  ctx.fillRect(0, 0, W, H);

  // الترويسة
  ctx.textAlign = "center";
  ctx.textBaseline = "alphabetic";
  ctx.direction = "rtl";
  ctx.fillStyle = "#1a3c6e";
  ctx.font = "bold 30px Arial, Tahoma, sans-serif";
  ctx.fillText("التقرير اليومي للمشاريع", W / 2, 26 + 30);
  const now = new Date();
  const issued = `${fmtDMY(now)} ${pad2(now.getHours())}:${pad2(now.getMinutes())}`;
  ctx.fillStyle = "#444444";
  ctx.font = "15px Arial, Tahoma, sans-serif";
  ctx.fillText(`الفترة: ${fmtDMY(days[0])} — ${fmtDMY(today)}  |  تاريخ الإصدار: ${issued}`, W / 2, 26 + 30 + 28);
  ctx.strokeStyle = "#1a3c6e";
  ctx.lineWidth = 3;
  ctx.beginPath();
  ctx.moveTo(30, headBlock);
  ctx.lineTo(W - 30, headBlock);
  ctx.stroke();

  // هندسة الأعمدة من اليمين إلى اليسار (مثل dir=rtl): التسلسل ثم الاسم ثم الأيام من الأقدم لليوم
  const tableW = W - 60;
  const serialW = Math.floor(tableW * 0.08);
  const nameW = Math.floor(tableW * 0.32);
  const dayW = Math.floor((tableW - serialW - nameW) / days.length);
  // نبني من اليمين
  let right = W - 30;
  const cols = [];
  cols.push({ key: "serial", x: right - serialW, w: serialW }); right -= serialW;
  cols.push({ key: "name",   x: right - nameW,   w: nameW   }); right -= nameW;
  for (const d of days) { // الأقدم أولاً من اليمين — اليوم آخر عمود (أقصى اليسار)
    cols.push({ key: "day", day: d, x: right - dayW, w: dayW }); right -= dayW;
  }
  const dayCols = cols.filter((c) => c.key === "day");

  const cellBorder = "#5a6b85";
  const strokeCell = (x, y, w, h, lw, color) => {
    ctx.strokeStyle = color || cellBorder;
    ctx.lineWidth = lw || 1.5;
    ctx.strokeRect(x, y, w, h);
  };

  // ===== رأس الجدول =====
  const headY = tableTop;
  for (const c of cols) {
    const isToday = c.key === "day" && c.day.getTime() === today.getTime();
    ctx.fillStyle = isToday ? "#d98b00" : "#1a3c6e";
    ctx.fillRect(c.x, headY, c.w, headerH);
    ctx.fillStyle = "#ffffff";
    ctx.textAlign = "center";
    ctx.direction = "rtl";
    if (c.key === "serial") {
      ctx.font = "bold 15px Arial, Tahoma, sans-serif";
      ctx.fillText("التسلسل", c.x + c.w / 2, headY + headerH / 2 + 5);
    } else if (c.key === "name") {
      ctx.font = "bold 15px Arial, Tahoma, sans-serif";
      ctx.fillText("اسم المشروع", c.x + c.w / 2, headY + headerH / 2 + 5);
    } else {
      ctx.font = "bold 15px Arial, Tahoma, sans-serif";
      ctx.fillText(fmtDMY(c.day), c.x + c.w / 2, headY + 24);
      const wd = WEEKDAYS_REPORT_AR[c.day.getDay() === 0 ? 6 : c.day.getDay() - 1];
      ctx.font = "12.5px Arial, Tahoma, sans-serif";
      ctx.fillText(isToday ? `${wd} • اليوم` : wd, c.x + c.w / 2, headY + 45);
    }
    strokeCell(c.x, headY, c.w, headerH);
  }

  // ===== الصفوف =====
  let y = headY + headerH;
  let okCount = 0, badCount = 0, emptyCount = 0;
  projects.forEach((p, i) => {
    const rh = rowHeights[i];
    const even = (i + 1) % 2 === 0;
    // الخلفية الأساسية للصف
    for (const c of cols) {
      ctx.fillStyle = even ? "#f4f7fb" : "#ffffff";
      ctx.fillRect(c.x, y, c.w, rh);
    }
    // عمود اليوم: تعبئة حسب الحالة + حدود برتقالية
    for (const c of dayCols) {
      const isToday = c.day.getTime() === today.getTime();
      const val = statuses[`${p.id}|${toIso(c.day)}`];
      if (val === true) { okCount++; ctx.fillStyle = "#d4edda"; }
      else if (val === false) { badCount++; ctx.fillStyle = "#f8d7da"; }
      else { emptyCount++; ctx.fillStyle = "#ffffff"; }
      ctx.fillRect(c.x, y, c.w, rh);
    }
    // التسلسل
    const serialCol = cols[0];
    ctx.fillStyle = "#1a3c6e";
    ctx.font = "bold 16px Arial, Tahoma, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(String(i + 1), serialCol.x + serialCol.w / 2, y + rh / 2);
    // الاسم (محاذاة يمين مع التفاف الأسطر)
    const nameCol = cols[1];
    ctx.fillStyle = "#1b2430";
    ctx.direction = "rtl";
    ctx.textAlign = "right";
    ctx.font = "bold 16px Arial, Tahoma, sans-serif";
    const lines = rowLines[i];
    const textBlockH = lines.length * 21;
    let ty = y + (rh - textBlockH) / 2 + 15;
    for (const line of lines) {
      ctx.fillText(line, nameCol.x + nameCol.w - 14, ty);
      ty += 21;
    }
    // الرموز
    ctx.textAlign = "center";
    ctx.direction = "ltr";
    for (const c of dayCols) {
      const val = statuses[`${p.id}|${toIso(c.day)}`];
      if (val === true) { ctx.fillStyle = "#157347"; ctx.font = "bold 24px Arial, Tahoma, sans-serif"; ctx.fillText("✓", c.x + c.w / 2, y + rh / 2); }
      else if (val === false) { ctx.fillStyle = "#c0392b"; ctx.font = "bold 24px Arial, Tahoma, sans-serif"; ctx.fillText("✗", c.x + c.w / 2, y + rh / 2); }
    }
    ctx.textBaseline = "alphabetic";
    // حدود الخلايا
    for (const c of cols) strokeCell(c.x, y, c.w, rh);
    // حدود اليوم (2.5px برتقالي)
    for (const c of dayCols) {
      if (c.day.getTime() === today.getTime()) strokeCell(c.x, y, c.w, rh, 2.5, "#d98b00");
    }
    y += rh;
  });

  // ===== التذييل =====
  ctx.direction = "rtl";
  ctx.fillStyle = "#555555";
  ctx.font = "14px Arial, Tahoma, sans-serif";
  ctx.textAlign = "right";
  ctx.fillText(`عدد المشاريع: ${projects.length}`, W - 30, footerY + 14);
  ctx.textAlign = "left";
  ctx.fillText(`النتائج: ${okCount} صح  |  ${badCount} خطأ  |  ${emptyCount} فارغة`, 30, footerY + 14);

  return new Promise((resolve, reject) => {
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("تعذر إنشاء الصورة"))), "image/png");
  });
}

function downloadBlob(blob, filename) {
  // تطبيق أندرويد: الحفظ في مجلد التنزيلات عبر الواجهة الأصلية
  if (typeof ANDROID_BRIDGE !== "undefined" && ANDROID_BRIDGE) {
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = String(reader.result || "");
      const b64 = dataUrl.indexOf(",") >= 0 ? dataUrl.split(",")[1] : "";
      ANDROID_BRIDGE.saveBase64(filename, blob.type || "application/octet-stream", b64);
    };
    reader.readAsDataURL(blob);
    return;
  }
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
}
