/* طبقة البيانات: SQLite عبر sql.js بنفس مخطط قاعدة بيانات نسخة سطح المكتب (reports.db) */
"use strict";

const DB_STORAGE_KEY = "projectReports.db.base64";
const DB_BACKUP_KEY = "projectReports.db.backup"; // نسخة من آخر استيراد/استبدال
const DAYS_COUNT = 5;

const WEEKDAYS_AR = ["الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد"];

let SQL = null;
let db = null;

function bytesToBase64(bytes) {
  let binary = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function base64ToBytes(base64) {
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

async function initDb() {
  SQL = await initSqlJs({ locateFile: (file) => "vendor/" + file });
  const saved = localStorage.getItem(DB_STORAGE_KEY);
  if (saved) {
    db = new SQL.Database(base64ToBytes(saved));
  } else {
    db = new SQL.Database();
  }
  // نفس أوامر init_db في db.py بالضبط
  db.run(`CREATE TABLE IF NOT EXISTS projects (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL UNIQUE,
            created_at TEXT NOT NULL DEFAULT (datetime('now', 'localtime'))
          )`);
  db.run(`CREATE TABLE IF NOT EXISTS statuses (
            project_id INTEGER NOT NULL,
            day TEXT NOT NULL,
            ok INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY (project_id, day),
            FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
          )`);
  db.run("PRAGMA foreign_keys = ON");

  // أول تشغيل فقط: إدراج أسماء المشاريع المسجلة في نسخة سطح المكتب وقت البناء
  if (!saved) await seedProjectsIfEmpty();

  persistDb();
}

async function seedProjectsIfEmpty() {
  try {
    const rows = queryAll("SELECT COUNT(*) AS n FROM projects");
    if (rows.length && Number(rows[0].n) > 0) return;

    const resp = await fetch("seed.json", { cache: "no-store" });
    if (!resp.ok) return;
    const seed = await resp.json();
    const names = Array.isArray(seed && seed.projects) ? seed.projects : [];
    for (const raw of names) {
      const name = String(raw || "").trim();
      if (!name) continue;
      try {
        db.run("INSERT INTO projects (name) VALUES (?)", [name]);
      } catch (e) {
        // اسم مكرر — تجاوزه
      }
    }
  } catch (e) {
    // لا توجد بذرة أو تعذر تحميلها: يبدأ التطبيق فارغاً كالمعتاد
  }
}

function persistDb() {
  localStorage.setItem(DB_STORAGE_KEY, bytesToBase64(db.export()));
}

function queryAll(sql, params) {
  const stmt = db.prepare(sql);
  try {
    if (params) stmt.bind(params);
    const rows = [];
    while (stmt.step()) rows.push(stmt.getAsObject());
    return rows;
  } finally {
    stmt.free();
  }
}

function getProjects() {
  return queryAll("SELECT id, name FROM projects ORDER BY id")
    .map((r) => ({ id: r.id, name: r.name }));
}

function addProject(name) {
  name = (name || "").trim();
  if (!name) throw new Error("empty");
  // UNIQUE(name) — إن كان الاسم موجوداً يرمي sql.js استثناءً
  db.run("INSERT INTO projects (name) VALUES (?)", [name]);
  persistDb();
}

function deleteProject(id) {
  db.run("PRAGMA foreign_keys = ON");
  db.run("DELETE FROM projects WHERE id = ?", [id]);
  persistDb();
}

function setStatus(projectId, dayIso, ok) {
  if (ok === null || ok === undefined) {
    db.run("DELETE FROM statuses WHERE project_id = ? AND day = ?", [projectId, dayIso]);
  } else {
    db.run(
      `INSERT INTO statuses (project_id, day, ok) VALUES (?, ?, ?)
       ON CONFLICT(project_id, day) DO UPDATE SET ok = excluded.ok`,
      [projectId, dayIso, ok ? 1 : 0]
    );
  }
  persistDb();
}

function lastDays(count) {
  count = count || DAYS_COUNT;
  const days = [];
  const today = new Date();
  for (let i = count - 1; i >= 0; i--) {
    const d = new Date(today.getFullYear(), today.getMonth(), today.getDate() - i);
    days.push(d);
  }
  return days;
}

function toIsoLocal(d) {
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function getStatuses(days, projectIds) {
  if (!days.length) return {};
  const daysIso = days.map(toIsoLocal);
  const ph = daysIso.map(() => "?").join(",");
  let sql = `SELECT project_id, day, ok FROM statuses WHERE day IN (${ph})`;
  const params = [...daysIso];
  if (projectIds && projectIds.length) {
    const ph2 = projectIds.map(() => "?").join(",");
    sql += ` AND project_id IN (${ph2})`;
    params.push(...projectIds);
  }
  const map = {};
  for (const r of queryAll(sql, params)) {
    map[`${r.project_id}|${r.day}`] = !!r.ok;
  }
  return map;
}

function exportDbBytes() {
  return db.export();
}

// استيراد reports.db من نسخة سطح المكتب — يستبدل البيانات الحالية
function importDbBytes(bytes) {
  const candidate = new SQL.Database(bytes);
  // التحقق من أن الملف قاعدة SQLite تحتوي الجداول المطلوبة
  const tables = candidate.exec(
    "SELECT name FROM sqlite_master WHERE type='table'"
  );
  const names = tables.length ? tables[0].values.map((r) => String(r[0])) : [];
  if (!names.includes("projects") || !names.includes("statuses")) {
    candidate.close();
    throw new Error("الملف لا يحتوي جداول «projects» و «statuses» — تأكد أنه ملف reports.db الصحيح");
  }
  // الاحتفاظ بنسخة احتياطية داخلية قبل الاستبدال
  if (db) localStorage.setItem(DB_BACKUP_KEY, bytesToBase64(db.export()));
  db = candidate;
  persistDb();
}
