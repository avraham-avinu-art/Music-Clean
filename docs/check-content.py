"""Measure both content membership paths on the same data. Run from checkout root."""
import pathlib
import re
import sqlite3
import tempfile
import time

source = pathlib.Path('src/Library.java').read_text()
ddl = [''.join(re.findall(r'"([^"]+)"', line))
       for line in re.findall(r'sql\(\s*("CREATE .*?)\);', source, re.S)]
insert = source.split('void contentGroups(', 1)[1].split('sql(', 1)[1].split('",\n', 1)[0] + '"'


def statement(column, cross):
    assert column in ('audio', 'full')
    rule = '(policy == 3 ? " AND min(role)<>max(role)" : "")'
    assert rule in insert
    expression = insert.replace(rule, '" AND min(role)<>max(role)"' if cross else '""')
    fragments = [token.strip() for token in expression.split('+')]
    assert all(t == 'column' or re.fullmatch(r'"[^"]*"', t) for t in fragments)
    return ''.join(column if t == 'column' else t[1:-1] for t in fragments)


def data(n, scope_count):
    for i in range(n):
        # Rare exact repeats, more audio repeats, absent signatures and repeated keys in other scopes.
        yield (1, str(i), str((i // 9) % scope_count), (i % 7 == 0),
               '' if i % 37 == 0 else f'{i - (i % 11 == 1):064x}',
               '' if i % 37 == 0 or i % 5 == 0 else f'{i // 3:064x}')
    yield (2, 'other', '0', 1, f'{11:064x}', f'{3:064x}')


def compare(db, n, scopes, cross):
    db.execute('DELETE FROM files')
    db.executemany('INSERT INTO files(r,k,scope,role,full,audio) VALUES(?,?,?,?,?,?)', data(n, scopes))
    db.commit()
    expected = []
    elapsed = []
    for optimized in (False, True):
        db.execute('DELETE FROM groupset')
        start = time.perf_counter()
        for column in ('full', 'audio'):
            if optimized:
                db.execute(statement(column, cross), (column, 'test', 1, 1))
            else:
                rows = db.execute(f"SELECT scope,{column},id FROM files WHERE r=1 AND {column}<>'' ORDER BY id")
                db.executemany("INSERT INTO groupset VALUES(1,?,?,?,'test')",
                               ((column, scope+'#'+digest, f) for scope, digest, f in rows))
        if not optimized:
            db.execute("DELETE FROM groupset WHERE (engine,g) IN (SELECT engine,g FROM groupset JOIN files ON f=id GROUP BY engine,g HAVING count(*)<2"
                       + (" OR min(role)=max(role)" if cross else "") + ")")
        db.commit()
        elapsed.append(round(1000*(time.perf_counter()-start), 2))
        actual = db.execute("SELECT engine,g,f FROM groupset ORDER BY engine,g,f").fetchall()
        if optimized:
            assert actual == expected
        else:
            expected = actual
    print(n, scopes, cross, len(expected), *elapsed)


print('rows scopes cross memberships old_ms indexed_ms')
with tempfile.TemporaryDirectory() as tmp:
    db = sqlite3.connect(tmp+'/measure.db')
    for line in ddl:
        db.execute(line)
    db.execute('PRAGMA journal_mode=WAL')
    for params in [(100, 1, False), (1000, 9, True), (10000, 1, False), (50000, 100, False), (50000, 1, True)]:
        compare(db, *params)
    db.close()
