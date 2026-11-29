import os


def log_level() -> str:
    level = os.getenv("PULSE_LOG_LEVEL", "INFO").upper()
    if level not in {"DEBUG", "INFO", "WARNING", "ERROR", "CRITICAL"}:
        raise ValueError("Invalid PULSE_LOG_LEVEL")
    return level
