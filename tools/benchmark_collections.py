# SPDX-License-Identifier: GPL-3.0-or-later
"""Mide SELECT de colecciones y comprueba la migración v1→v2 sobre SQLite local.

Uso: python tools/benchmark_collections.py . > resultados.json
Solo lee SQL del checkout. Los datos se crean en bases SQLite en memoria.
"""
import argparse
from collections import defaultdict
import gc
import hashlib
import json
import math
import platform
import re
import sqlite3
import statistics
import subprocess
import sys
import time
from pathlib import Path


def split_queries(content):
    parts = re.split(r"^([a-zA-Z]\w*):\s*$", content, flags=re.M)
    queries = dict(zip(parts[1::2], (query.strip() for query in parts[2::2])))
    return parts[0], queries


def load_sql(repo):
    database = repo / "app/src/commonMain/sqldelight/org/infinilect/app/collections/database"
    source = database / "Collections.sq"
    before = "724e82cbcaf01d6a84b67c328784264b40596c13"
    previous = subprocess.check_output(
        ["git", "-C", str(repo), "show", f"{before}:{source.relative_to(repo).as_posix()}"],
        text=True, encoding="utf-8")
    _, previous_queries = split_queries(previous)
    ddl, queries = split_queries(source.read_text(encoding="utf-8"))
    return ddl, queries, previous_queries, database / "1.sqm", hashlib.sha256(source.read_bytes()).hexdigest()


def new_database(ddl):
    connection = sqlite3.connect(":memory:")
    connection.execute("PRAGMA foreign_keys = ON")
    connection.executescript(ddl)
    return connection


def generate(connection, queries, n):
    ids = [(f"fixture-{i % 4}", f"lib-{i // 4:06}") for i in range(n)]
    last = max(0, n - 500)
    with connection:
        connection.executemany(queries["libraryPut"], [
            (*key, f"Libro {i}", "BOOK", None, None, i, i if i >= last else None,
             "reading" if i >= last else "not_started") for i, key in enumerate(ids)])
        connection.executemany(queries["libraryAuthorsPut"], [
            (*key, j, f"Autor {j}-{i % 23}") for i, key in enumerate(ids) for j in range(2)])
        connection.executemany(queries["libraryLanguagesPut"], [(*key, 0, "es") for key in ids])
        connection.executemany(queries["tagCreate"], [(f"Título {i}", f"titulo {i}") for i in range(20)])
        connection.executemany(queries["entryTagAdd"], [
            (*key, (i+j) % 20 + 1) for i, key in enumerate(ids) for j in range(2)])
        connection.executemany(queries["historyPut"], [
            (*key, f"Libro {i}", "BOOK", None, None, i) for i, key in enumerate(ids) if i >= last])
        connection.executemany(queries["historyAuthorsPut"], [
            (*key, j, f"Autor {j}-{i % 23}") for i, key in enumerate(ids) if i >= last for j in range(2)])
        connection.executemany(queries["historyLanguagesPut"], [(*key, 0, "es") for key in ids[last:]])


def stats(samples, fetched):
    ordered = sorted(samples)
    return {
        "filas_materializadas": fetched,
        "mediana_ms": round(statistics.median(ordered), 3),
        "p95_rango_mas_cercano_ms": round(ordered[math.ceil(0.95 * len(samples)) - 1], 3),
        "muestras_ms": [round(x, 4) for x in samples],
    }


def measure(operation, repeats):
    for _ in range(3):
        operation()
    samples = []
    for _ in range(repeats):
        start = time.perf_counter_ns()
        fetched = operation()
        samples.append((time.perf_counter_ns() - start) / 1e6)
    return stats(samples, fetched)


def compare_history(operations, repeats):
    # Interleave the paths and alternate the first one; average ten reads per short timing.
    samples = [[], []]
    for _ in range(3):
        for operation in operations:
            operation()
    for repetition in range(repeats):
        for which in ((0, 1) if repetition % 2 == 0 else (1, 0)):
            start = time.perf_counter_ns()
            for _ in range(10):
                fetched = operations[which]()
            samples[which].append((time.perf_counter_ns() - start) / 1e7)
    return [stats(sample, fetched) for sample in samples]


def migration(v1_ddl, migration_sql):
    c = new_database(v1_ddl)
    with c:
        for key, opened in (("never", None), ("history", None), ("kept", 8)):
            c.execute("INSERT INTO library_entries VALUES ('fixture',?,'Libro','BOOK',NULL,NULL,1,?)", (key, opened))
            c.execute("INSERT INTO library_authors VALUES ('fixture',?,0,'Autor')", (key,))
        c.execute("INSERT INTO reading_history VALUES ('fixture','history','Libro','BOOK',NULL,NULL,7)")
    c.executescript("BEGIN;\n" + migration_sql + "\nCOMMIT;")
    rows = c.execute("SELECT local_id,last_opened_at,reading_state,state_explicit,favorite FROM library_entries ORDER BY local_id").fetchall()
    assert rows == [("history", 7, "reading", 0, 0), ("kept", 8, "reading", 0, 0), ("never", None, "not_started", 0, 0)]
    assert c.execute("SELECT count(*) FROM library_authors").fetchone()[0] == 3
    c.execute("INSERT INTO library_tags VALUES (1,'Etiqueta','etiqueta')")
    c.execute("INSERT INTO library_entry_tags VALUES ('fixture','history',1)")
    c.execute("DELETE FROM library_tags WHERE id=1")
    assert c.execute("SELECT count(*) FROM library_entry_tags").fetchone()[0] == 0
    assert c.execute("SELECT count(*) FROM library_entries").fetchone()[0] == 3
    assert c.execute("SELECT count(*) FROM reading_history").fetchone()[0] == 1
    assert c.execute("PRAGMA foreign_key_check").fetchall() == []
    assert c.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
    c.close()
    return {"filas_de_biblioteca_verificadas": rows, "autores_conservados": 3, "historial_conservado": 1,
            "borrado_de_etiqueta_conserva_libros": True, "foreign_key_check": [], "integrity_check": "ok"}


def run(repo, repeats):
    ddl, queries, previous, migration_path, source_sha = load_sql(repo)
    v1 = (repo / "app/src/jvmSharedTest/resources/collections-v1.sql").read_text(encoding="utf-8")
    results = {
        "plataforma": platform.platform(), "maquina": platform.machine(), "python": platform.python_version(),
        "sqlite": sqlite3.sqlite_version, "collections_sq_sha256": source_sha,
        "metodo": "SQLite en memoria, consultas de Collections.sq, tres calentamientos. Historial A/B alternado: 10 lecturas por muestra y tiempo medio por lectura, incluyendo agrupación Python. Se excluyen Compose, JVM, JDBC, PRAGMA por operación, fsync, red y dispositivo Android.",
        "fixture": "4 fuentes con IDs locales compartidos, 2 autores, 1 idioma y 2 etiquetas por libro, 20 etiquetas; historial=min(n,500), página=50, orden determinista, límite libraryList=5000. 10000 es extrapolación fuera del límite.",
        "repeticiones": repeats, "migracion_v1_v2": migration(v1, migration_path.read_text(encoding="utf-8")),
        "series": [],
    }
    for n in (100, 1000, 5000, 10000):
        c = new_database(ddl)
        generate(c, queries, n)

        def all_rows(query, parameters=()):
            return c.execute(queries[query], parameters).fetchall()

        def list_library():
            groups = [all_rows(name) for name in ("tagsList", "allEntryTags", "libraryAllAuthors", "libraryAllLanguages")]
            groups.append(all_rows("libraryList", (5000,)))
            return sum(map(len, groups))

        def list_history_before():
            parents = c.execute(previous["historyList"], (50,)).fetchall()
            return [(entry, [v for v, in c.execute(previous["historyAuthors"], entry[:2])],
                     [v for v, in c.execute(previous["historyLanguages"], entry[:2])]) for entry in parents]

        def bind_page(name, local_ids):
            markers = ",".join("?" for _ in local_ids)
            return queries[name].replace(":source", "?").replace(":localIds", f"({markers})")

        def list_history_after():
            parents = all_rows("historyList", (50,))
            keys_by_source = defaultdict(list)
            for source, local_id, *_ in parents:
                keys_by_source[source].append(local_id)
            authors, languages = defaultdict(list), defaultdict(list)
            for source, local_ids in keys_by_source.items():
                for name, metadata in (("historyAuthorsForPage", authors), ("historyLanguagesForPage", languages)):
                    for local_id, value in c.execute(bind_page(name, local_ids), (source, *local_ids)):
                        metadata[(source, local_id)].append(value)
            return [(entry, authors[entry[:2]], languages[entry[:2]]) for entry in parents]

        statements = []
        c.set_trace_callback(statements.append)
        before = list_history_before()
        assert len(statements) == 101
        statements.clear()
        after = list_history_after()
        assert len(statements) == 9
        c.set_trace_callback(None)
        assert before == after
        assert len(after) == 50 and all(len(authors) == 2 and len(languages) == 1 for _, authors, languages in after)

        def history_count(operation):
            return sum(1 + len(authors) + len(languages) for _, authors, languages in operation())

        def plan(query, args):
            return [row[-1] for row in c.execute("EXPLAIN QUERY PLAN " + queries[query], args)]

        gc.collect()
        baseline_history, current_history = compare_history(
            (lambda: history_count(list_history_before), lambda: history_count(list_history_after)), repeats)
        summary = {
            "libros": n, "dentro_del_limite": n <= 5000, "historial": min(n, 500),
            "listado_biblioteca_5_select": measure(list_library, repeats),
            "historial_antes_101_select": baseline_history,
            "historial_despues_9_select": current_history,
            "library_list_solo_1_select": measure(lambda: len(all_rows("libraryList", (5000,))), repeats),
            "planes": {q: plan(q, args) for q, args in (
                ("libraryList", (5000,)), ("historyList", (50,)),
                ("historyPrune", (500,)), ("libraryAllAuthors", ()), ("libraryAllLanguages", ()),
                ("allEntryTags", ()), ("tagDelete", (1,)))},
        }
        for name in ("historyAuthorsForPage", "historyLanguagesForPage"):
            ids = ["lib-000000", "lib-000001"]
            summary["planes"][name] = [row[-1] for row in c.execute(
                "EXPLAIN QUERY PLAN " + bind_page(name, ids), ("fixture-0", *ids))]
        results["series"].append(summary)
        c.close()
    return results


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("checkout", type=Path)
    parser.add_argument("--repeticiones", type=int, default=21)
    args = parser.parse_args()
    if args.repeticiones < 1:
        parser.error("Se requiere como mínimo una repetición.")
    sys.stdout.reconfigure(encoding="utf-8")
    print(json.dumps(run(args.checkout.resolve(), args.repeticiones), indent=2, ensure_ascii=False))
