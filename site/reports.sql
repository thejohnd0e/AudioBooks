CREATE TABLE IF NOT EXISTS report_kinds (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  signature TEXT NOT NULL UNIQUE,
  title TEXT NOT NULL,
  first_day TEXT NOT NULL,
  last_day TEXT NOT NULL,
  count INTEGER NOT NULL,
  last_code INTEGER NOT NULL,
  last_version TEXT NOT NULL,
  fixed_code INTEGER
);
CREATE TABLE IF NOT EXISTS reports (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  kind_id INTEGER NOT NULL,
  day TEXT NOT NULL,
  version TEXT NOT NULL,
  android TEXT NOT NULL,
  device TEXT NOT NULL,
  url TEXT NOT NULL,
  note TEXT NOT NULL,
  body TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS reports_by_kind ON reports (kind_id, id);
CREATE INDEX IF NOT EXISTS reports_by_day ON reports (day);
CREATE TABLE IF NOT EXISTS report_quota (
  day TEXT NOT NULL,
  who TEXT NOT NULL,
  count INTEGER NOT NULL,
  PRIMARY KEY (day, who)
);
