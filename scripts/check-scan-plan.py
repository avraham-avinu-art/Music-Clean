#!/usr/bin/env python3
"""Check that candidate-first ordering is a permutation of the legacy scan.

This tests planning only; it does not replace device-level duplicate parity tests.
"""
import random
import sqlite3

ORDER = (
    "SELECT f.id,f.volume,f.uri FROM files f LEFT JOIN "
    "(SELECT scope,bytes FROM files WHERE r=? AND bytes>0 "
    "GROUP BY scope,bytes HAVING count(*)>1) peers "
    "ON peers.scope=f.scope AND peers.bytes=f.bytes "
    "WHERE f.r=? ORDER BY CASE WHEN peers.bytes IS NULL THEN 1 ELSE 0 END,f.id"
)
CENSUS = (
    "SELECT coalesce(sum(n),0) FROM "
    "(SELECT count(*) AS n FROM files WHERE r=? AND bytes>0 "
    "GROUP BY scope,bytes HAVING count(*)>1)"
)

def verify(seed, count):
    randomizer = random.Random(seed)
    db = sqlite3.connect(":memory:")
    db.execute("CREATE TABLE files(id INTEGER PRIMARY KEY,r INTEGER,scope TEXT,"
               "bytes INTEGER,volume TEXT,uri TEXT)")
    entries = []
    for i in range(count):
        scope = randomizer.choice(["*", "primary", "sd", "folder"])
        size = randomizer.choice([-1, 0, 1, 32, 100, 100, 100, 1024, 65536, i + 100000])
        run = randomizer.choice([1, 1, 1, 2])
        entries.append((i + 1, run, scope, size, "primary", "content://media/" + str(i)))
    db.executemany("INSERT INTO files VALUES(?,?,?,?,?,?)", entries)
    original = [x[0] for x in db.execute("SELECT id FROM files WHERE r=1 ORDER BY id")]
    ordered = [x[0] for x in db.execute(ORDER, (1, 1))]
    assert len(ordered) == len(set(ordered)) == len(original)
    assert set(ordered) == set(original), (seed, count, "missing or extra files")
    candidates = sum(
        1 for _, run, scope, size, _, _ in entries
        if run == 1 and size > 0 and sum(
            1 for _, r2, s2, z2, _, _ in entries
            if r2 == 1 and s2 == scope and z2 == size) > 1)
    assert db.execute(CENSUS, (1,)).fetchone()[0] == candidates
    db.close()

for count in (0, 1, 2, 10, 100, 1000):
    for seed in range(25):
        verify(seed, count)
print("Candidate planning parity: 150 cases passed")
