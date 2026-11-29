import sqlite3
from contextlib import closing
import json
import os
from functools import lru_cache
from pathlib import Path

from pydantic import TypeAdapter

from app.schemas.models import TargetId


@lru_cache
def targets():
    path = Path(os.environ.get("PULSE_TARGETS_FILE", "/etc/pulse/targets.json"))
    groups = json.loads(path.read_text(encoding="utf-8"))
    ids = []
    for group in groups:
        target = TypeAdapter(TargetId).validate_python(group["labels"]["target_id"])
        if target in ids or len(group["targets"]) != 1:
            raise ValueError("Each registered ID must identify one scrape target")
        ids.append(target)
    return tuple(ids)


def registered(allowed):

    with closing(sqlite3.connect(os.environ["PULSE_REGISTRY_DB"])) as db:
        db.execute("CREATE TABLE IF NOT EXISTS registered (id TEXT PRIMARY KEY)")
        stored = {row[0] for row in db.execute("SELECT id FROM registered")}
    initial = os.getenv("PULSE_INITIAL_TARGETS", "demo-node").split(",")
    return [key for key in allowed if key in stored or key in initial]


def register(target):

    with closing(sqlite3.connect(os.environ["PULSE_REGISTRY_DB"])) as db, db:
        db.execute("CREATE TABLE IF NOT EXISTS registered (id TEXT PRIMARY KEY)")
        db.execute("INSERT OR IGNORE INTO registered VALUES (?)", (target,))
