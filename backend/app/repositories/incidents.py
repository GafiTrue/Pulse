"""Durable incident occurrences for the single-VM demo."""
import os
import sqlite3
from contextlib import closing, contextmanager
from datetime import datetime, timedelta, timezone
from uuid import uuid4

from app.schemas.models import Incident


@contextmanager
def database():
    path = os.getenv("PULSE_INCIDENT_DB", "/var/lib/pulse/incidents.sqlite")
    with closing(sqlite3.connect(path, timeout=5)) as db, db:
        db.row_factory = sqlite3.Row
        db.execute("""CREATE TABLE IF NOT EXISTS incidents (
            id TEXT PRIMARY KEY, fingerprint TEXT NOT NULL, alert_name TEXT NOT NULL,
            server_id TEXT NOT NULL, severity TEXT NOT NULL, status TEXT NOT NULL,
            summary TEXT NOT NULL, description TEXT NOT NULL, starts_at TEXT NOT NULL,
            ends_at TEXT, acknowledged_at TEXT, UNIQUE(fingerprint, starts_at))""")
        db.execute("CREATE INDEX IF NOT EXISTS incident_order ON incidents(starts_at DESC, id DESC)")
        yield db


def timestamp(value):
    return value.isoformat(timespec="microseconds")


def model(row):
    return Incident(**dict(row), acknowledged=row["acknowledged_at"] is not None)


def ingest(alerts):
    with database() as db:
        for alert in alerts:
            db.execute("""INSERT INTO incidents VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)
                ON CONFLICT(fingerprint, starts_at) DO UPDATE SET
                    status = CASE WHEN excluded.ends_at IS NULL THEN incidents.status ELSE 'resolved' END,
                    ends_at = CASE
                        WHEN incidents.ends_at IS NULL THEN excluded.ends_at
                        WHEN excluded.ends_at IS NULL THEN incidents.ends_at
                        ELSE MIN(incidents.ends_at, excluded.ends_at) END""",
                (str(uuid4()), alert.fingerprint, alert.labels.alertname, alert.labels.target_id,
                 alert.labels.severity, "resolved" if alert.status == "resolved" else "active",
                 alert.annotations.summary, alert.annotations.description, timestamp(alert.startsAt),
                 timestamp(alert.endsAt) if alert.status == "resolved" else None))


def list_incidents(status, severity, server_id, limit, offset):
    filters = [(key, value) for key, value in (
        ("status", status), ("severity", severity), ("server_id", server_id)) if value is not None]
    where = " WHERE " + " AND ".join(f"{key} = ?" for key, _ in filters) if filters else ""
    with database() as db:
        rows = db.execute("SELECT * FROM incidents" + where + " ORDER BY starts_at DESC, id DESC LIMIT ? OFFSET ?",
                          [*(value for _, value in filters), limit, offset]).fetchall()
        return [model(row) for row in rows]


def incident(id, acknowledge=False):
    with database() as db:
        if acknowledge:
            db.execute("UPDATE incidents SET acknowledged_at=COALESCE(acknowledged_at, ?) WHERE id=?",
                       (timestamp(datetime.now(timezone.utc)), str(id)))
        row = db.execute("SELECT * FROM incidents WHERE id=?", (str(id),)).fetchone()
        return model(row) if row else None


def related(incident):

    lower = timestamp(incident.starts_at - timedelta(minutes=15))
    upper = timestamp(incident.starts_at + timedelta(minutes=15))
    with database() as db:
        return [model(row) for row in db.execute(
            """SELECT * FROM incidents WHERE server_id=? AND id<>? AND starts_at BETWEEN ? AND ?
               ORDER BY starts_at DESC, id DESC LIMIT 21""",
            (incident.server_id, str(incident.id), lower, upper))]
