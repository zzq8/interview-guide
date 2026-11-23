"""Isolated storage for the 100-row timing experiment."""

import os
import sqlite3
from array import array
from contextlib import ExitStack, contextmanager
from pathlib import Path
from tempfile import TemporaryDirectory
from uuid import uuid4


class LocalStorage:
    def __init__(self, stack, consumers):
        path = Path(stack.enter_context(TemporaryDirectory())) / "pilot.db"
        self.connections = [sqlite3.connect(path, check_same_thread=False, timeout=30) for _ in range(consumers)]
        for conn in self.connections:
            stack.callback(conn.close)
        self.connections[0].execute("PRAGMA journal_mode=WAL")
        self.connections[0].execute("CREATE TABLE segments (id INTEGER, ordinal INTEGER, vector BLOB, PRIMARY KEY (id, ordinal))")
        self.versions = {"sqlite": sqlite3.sqlite_version}

    def commit_record(self, conn, index, vectors):
        with conn:
            conn.executemany("INSERT INTO segments VALUES (?, ?, ?)",
                             [(index, n, array("f", v).tobytes()) for n, v in enumerate(vectors)])

    def counts(self):
        return self.connections[0].execute("SELECT count(*), sum(ordinal=0), sum(ordinal>0) FROM segments").fetchone()


class PostgresStorage:
    def __init__(self, stack, consumers):
        import psycopg
        from psycopg import sql
        self.connections = []
        for _ in range(consumers):
            conn = psycopg.connect(os.environ["PILOT_PG_DSN"], autocommit=True)
            stack.callback(conn.close)
            self.connections.append(conn)
        owner = self.connections[0]
        version = owner.execute("SELECT current_setting('server_version'), extversion FROM pg_extension WHERE extname='vector'").fetchone()
        if version is None:
            raise ValueError("实验数据库须已安装 pgvector 扩展")
        self.versions = {"postgres": version[0], "pgvector": version[1]}
        table = sql.Identifier("recordkb_pilot_" + uuid4().hex)
        owner.execute(sql.SQL("CREATE TABLE {} (id integer, ordinal integer, embedding vector(1024), PRIMARY KEY(id, ordinal))").format(table))
        stack.callback(owner.execute, sql.SQL("DROP TABLE {}").format(table))
        self.insert = sql.SQL("INSERT INTO {} VALUES (%s,%s,%s::vector)").format(table)
        self.count = sql.SQL("SELECT count(*), count(*) FILTER (WHERE ordinal=0), count(*) FILTER (WHERE ordinal>0) FROM {}").format(table)

    def commit_record(self, conn, index, vectors):
        with conn.transaction(), conn.cursor() as cursor:
            cursor.executemany(self.insert, [(index, n, str(v)) for n, v in enumerate(vectors)])

    def counts(self):
        return self.connections[0].execute(self.count).fetchone()


@contextmanager
def storage(kind, consumers):
    with ExitStack() as stack:
        yield PostgresStorage(stack, consumers) if kind == "postgres" else LocalStorage(stack, consumers)
