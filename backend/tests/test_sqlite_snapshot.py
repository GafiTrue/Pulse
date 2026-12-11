from contextlib import closing
import sqlite3
from uuid import UUID

import pytest

from app.api.incidents import Alert
from app.core.sqlite_snapshot import snapshot
from app.repositories import diagnostics, incidents, targets
from app.schemas.models import DiagnosticResponse


def test_wal_recovery_retains_registry_incident_diagnosis_and_budget(monkeypatch, tmp_path):
    source = tmp_path / "live-incidents.sqlite"
    registry = tmp_path / "live-registry.sqlite"
    restored = tmp_path / "restored-incidents.sqlite"
    restored_registry = tmp_path / "restored-registry.sqlite"
    monkeypatch.setenv("PULSE_INCIDENT_DB", str(source))
    monkeypatch.setenv("PULSE_REGISTRY_DB", str(registry))
    monkeypatch.setenv("PULSE_LLM_DAILY_LIMIT", "1")
    alert = Alert.model_validate({
        "fingerprint": "0000000000000001",
        "status": "firing",
        "labels": {"alertname": "TargetDown", "target_id": "demo-node", "severity": "critical"},
        "annotations": {"summary": "Fixture"},
        "startsAt": "2026-11-30T10:00:00Z",
    })

    with closing(sqlite3.connect(source)) as live:
        assert live.execute("PRAGMA journal_mode=WAL").fetchone()[0] == "wal"
        live.execute("CREATE TABLE wal_anchor (id INTEGER PRIMARY KEY)")
        live.commit()
        targets.register("node-b")
        incidents.ingest([alert])
        rows = incidents.list_incidents(None, None, None, 2, 0)
        incident_id = UUID(str(rows[0].id))
        acknowledged = incidents.incident(incident_id, acknowledge=True)
        lease, error = diagnostics.acquire(incident_id)
        assert lease and error is None
        result = DiagnosticResponse.model_validate({
            "mode": "fixture", "generated_at": "2026-11-30T10:01:00Z", "summary": "Fixture",
            "hypotheses": [{"summary": "Insufficient data", "evidence": ["incident"], "uncertainty": "high"}],
            "observations": {"incident": {"status": "active"}}, "checks": [], "limitations": [],
        })
        diagnostics.finish(incident_id, lease, result)
        assert source.with_name(source.name + "-wal").stat().st_size > 0
        snapshot(source, restored)
        snapshot(registry, restored_registry)
        with closing(sqlite3.connect(restored.as_uri() + "?mode=ro", uri=True)) as copy:
            assert copy.execute("PRAGMA journal_mode").fetchone()[0] == "delete"

    monkeypatch.setenv("PULSE_INCIDENT_DB", str(restored))
    monkeypatch.setenv("PULSE_REGISTRY_DB", str(restored_registry))
    assert incidents.incident(incident_id) == acknowledged
    assert diagnostics.latest(incident_id) == result
    assert diagnostics.acquire(UUID(int=1)) == (None, "diagnosis_daily_limit")
    assert targets.registered(("node-b", "unknown")) == ["node-b"]
    with pytest.raises(FileExistsError):
        snapshot(source, restored)
