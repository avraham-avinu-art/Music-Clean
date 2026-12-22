"""Reproduce the two Browser query shapes against deterministic, non-null scan rows."""
import itertools, pathlib, random, re, sqlite3
from time import perf_counter

db = sqlite3.connect(':memory:')
for path in ('Library','Scope'):
    text = pathlib.Path(f'src/{path}.java').read_text()
    for line in re.findall(r'sql\(\s*("CREATE .*?)\);',text,re.S):
        db.execute(''.join(re.findall(r'"([^"]+)"', line)))
clean = pathlib.Path('src/Clean.java').read_text()
orders = re.findall(r'"(\w+)"',clean.split('String[] orders = {',1)[1].split('};',1)[0])
assert len(orders)==14
random.seed(503)
for i in range(500):
    ext = random.choice(['mp3','aac','flac'])
    vol = random.choice(['primary','ABCD'])
    folder = f'{vol}/dir{i%5}'
    name = f'שיר {i}.{ext}'
    data = (i+1,f'{folder}/{name}',name,folder,vol,i*7,i%17,ext,'שיר '+str(i),'artist '+str(i%5),
            str(i%8),i*3,i%6,f'{i:064x}',name,'error' if i%57==0 else '')
    db.execute("""INSERT INTO files(id,r,k,name,folder,volume,bytes,modified,format,title,artist,album,
     duration,bitrate,full,search,issue,removed) VALUES(?,1,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0)""",data)
    db.execute("INSERT INTO collection SELECT k,id,1 FROM files WHERE id=?",(i+1,))
    if i%3: db.execute("INSERT INTO groupset VALUES(1,'קטלוג',?,?,'test')",(str(i//3),i+1))
for library in (True,False):
    member='f=files.id'
    base='r=1'
    if library:
        member="f IN (SELECT other.id FROM files other WHERE other.r=1 AND other.k=files.k AND other.full=files.full AND other.removed=0)"
        base="removed=0 AND id IN(SELECT f FROM collection)"
    q=f"""SELECT * FROM (SELECT *,coalesce((SELECT group_concat(DISTINCT engine) FROM groupset
    WHERE {member}),'') matches,coalesce((SELECT available FROM collection WHERE f=files.id),1) online
    FROM files WHERE {base}) WHERE 1"""
    checked=0
    t=perf_counter()
    for field,direction,mask in itertools.product(orders,[' ASC',' DESC'],range(32)):
        predicates=['(search LIKE ? OR search LIKE ? OR name LIKE ?)','format LIKE ?','folder LIKE ?','volume LIKE ?','matches LIKE ?']
        values=['שיר 1','mp3','dir2','primary','קטלוג']
        def fetch(optimized):
            sql=q
            args=[]
            for i,cond in enumerate(predicates):
                value=values[i] if mask&(1<<i) else ''
                if optimized and not value: continue
                sql+=' AND '+cond
                args+=['%'+value+'%']*cond.count('?')
            sql+=' ORDER BY '+field+direction+',id'
            return [r[0] for r in db.execute(sql,args)]
        assert fetch(False)==fetch(True),(field,direction,mask)
        checked+=1
    print('library',library,'ordered vectors identical',checked,'seconds',round(perf_counter()-t,2))
