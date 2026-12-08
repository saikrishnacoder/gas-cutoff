import os
import sqlite3
from contextlib import contextmanager
from pathlib import Path


@contextmanager
def transaction():
    url = os.environ.get("DATABASE_URL", "")
    if url.startswith("sqlite:///"):
        conn = sqlite3.connect(url[10:], timeout=10)
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA foreign_keys=ON")
    elif url.startswith("postgresql://"):
        import psycopg
        from psycopg.rows import dict_row
        conn = psycopg.connect(url, row_factory=dict_row)
    else:
        raise RuntimeError("Set DATABASE_URL to a PostgreSQL URL or sqlite:///path")
    try:
        def query(sql, params=()):
            statement = sql if isinstance(conn, sqlite3.Connection) else sql.replace("?", "%s")
            return conn.execute(statement, params)
        yield query
        conn.commit()
    except BaseException:
        conn.rollback()
        raise
    finally:
        conn.close()


def migrate():
    with transaction() as q:
        for migration in sorted(Path(__file__).with_name("migrations").glob("*.sql")):
            for sql in migration.read_text().split(";"):
                if sql.strip():
                    q(sql)
