"""Create a checked SQLite snapshot using SQLite's online backup API."""

import argparse
from contextlib import closing
import os
from pathlib import Path
import sqlite3
import tempfile


def snapshot(source: Path, destination: Path) -> None:
    source = source.resolve(strict=True)
    destination = destination.absolute()
    if destination.exists() or destination.is_symlink():
        raise FileExistsError(destination)
    fd, name = tempfile.mkstemp(prefix=".pulse-snapshot-", dir=destination.parent)
    os.close(fd)
    temporary = Path(name)
    try:
        with closing(sqlite3.connect(source.as_uri() + "?mode=ro", uri=True, timeout=5)) as active:
            with closing(sqlite3.connect(temporary)) as copy:
                active.backup(copy)
                copy.execute("PRAGMA journal_mode=DELETE").fetchone()
                if copy.execute("PRAGMA integrity_check").fetchall() != [("ok",)]:
                    raise RuntimeError("SQLite snapshot failed integrity_check")
        with temporary.open("rb+") as data:
            os.fsync(data.fileno())
        if os.name == "nt":
            # Windows rename fails if another process publishes the destination first.
            temporary.rename(destination)
        else:
            os.link(temporary, destination)
    finally:
        temporary.unlink(missing_ok=True)


def main() -> None:
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("source", type=Path)
    cli.add_argument("destination", type=Path)
    args = cli.parse_args()
    snapshot(args.source, args.destination)


if __name__ == "__main__":
    main()
