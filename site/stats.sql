CREATE TABLE IF NOT EXISTS downloads (
  day TEXT NOT NULL,
  source TEXT NOT NULL,
  count INTEGER NOT NULL,
  PRIMARY KEY (day, source)
);
CREATE TABLE IF NOT EXISTS sites (
  day TEXT NOT NULL,
  site TEXT NOT NULL,
  count INTEGER NOT NULL,
  PRIMARY KEY (day, site)
);
