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
    # The staged order must preserve the exact-file candidate graph, not
    # merely the set of discovered files. Compare group membership against
    # the original input order for every scope and known size.
    def exact_groups(ids):
        lookup = {entry[0]: entry for entry in entries}
        groups = {}
        for file_id in ids:
            _, run, scope, size, _, _ = lookup[file_id]
            if run == 1 and size > 0:
                groups.setdefault((scope, size), set()).add(file_id)
        return {key: frozenset(members) for key, members in groups.items()
                if len(members) > 1}

    assert exact_groups(ordered) == exact_groups(original)
    # Candidate groups must be prioritized, while preserving the original
    # order within each priority class.
    group_members = set().union(*exact_groups(original).values()) if exact_groups(original) else set()
    assert ordered == (
        [i for i in original if i in group_members]
        + [i for i in original if i not in group_members]
    ), (seed, count, "candidate priority mismatch")
    candidates = sum(
        1 for _, run, scope, size, _, _ in entries
        if run == 1 and size > 0 and sum(
            1 for _, r2, s2, z2, _, _ in entries
            if r2 == 1 and s2 == scope and z2 == size) > 1)
    assert db.execute(CENSUS, (1,)).fetchone()[0] == candidates
    db.close()

def verify_full_only_filter():
    sql = (
        "WITH unknown AS (SELECT scope FROM files WHERE r=? AND bytes<=0 "
        "GROUP BY scope), repeated AS (SELECT scope,bytes FROM files "
        "WHERE r=? AND bytes>0 GROUP BY scope,bytes HAVING count(*)>1) "
        "SELECT f.id FROM files f LEFT JOIN unknown u ON u.scope=f.scope "
        "LEFT JOIN repeated p ON p.scope=f.scope AND p.bytes=f.bytes "
        "WHERE f.r=? AND (f.bytes<=0 OR u.scope IS NOT NULL OR p.bytes IS NOT NULL)"
    )
    for seed in range(100):
        rng = random.Random(seed + 12345)
        db = sqlite3.connect(":memory:")
        db.execute("CREATE TABLE files(id INTEGER PRIMARY KEY,r INTEGER,scope TEXT,bytes INTEGER)")
        rows = []
        for i in range(120):
            rows.append((i + 1, rng.choice([1, 1, 2]),
                         rng.choice(["a", "b", "c"]),
                         rng.choice([-1, 0, 100, 200, 300, 1000 + i])))
        db.executemany("INSERT INTO files VALUES(?,?,?,?)", rows)
        selected = {x[0] for x in db.execute(sql, (1, 1, 1))}
        current = [x for x in rows if x[1] == 1]
        for file_id, _, scope, size in current:
            must_keep = size <= 0 or any(
                other_id != file_id and other_scope == scope and
                (other_size <= 0 or other_size == size)
                for other_id, _, other_scope, other_size in current)
            assert (file_id in selected) == must_keep, (seed, file_id)
        # Full-file equality requires matching known byte lengths. Unknown
        # byte lengths are never used to exclude possible matches.
        db.close()

verify_full_only_filter()

def verify_cross_size_audio_requirement():
    # Mode 4 emits both full-file and audio-payload groups. Two files can
    # have different container sizes and still share the same audio digest.
    entries = [
        (1, "scope-a", 100, "file-a", "audio-same"),
        (2, "scope-a", 140, "file-b", "audio-same"),
        (3, "scope-a", 200, "file-c", "audio-other"),
    ]
    audio_groups = {}
    for file_id, scope, size, full, audio in entries:
        audio_groups.setdefault((scope, audio), set()).add(file_id)
    assert {1, 2} in audio_groups.values()
    # Filtering unique file sizes would discard both members.
    size_counts = {}
    for _, scope, size, _, _ in entries:
        size_counts[(scope, size)] = size_counts.get((scope, size), 0) + 1
    assert all(size_counts[(scope, size)] == 1 for _, scope, size, _, _ in entries)

verify_cross_size_audio_requirement()

def verify_duplicate_group_parity():
    # Verify that a candidate-first scan yields exactly the same final
    # content-hash groups as the legacy order, including cross-size audio
    # matches and isolated files. Hashes stand in for the original analyzer's
    # deterministic results; this is not an acoustic-fingerprint test.
    for seed in range(40):
        randomizer = random.Random(seed + 9000)
        db = sqlite3.connect(":memory:")
        db.execute("CREATE TABLE files(id INTEGER PRIMARY KEY,r INTEGER,scope TEXT,"
                   "bytes INTEGER,volume TEXT,uri TEXT,full TEXT,audio TEXT,role INTEGER)")
        entries = []
        for i in range(150):
            scope = randomizer.choice(["*", "primary", "sd"])
            size = randomizer.choice([0, 128, 256, 512, 1024])
            full = "full:" + str(randomizer.randrange(40))
            audio = "audio:" + str(randomizer.randrange(25))
            role = randomizer.randrange(2)
            entries.append((i + 1, 1, scope, size, "primary",
                            "content://media/" + str(i), full, audio, role))
        db.executemany("INSERT INTO files VALUES(?,?,?,?,?,?,?,?,?)", entries)
        legacy = [row[0] for row in db.execute(
            "SELECT id FROM files WHERE r=1 ORDER BY id")]
        staged = [row[0] for row in db.execute(ORDER, (1, 1))]
        lookup = {row[0]: row for row in entries}

        def groups(ids, column):
            result = {}
            for file_id in ids:
                row = lookup[file_id]
                result.setdefault((row[2], row[column]), set()).add(file_id)
            return {key: frozenset(value) for key, value in result.items()
                    if len(value) > 1}
        for column in (6, 7):
            assert groups(legacy, column) == groups(staged, column), (
                seed, column, "duplicate group mismatch")
        db.close()

verify_duplicate_group_parity()

def verify_discovery_upsert():
    # Compare the old INSERT OR IGNORE + protected-role UPDATE semantics
    # with the new one-statement UPSERT for overlapping scan roots.
    for roles in ((0,), (1,), (0, 1), (1, 0), (0, 0), (1, 1),
                  (0, 1, 0), (1, 0, 1)):
        def database():
            db = sqlite3.connect(":memory:")
            db.execute("CREATE TABLE files(r INTEGER,k TEXT,role INTEGER,"
                       "name TEXT,UNIQUE(r,k))")
            return db
        legacy, staged = database(), database()
        for role in roles:
            legacy.execute(
                "INSERT OR IGNORE INTO files(r,k,role,name) VALUES(1,'same',?,'first')",
                (role,))
            if role == 1:
                legacy.execute("UPDATE files SET role=1 WHERE r=1 AND k='same'")
            staged.execute(
                "INSERT INTO files(r,k,role,name) VALUES(1,'same',?,'first') "
                "ON CONFLICT(r,k) DO UPDATE SET role=max(files.role,excluded.role)",
                (role,))
        assert legacy.execute("SELECT * FROM files").fetchall() == (
            staged.execute("SELECT * FROM files").fetchall()), roles
        legacy.close()
        staged.close()

verify_discovery_upsert()

for count in (0, 1, 2, 10, 100, 1000):
    for seed in range(25):
        verify(seed, count)
print("Candidate planning parity: 150 cases passed")
