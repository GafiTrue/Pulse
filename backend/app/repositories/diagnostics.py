import os
import time
from uuid import uuid4

from app.repositories.incidents import database
from app.schemas.models import DiagnosticResponse


def table(db):
    db.execute("""CREATE TABLE IF NOT EXISTS diagnostic (
        id TEXT PRIMARY KEY, lease TEXT, started REAL NOT NULL, result TEXT)""")
    db.execute("CREATE TABLE IF NOT EXISTS diagnostic_budget (started REAL NOT NULL)")


def acquire(id):
    now = time.time()
    try:
        daily_limit = int(os.getenv("PULSE_LLM_DAILY_LIMIT", "30"))
        if not 0 <= daily_limit <= 10000:
            raise ValueError
    except ValueError:
        return None, "diagnosis_invalid_budget"
    key = str(id)
    with database() as db:
        table(db)
        db.execute("BEGIN IMMEDIATE")
        row = db.execute("SELECT lease, started FROM diagnostic WHERE id=?", (key,)).fetchone()
        if row and row["lease"] and now - row["started"] < 90:
            return None, "diagnosis_in_progress"
        if row and now - row["started"] < 30:
            return None, "diagnosis_cooldown"
        db.execute("DELETE FROM diagnostic_budget WHERE started<?", (now - 86400,))
        recent = db.execute("SELECT COUNT(*) FROM diagnostic_budget WHERE started>=?", (now - 60,)).fetchone()[0]
        if recent >= 5:
            return None, "diagnosis_rate_limit"
        if db.execute("SELECT COUNT(*) FROM diagnostic_budget").fetchone()[0] >= daily_limit:
            return None, "diagnosis_daily_limit"
        lease = uuid4().hex
        db.execute("INSERT INTO diagnostic_budget VALUES(?)", (now,))
        db.execute("""INSERT INTO diagnostic(id,lease,started) VALUES(?,?,?)
                      ON CONFLICT(id) DO UPDATE SET lease=excluded.lease, started=excluded.started""",
                   (key, lease, now))
        return lease, None


def finish(id, lease, result=None):
    with database() as db:
        table(db)
        if result is None:
            db.execute("UPDATE diagnostic SET lease=NULL WHERE id=? AND lease=?", (str(id), lease))
        else:
            db.execute("UPDATE diagnostic SET lease=NULL,result=? WHERE id=? AND lease=?",
                       (result.model_dump_json(), str(id), lease))


def latest(id):
    with database() as db:
        table(db)
        row = db.execute("SELECT result FROM diagnostic WHERE id=?", (str(id),)).fetchone()
        return DiagnosticResponse.model_validate_json(row["result"]) if row and row["result"] else None
