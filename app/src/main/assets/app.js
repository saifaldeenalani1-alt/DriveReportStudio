/* منطق واجهة التطبيق — مطابق لسلوك نسخة سطح المكتب (Tkinter) */
"use strict";

const ANDROID_BRIDGE = window.AndroidBridge || null; // جسر تطبيق أندرويد الأصيل (إن وُجد)

const OK_TEXT = "✓";
const BAD_TEXT = "✗";
const SHOW_ALL_DAYS_KEY = "projectReports.showAllDays";

const el = {
  grid: document.getElementById("grid"),
  emptyState: document.getElementById("emptyState"),
  gridWrap: document.getElementById("gridWrap"),
  projectName: document.getElementById("projectName"),
  addBtn: document.getElementById("addBtn"),
  toggleDaysBtn: document.getElementById("toggleDaysBtn"),
  statusBar: document.getElementById("statusBar"),
  exportPdfBtn: document.getElementById("exportPdfBtn"),
  exportPngBtn: document.getElementById("exportPngBtn"),
  backupBtn: document.getElementById("backupBtn"),
  restoreBtn: document.getElementById("restoreBtn"),
  restoreFile: document.getElementById("restoreFile"),
  printFrame: document.getElementById("printFrame"),
};

const state = {
  projects: [],
  days: [],          // من الأقدم إلى اليوم
  statuses: {},      // "pid|YYYY-MM-DD" -> true/false
  busy: false,
};

function setStatusMsg(text) { el.statusBar.textContent = text; }

function fmtDMY(d) {
  const p = (n) => String(n).padStart(2, "0");
  return `${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()}`;
}

function weekdayAr(d) {
  // بايثون: الاثنين=0 ... الأحد=6 | جافاسكربت: الأحد=0 ... السبت=6
  return WEEKDAYS_AR[(d.getDay() + 6) % 7];
}

/* ========== بناء الجدول ========== */
function refreshGrid() {
  state.projects = getProjects();
  state.days = lastDays();
  state.statuses = getStatuses(state.days, state.projects.map((p) => p.id));

  el.grid.innerHTML = "";
  el.emptyState.hidden = state.projects.length !== 0;
  el.grid.style.display = state.projects.length ? "table" : "none";

  const daysDesc = [...state.days].reverse(); // اليوم أولاً (أقصى اليمين بعد عمود الحذف)
  const todayIso = toIsoLocal(state.days[state.days.length - 1]);

  // رأس الجدول
  const thead = document.createElement("thead");
  const hr = document.createElement("tr");
  const thDel = document.createElement("th");
  thDel.className = "del-col";
  thDel.innerHTML = "&nbsp;";
  hr.appendChild(thDel);
  for (const d of daysDesc) {
    const th = document.createElement("th");
    const isToday = toIsoLocal(d) === todayIso;
    th.className = "col-day " + (isToday ? "today col-today" : "col-old");
    th.innerHTML =
      `<div class="d-date">${fmtDMY(d)}</div>` +
      `<div class="d-day">${weekdayAr(d)}` +
      (isToday ? ` <span class="today-mark">(اليوم)</span>` : "") +
      `</div>`;
    hr.appendChild(th);
  }
  const thName = document.createElement("th");
  thName.textContent = "اسم المشروع";
  thName.style.minWidth = "150px";
  hr.appendChild(thName);
  const thSerial = document.createElement("th");
  thSerial.className = "serial-col";
  thSerial.textContent = "م";
  hr.appendChild(thSerial);
  thead.appendChild(hr);
  el.grid.appendChild(thead);

  // الصفوف
  const tbody = document.createElement("tbody");
  state.projects.forEach((p, i) => {
    const tr = document.createElement("tr");

    // زر الحذف
    const tdDel = document.createElement("td");
    const del = document.createElement("button");
    del.className = "del-btn";
    del.textContent = "✕";
    del.title = "حذف المشروع";
    del.addEventListener("click", () => deleteProjectFlow(p.id, p.name));
    tdDel.appendChild(del);
    tr.appendChild(tdDel);

    // خلايا الأيام (اليوم أولاً من اليمين)
    for (const d of daysDesc) {
      const iso = toIsoLocal(d);
      const isToday = d.getTime() === state.days[state.days.length - 1].getTime();
      const td = document.createElement("td");
      td.className = "col-day " + (isToday ? "col-today" : "col-old");
      const btn = document.createElement("button");
      btn.className = "cell-btn";
      btn.dataset.pid = p.id;
      btn.dataset.day = iso;
      paintCell(btn, state.statuses[`${p.id}|${iso}`]);
      wireCell(btn, isToday);
      td.appendChild(btn);
      tr.appendChild(td);
    }

    // اسم المشروع
    const tdName = document.createElement("td");
    tdName.className = "name-cell";
    const nameText = document.createElement("span");
    nameText.className = "name-text";
    nameText.textContent = p.name;
    tdName.title = p.name;
    tdName.appendChild(nameText);
    tr.appendChild(tdName);

    // التسلسل
    const tdSerial = document.createElement("td");
    tdSerial.className = "serial-cell";
    tdSerial.textContent = String(i + 1);
    tr.appendChild(tdSerial);

    tbody.appendChild(tr);
  });
  el.grid.appendChild(tbody);

  // ضبط ارتفاع الصفوف لاحتواء الصفحة على الشاشة، وإرجاع التمرير إلى أقصى اليمين (RTL)
  requestAnimationFrame(() => {
    fitRows();
    el.gridWrap.scrollLeft = 0;
  });
}

/* ===== احتواء الجدول داخل الشاشة بدون تمرير ===== */
function isCompactScreen() {
  return window.matchMedia("(max-width: 700px)").matches;
}

function fitRows() {
  const showAll = document.body.classList.contains("show-all-days");
  const compact = isCompactScreen();
  const root = document.documentElement;
  const hint = document.querySelector(".cell-hint");
  const baseHint = "اضغط على الخلية للتبديل بين ✓ / ✗ / فارغة • اضغط مطولاً (أو الزر الأيمن) للتفريغ";
  const compactHint = "اضغط للتبديل • ضغط مطوّل للتفريغ";

  if (hint) hint.textContent = compact && !showAll ? compactHint : baseHint;

  if (!compact || showAll || !state.projects.length) {
    root.style.removeProperty("--row-h");
    return;
  }

  const thead = el.grid.querySelector("thead");
  const theadH = thead ? thead.getBoundingClientRect().height : 44;
  const hintH = hint ? hint.getBoundingClientRect().height : 0;
  const avail = el.gridWrap.clientHeight - theadH - hintH - 8;
  const n = state.projects.length;
  let rowH = Math.max(24, Math.min(56, Math.floor(avail / n)));
  root.style.setProperty("--row-h", rowH + "px");

  // تصحيح دقيق: إن بقي تجاوز بسيط بسبب الحدود والتقريب، نقلّل الصف درجة درجة
  let guard = 0;
  while (rowH > 24 && el.gridWrap.scrollHeight > el.gridWrap.clientHeight && guard < 24) {
    rowH -= 1;
    root.style.setProperty("--row-h", rowH + "px");
    guard++;
  }

  // عندما يسمح ارتفاع الصف، يُعرض اسم المشروع على سطرين
  document.body.classList.toggle("rows-tall", rowH >= 38);
}

function applyDaysVisibility() {
  const showAll = document.body.classList.contains("show-all-days");
  if (el.toggleDaysBtn) {
    el.toggleDaysBtn.textContent = showAll ? "إخفاء الأيام السابقة" : "إظهار الأيام السابقة";
  }
  fitRows();
  requestAnimationFrame(() => { el.gridWrap.scrollLeft = 0; });
}

function paintCell(btn, val) {
  if (val === true) { btn.textContent = OK_TEXT; btn.className = "cell-btn ok"; }
  else if (val === false) { btn.textContent = BAD_TEXT; btn.className = "cell-btn bad"; }
  else { btn.textContent = ""; btn.className = "cell-btn empty"; }
}

function wireCell(btn, isToday) {
  let longPressFired = false;
  let timer = null;

  const clearLongPress = () => { if (timer) { clearTimeout(timer); timer = null; } };
  const doClear = () => {
    longPressFired = true;
    const pid = Number(btn.dataset.pid);
    const iso = btn.dataset.day;
    setStatus(pid, iso, null);
    delete state.statuses[`${pid}|${iso}`];
    paintCell(btn, null);
    setStatusMsg(`تم تفريغ الخلية للمشروع رقم ${pid} ليوم ${isToday ? "اليوم" : iso}`);
  };

  btn.addEventListener("pointerdown", () => {
    longPressFired = false;
    clearLongPress();
    timer = setTimeout(doClear, 550);
  });
  btn.addEventListener("pointerup", clearLongPress);
  btn.addEventListener("pointercancel", clearLongPress);
  btn.addEventListener("pointerleave", clearLongPress);
  btn.addEventListener("contextmenu", (e) => { e.preventDefault(); clearLongPress(); doClear(); });

  btn.addEventListener("click", () => {
    if (longPressFired) { longPressFired = false; return; }
    const pid = Number(btn.dataset.pid);
    const iso = btn.dataset.day;
    const key = `${pid}|${iso}`;
    const current = state.statuses[key];
    let next;
    if (current === undefined) next = true;
    else if (current === true) next = false;
    else next = null; // false -> فارغة

    if (next === null) {
      delete state.statuses[key];
      setStatus(pid, iso, null);
    } else {
      state.statuses[key] = next;
      setStatus(pid, iso, next);
    }
    paintCell(btn, next);
    const mark = isToday ? "اليوم" : iso;
    const desc = next === true ? "صح" : next === false ? "خطأ" : "فارغة";
    setStatusMsg(`تم تسجيل ${desc} للمشروع رقم ${pid} ليوم ${mark}`);
  });
}

/* ========== إضافة وحذف المشاريع ========== */
function addProjectFlow() {
  const name = el.projectName.value.trim();
  if (!name) { alert("يرجى إدخال اسم المشروع أولاً"); el.projectName.focus(); return; }
  try {
    addProject(name);
  } catch (err) {
    const msg = String(err && err.message || err);
    if (/UNIQUE/i.test(msg)) alert("هذا الاسم مسجل مسبقاً");
    else if (msg === "empty") alert("اسم المشروع غير صالح");
    else alert("تعذرت إضافة المشروع:\n" + msg);
    return;
  }
  el.projectName.value = "";
  refreshGrid();
  setStatusMsg(`تمت إضافة المشروع: ${name}`);
  el.projectName.focus();
}

function deleteProjectFlow(id, name) {
  if (confirm(`هل تريد حذف المشروع «${name}» وكل حالاته؟`)) {
    deleteProject(id);
    refreshGrid();
    setStatusMsg(`تم حذف المشروع: ${name}`);
  }
}

/* ========== التصدير ========== */
function collectReportData() {
  const projects = getProjects();
  const days = lastDays();
  const statuses = getStatuses(days, projects.map((p) => p.id));
  return { projects, days, statuses };
}

function setBusy(busy) {
  state.busy = busy;
  el.exportPdfBtn.disabled = busy;
  el.exportPngBtn.disabled = busy;
}

function exportPdfFlow() {
  const { projects, days, statuses } = collectReportData();
  if (!projects.length) { alert("أضف مشروعاً واحداً على الأقل قبل التصدير"); return; }
  setBusy(true);
  setStatusMsg("جارٍ تجهيز نافذة الطباعة… اختر «حفظ كـ PDF»");
  const html = buildReportHtml(projects, days, statuses);

  // تطبيق أندرويد: الطباعة عبر نظام أندرويد الأصيل (نفس محرك Chromium)
  if (ANDROID_BRIDGE) {
    ANDROID_BRIDGE.printHtml(html);
    setStatusMsg("تم فتح نافذة الطباعة — اختر «حفظ كـ PDF»");
    setBusy(false);
    return;
  }

  const frame = el.printFrame;
  frame.onload = () => {
    try {
      frame.contentWindow.focus();
      frame.contentWindow.print();
      setStatusMsg("تم فتح نافذة الطباعة — اختر «حفظ كـ PDF» لحفظ التقرير");
    } catch (e) {
      alert("تعذر فتح نافذة الطباعة:\n" + (e && e.message || e));
      setStatusMsg("فشل التصدير");
    } finally {
      setBusy(false);
    }
  };
  frame.srcdoc = html;
}

async function exportPngFlow() {
  const { projects, days, statuses } = collectReportData();
  if (!projects.length) { alert("أضف مشروعاً واحداً على الأقل قبل التصدير"); return; }
  setBusy(true);
  setStatusMsg("جارٍ إنشاء التقرير، يرجى الانتظار...");
  try {
    const blob = await renderReportPngBlob(projects, days, statuses);
    const filename = `التقرير_اليومي_للمشاريع_${stampNow()}.png`;
    if (window.AndroidBridge && typeof window.AndroidBridge.shareImageBase64 === "function") {
      const reader = new FileReader();
      reader.onloadend = () => {
        const res = String(reader.result || "");
        const b64 = res.includes(",") ? res.split(",")[1] : res;
        window.AndroidBridge.shareImageBase64(filename, "image/png", b64);
      };
      reader.readAsDataURL(blob);
      setStatusMsg("تم تجهيز الصورة للإرسال عبر واتساب");
    } else {
      downloadBlob(blob, filename);
      setStatusMsg(`تم حفظ التقرير: ${filename}`);
    }
  } catch (e) {
    alert("تعذر إنشاء التقرير:\n" + (e && e.message || e));
    setStatusMsg("فشل التصدير");
  } finally {
    setBusy(false);
  }
}

/* ========== النسخ الاحتياطي والاستيراد (reports.db نفسه) ========== */
function backupFlow() {
  const bytes = exportDbBytes();
  const blob = new Blob([bytes], { type: "application/octet-stream" });
  downloadBlob(blob, "reports.db");
  setStatusMsg("تم تنزيل نسخة احتياطية: reports.db — يمكن نسخها إلى مجلد data في نسخة سطح المكتب");
}

function restoreFlow() { el.restoreFile.click(); }

async function restoreFileChosen(file) {
  if (!file) return;
  if (!confirm("سيتم استبدال البيانات الحالية في التطبيق ببيانات الملف المختار.\nنسخة احتياطية داخلية ستُحفظ تلقائياً داخل التطبيق.\n\nمتابعة؟")) return;
  try {
    const bytes = new Uint8Array(await file.arrayBuffer());
    importDbBytes(bytes);
    refreshGrid();
    setStatusMsg("تم استيراد قاعدة البيانات بنجاح — جميع المشاريع والحالات من الملف");
    alert("تم الاستيراد بنجاح.\n\nلمزامنة نسخة سطح المكتب: انسخ ملف reports.db إلى مجلد data بجانب البرنامج.");
  } catch (e) {
    alert("تعذر الاستيراد:\n" + (e && e.message || e));
  } finally {
    el.restoreFile.value = "";
  }
}

/* ========== التشغيل ========== */
function wireEvents() {
  el.addBtn.addEventListener("click", addProjectFlow);
  el.projectName.addEventListener("keydown", (e) => { if (e.key === "Enter") addProjectFlow(); });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && e.target !== el.projectName && !/BUTTON|INPUT/.test(e.target.tagName)) {
      addProjectFlow();
    }
  });
  el.exportPdfBtn.addEventListener("click", exportPdfFlow);
  el.exportPngBtn.addEventListener("click", exportPngFlow);
  el.backupBtn.addEventListener("click", backupFlow);
  el.restoreBtn.addEventListener("click", restoreFlow);
  el.restoreFile.addEventListener("change", (e) => restoreFileChosen(e.target.files[0]));

  if (el.toggleDaysBtn) {
    el.toggleDaysBtn.addEventListener("click", () => {
      const showAll = document.body.classList.toggle("show-all-days");
      localStorage.setItem(SHOW_ALL_DAYS_KEY, showAll ? "1" : "0");
      applyDaysVisibility();
      setStatusMsg(showAll
        ? "تم إظهار الأيام السابقة على الشاشة (قد تحتاج للتمرير أفقياً)"
        : "تم إخفاء الأيام السابقة — ستظهر كلها في التقرير المصدَّر");
    });
  }

  let resizeTimer = null;
  const onResize = () => {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(fitRows, 80);
  };
  window.addEventListener("resize", onResize);
  window.addEventListener("orientationchange", onResize);
}

function normalizeArabicName(s) {
  return String(s || "")
    .replace(/[-_\/\\／،.,()]+/g, " ")
    .trim()
    .replace(/\s+/g, " ")
    .replace(/[أإآ]/g, "ا")
    .replace(/ة/g, "ه")
    .replace(/ى/g, "ي");
}

window.autoMarkTodayFromFolders = function(overwriteExisting) {
  if (!ANDROID_BRIDGE || typeof ANDROID_BRIDGE.getTodayFoldersJson !== "function") return;
  let folders = [];
  try {
    folders = JSON.parse(ANDROID_BRIDGE.getTodayFoldersJson() || "[]");
  } catch (e) {
    folders = [];
  }
  if (!folders.length) {
    if (overwriteExisting) {
      ANDROID_BRIDGE.toast("لم يتم تنزيل مجلدات اليوم بعد.");
    }
    return;
  }

  const normalizedFolders = folders.map(normalizeArabicName);
  const days = lastDays();
  const todayIso = toIsoLocal(days[days.length - 1]);
  const projects = getProjects();
  if (!projects.length) return;

  const existing = getStatuses(days, projects.map((p) => p.id));
  let okCount = 0;
  let failCount = 0;

  for (const p of projects) {
    const key = `${p.id}|${todayIso}`;
    if (!overwriteExisting && existing[key] !== undefined) continue;

    const pNorm = normalizeArabicName(p.name);
    const found = normalizedFolders.some(
      (f) => f === pNorm || f.includes(pNorm) || pNorm.includes(f)
    );
    setStatus(p.id, todayIso, found);
    if (found) okCount++; else failCount++;
  }

  refreshGrid();
  const msg = `تم تأشير اليوم تلقائياً: ${okCount} ✓ ، ${failCount} ✗`;
  setStatusMsg(msg);
  if (overwriteExisting) {
    ANDROID_BRIDGE.toast(msg);
  }
};

async function boot() {
  try {
    await initDb();
  } catch (e) {
    el.statusBar.textContent = "تعذر تشغيل قاعدة البيانات";
    alert("تعذر تشغيل قاعدة البيانات المحلية:\n" + (e && e.message || e));
    return;
  }
  if (localStorage.getItem(SHOW_ALL_DAYS_KEY) === "1") {
    document.body.classList.add("show-all-days");
  }
  wireEvents();
  refreshGrid();
  window.autoMarkTodayFromFolders(false);
  applyDaysVisibility();
  setStatusMsg("جاهز");

  if (!ANDROID_BRIDGE && "serviceWorker" in navigator &&
      (location.protocol === "https:" || ["localhost", "127.0.0.1"].includes(location.hostname))) {
    navigator.serviceWorker.register("sw.js").catch(() => {});
  }
}

boot();
