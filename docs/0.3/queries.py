"""Run from the checkout root. Read-only query timing on disposable SQLite files."""
import re, pathlib, sqlite3, tempfile, time, statistics, json, resource

source = pathlib.Path('src/Library.java').read_text()
ddl = [''.join(re.findall(r'"([^"]+)"', line)) for line in
       re.findall(r'sql\(\s*("CREATE .*?)\);',source,re.S)]
assert len(ddl) >= 15, len(ddl)
listing = """SELECT *,coalesce((SELECT group_concat(DISTINCT engine) FROM groupset WHERE f=files.id),'')
matches,coalesce((SELECT available FROM collection WHERE f=files.id),1) online FROM files WHERE r=1"""
search = ("SELECT * FROM ("+listing+") WHERE (search LIKE ? OR search LIKE ? OR name LIKE ?) "
          "AND format LIKE ? AND folder LIKE ? AND volume LIKE ? AND matches LIKE ? ")
def run(db,n):
    for line in ddl:
        db.execute(line)
    db.execute("CREATE TABLE collection(k TEXT PRIMARY KEY,f INTEGER UNIQUE,available INTEGER)")
    db.execute("PRAGMA journal_mode=WAL")
    start=time.perf_counter()
    for i in range(n):
        k='primary:Music/dir%d/%d.mp3'%(i%50,i)
        name='שיר %d.mp3'%i
        db.execute("""INSERT INTO files(id,r,k,uri,name,folder,volume,role,bytes,modified,created,format,title,artist,album,duration,bitrate,full,audio,md5,tags,search,issue,scope)
            VALUES(?,1,?,?,?,?,?,0,?,0,0,'mp3',?,?,?,180000,256000,?,?,?,'{}',?,'','*')""",
            (i+1,k,'content://test/'+str(i),name,'dir%d'%(i%50),'primary',i*1331,name,'אמן','אלבום',f'{i:064x}',f'{i:064x}',f'{i:032x}',name))
        if i%10 in [0,1]:
            db.execute("INSERT INTO groupset VALUES(1,'קטלוג',?,?,'בדיקה')",(str(i//10),i+1))
    db.commit()
    result={'rows':n, 'insert_ms':round((time.perf_counter()-start)*1000,2)}
    result['db_bytes']=db.execute('pragma page_count').fetchone()[0]*db.execute('pragma page_size').fetchone()[0]
    term='%שיר '+str(n-1)+'.mp3%'
    args=[term]*3+['%']*4
    def measure(key,q,p,expected):
        times=[]
        for i in range(7):
            t=time.perf_counter_ns()
            rows=db.execute(q,p).fetchall()
            times.append((time.perf_counter_ns()-t)/1000000)
            assert rows[0][0]==expected
        result[key]=round(statistics.median(times),3)
    fast="SELECT * FROM ("+listing+") WHERE 1"
    original='SELECT count(*) FROM ('+search+')'
    optimized='SELECT count(*) FROM ('+fast+')'
    for q,params in [(search,['%']*7),(fast,[])]:
        assert db.execute('select count(*) from ('+q+')',params).fetchone()[0]==n
    measure('count_old_ms',original,['%']*7,n)
    measure('count_new_ms',optimized,[],n)
    measure('list_ms',fast+' ORDER BY name,id LIMIT 48',[],1)
    measure('sort_new_ms',fast+' ORDER BY bytes DESC,id LIMIT 48',[],n)
    measure('search_new_ms',fast+' AND (search LIKE ? OR search LIKE ? OR name LIKE ?) ORDER BY name,id LIMIT 48',args[:3],n)
    measure('search_ms' ,search+' ORDER BY name,id LIMIT 48',args,n)
    measure('size_sort_ms',search+' ORDER BY bytes DESC,id LIMIT 48',['%']*7,n)
    measure('group_ms',listing+" AND id IN(SELECT f FROM groupset WHERE r=1 AND engine=? AND g=?) ORDER BY id",('קטלוג','0'),1)
    print(json.dumps(result))
print('SQLite',sqlite3.sqlite_version)
for n in [100,1000,10000,20000,50000]:
    with tempfile.TemporaryDirectory() as d:
        db=sqlite3.connect(d+'/test.db')
        run(db,n)
        db.close()
print('cpu_seconds',round(time.process_time(),3),'peak_rss_kib',resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
