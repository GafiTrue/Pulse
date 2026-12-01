from datetime import datetime, timezone

from starlette.exceptions import HTTPException

from app.repositories import incidents
from app.schemas.models import DiagnosticResponse, Hypothesis
from app.services.diagnostic_llm import ProviderError, analyze

KNOWN_ALERTS = {"TargetDown", "HighCPUUsage", "HighMemoryUsage", "DiskAlmostFull"}
THRESHOLDS = {"cpu": ("cpu_pressure", 85), "ram": ("memory_pressure", 90), "disk": ("disk_pressure", 90)}
TEXT = {
    "target_unreachable": ("Exporter reachability may have been interrupted.", "Check the exporter service and network reachability."),
    "cpu_pressure": ("CPU pressure may have contributed.", "Compare workload timing with recorded CPU peaks."),
    "memory_pressure": ("Memory pressure may have contributed.", "Review memory usage and eviction events around the alert."),
    "disk_pressure": ("Disk pressure may have contributed.", "Review filesystem usage around the alert."),
    "insufficient_data": ("Available observations do not identify a cause.", "Inspect the target and collect missing telemetry."),
}


def collect(incident, prom, related):
    # For resolved incidents use the opening window, regardless of today's samples.
    opening = incident.starts_at.timestamp()
    end = min(datetime.now(timezone.utc).timestamp(), opening + 450)
    try:
        metrics = prom.metrics(incident.server_id, "15m", at=end)
        measured = metrics.series
    except HTTPException:
        measured = []
    observations = {
        "incident": {
            "alert": incident.alert_name if incident.alert_name in KNOWN_ALERTS else "other",
            "severity": incident.severity, "status": incident.status,
            "start": incident.starts_at.isoformat(),
            "end": incident.ends_at.isoformat() if incident.ends_at else None,
            "source": "incident",
        }
    }
    allowed = {"insufficient_data": ["incident"]}
    missing = []
    for key in ("cpu", "ram", "disk", "network", "uptime", "availability"):
        series = next((row for row in measured if row.metric == key), None)
        present = False
        for side in ("before", "after"):
            points = [p for p in series.points if p.value is not None
                      and ("before" if p.timestamp.timestamp() < opening else "after") == side] if series else []
            if not points:
                continue
            present = True
            identifier = key + "_" + side
            peak = max(points, key=lambda point: point.value)
            observations[identifier] = {
                "source": "prometheus", "metric": key, "period": side,
                "first": points[0].timestamp.isoformat(), "last": points[-1].timestamp.isoformat(),
                "count": len(points), "unit": peak.unit, "min": min(p.value for p in points),
                "max": peak.value, "peak_at": peak.timestamp.isoformat(),
            }
            if key in THRESHOLDS and peak.value > THRESHOLDS[key][1]:
                allowed.setdefault(THRESHOLDS[key][0], []).append(identifier)
            if key == "availability" and observations[identifier]["min"] == 0:
                allowed.setdefault("target_unreachable", []).append(identifier)
        if not present:
            missing.append(key)
    overlaps = sum(row.id != incident.id and
                   abs((row.starts_at - incident.starts_at).total_seconds()) <= 900 for row in related)
    return observations, allowed, missing, overlaps


async def build(incident, evidence, allowed, missing, overlaps):
    # No server ID, alert text, annotation, log, or credential is sent to the provider.
    mode, answer = await analyze({"records": evidence, "missing": missing,
                                  "related_count": overlaps}, allowed)
    hypotheses = []
    checks = []
    for candidate in answer.hypotheses:
        if any(ref not in allowed.get(candidate.cause, ()) for ref in candidate.evidence):
            raise ProviderError("llm_invalid_evidence")
        summary, check = TEXT[candidate.cause]
        hypotheses.append(Hypothesis(summary=summary, evidence=candidate.evidence,
                                     uncertainty=candidate.uncertainty))
        if check not in checks:
            checks.append(check)
    return DiagnosticResponse(
        mode=mode, generated_at=datetime.now(timezone.utc), hypotheses=hypotheses,
        summary="Incident observations for " + incident.server_id,
        observations=evidence, checks=checks,
        manual_commands=["docker compose ps node-exporter", "docker compose ps prometheus"],
        limitations=["Hypotheses require human verification.",
                     "Opening window: 15 minutes. Missing metrics: " + (", ".join(missing) or "none"),
                     f"Related incidents near the opening: {overlaps}"],
    )
