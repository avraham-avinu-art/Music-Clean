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

def verify_exact_only_filter():
    query = (
        "SELECT f.id FROM files f WHERE f.r=? AND (f.bytes<=0 "
        "OR EXISTS (SELECT 1 FROM files u WHERE u.r=f.r AND u.scope=f.scope "
        "AND u.id<>f.id AND u.bytes<=0) "
        "OR EXISTS (SELECT 1 FROM files p WHERE p.r=f.r AND p.scope=f.scope "
        "AND p.id<>f.id AND p.bytes=f.bytes))"
    )
    grouped_query = (
        "WITH unknown AS (SELECT scope FROM files WHERE r=? AND bytes<=0 "
        "GROUP BY scope), repeated AS (SELECT scope,bytes FROM files "
        "WHERE r=? AND bytes>0 GROUP BY scope,bytes HAVING count(*)>1) "
        "SELECT f.id FROM files f LEFT JOIN unknown u ON u.scope=f.scope "
        "LEFT JOIN repeated p ON p.scope=f.scope AND p.bytes=f.bytes "
        "WHERE f.r=? AND (f.bytes<=0 OR u.scope IS NOT NULL OR p.bytes IS NOT NULL)"
    )
    for seed in range(60):
        randomizer = random.Random(seed + 30000)
        db = sqlite3.connect(":memory:")
        db.execute("CREATE TABLE files(id INTEGER PRIMARY KEY,r INTEGER,scope TEXT,"
                   "bytes INTEGER,full TEXT)")
        entries = []
        for i in range(120):
            scope = randomizer.choice(["a", "b", "c"])
            size = randomizer.choice([0, -1, 10, 20, 30, 1000 + i])
            # Equal content necessarily has equal actual size. Unknown
            # declared size is allowed regardless of actual size.
            actual = size if size > 0 else randomizer.choice([10, 20, 30, 1000 + i])
            full = str(actual) + ":" + str(randomizer.randrange(5))
            entries.append((i + 1, 1, scope, size, full))
        db.executemany("INSERT INTO files VALUES(?,?,?,?,?)", entries)
        selected = {row[0] for row in db.execute(query, (1,))}
        grouped_selected = {row[0] for row in db.execute(grouped_query, (1, 1, 1))}
        assert selected == grouped_selected, (seed, "grouped filter differs")
        groups = {}
        for file_id, run, scope, size, full in entries:
            groups.setdefault((scope, full), set()).add(file_id)
        for members in groups.values():
            if len(members) > 1:
                # Every real duplicate must survive the prefilter.
                assert members <= selected, (seed, members - selected)
        # Compare the final exact-content groups, not only candidate
        # inclusion. The filtered scan must emit the same memberships.
        def duplicate_groups(ids):
            result = {}
            for file_id, _, scope, _, digest in entries:
                if file_id in ids:
                    result.setdefault((scope, digest), set()).add(file_id)
            return {key: frozenset(members) for key, members in result.items()
                    if len(members) > 1}
        all_ids = {row[0] for row in entries}
        assert duplicate_groups(all_ids) == duplicate_groups(selected), seed
        db.close()

verify_exact_only_filter()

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
