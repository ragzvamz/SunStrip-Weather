-- Weather replies kept for each area. "k" starts with met:, wa: or is "stations".
CREATE TABLE IF NOT EXISTS cache (
  k TEXT PRIMARY KEY, body TEXT NOT NULL, fetched INTEGER NOT NULL,
  expires INTEGER NOT NULL, modified TEXT
) WITHOUT ROWID;
-- Calls made to each source on each UTC day.
CREATE TABLE IF NOT EXISTS usage (
  day TEXT NOT NULL, source TEXT NOT NULL, calls INTEGER NOT NULL,
  PRIMARY KEY (day, source)
) WITHOUT ROWID;
-- Switches that can be changed without publishing anything. See README.
CREATE TABLE IF NOT EXISTS settings (k TEXT PRIMARY KEY, v TEXT NOT NULL) WITHOUT ROWID;
-- Accuracy log for the test cities. Holds airport readings only, never user data.
CREATE TABLE IF NOT EXISTS samples (
  station TEXT NOT NULL, obs INTEGER NOT NULL, measured REAL NOT NULL,
  met REAL, wa REAL, raining INTEGER NOT NULL, line INTEGER,
  PRIMARY KEY (station, obs)
) WITHOUT ROWID;
