# בדיקת שאילתות הספרייה במארח
SQLite נפרד במחשב Linux. הסקריפט יוצר בכל גודל מסד זמני לפי הגדרות הטבלאות והאינדקסים במימוש. לכל עשר רשומות נוצרת קבוצה אחת בת שני חברים. זמני חיפוש, מיון ושליפת קבוצה הם חציון שבע שאילתות. זמן ההכנסה מתייחס לטרנזקציה אחת. הגודל הוא מספר הדפים כפול גודל הדף ואינו כולל WAL. זמן המעבד ושיא הזיכרון מתייחסים לכל תהליך Python. אין כאן מדידת פענוח, זיהוי או ציור מסך בטלפון.

ב־50,000 רשומות חיפוש הקובץ האחרון החזיר את מזהה הקובץ הנכון בכ־38 מילישניות. המיון היורד לפי גודל ארך כ־216 מילישניות. יש סיכון לעיכוב תצוגה כשהשאילתה רצה בשרשור הממשק.

## תוצאות
```text
SQLite 3.53.1
{"rows": 100, "insert_ms": 9.56, "db_bytes": 159744, "search_ms": 0.311, "size_sort_ms": 0.835, "group_ms": 0.049}
{"rows": 1000, "insert_ms": 25.48, "db_bytes": 835584, "search_ms": 0.693, "size_sort_ms": 3.975, "group_ms": 0.193}
{"rows": 10000, "insert_ms": 306.96, "db_bytes": 7663616, "search_ms": 7.736, "size_sort_ms": 44.634, "group_ms": 1.219}
{"rows": 20000, "insert_ms": 521.23, "db_bytes": 15163392, "search_ms": 15.369, "size_sort_ms": 61.664, "group_ms": 2.36}
{"rows": 50000, "insert_ms": 1361.76, "db_bytes": 37720064, "search_ms": 37.988, "size_sort_ms": 216.112, "group_ms": 6.06}
cpu_seconds 5.177 peak_rss_kib 14208
```

## שחזור משורש הפרויקט
```python
"""Run from the checkout root. Read-only query timing on disposable SQLite files."""
import re, pathlib, sqlite3, tempfile, time, statistics, json, resource

source = pathlib.Path('src/Library.java').read_text()
ddl = [''.join(re.findall(r'"([^"]+)"', line)) for line in
       re.findall(r'sql\(\s*("CREATE .*?)\);',source,re.S)]
assert len(ddl) == 15, len(ddl)
listing = """SELECT *,coalesce((SELECT group_concat(engine) FROM groupset WHERE f=files.id),'')
matches FROM files WHERE r=1"""
search = ("SELECT * FROM ("+listing+") WHERE (search LIKE ? OR search LIKE ? OR name LIKE ?) "
          "AND format LIKE ? AND folder LIKE ? AND volume LIKE ? AND matches LIKE ? ")
def run(db,n):
    for line in ddl:
        db.execute(line)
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
    measure('search_ms',search+' ORDER BY name,id LIMIT 36',args,n)
    measure('size_sort_ms',search+' ORDER BY bytes DESC,id LIMIT 36',['%']*7,n)
    measure('group_ms',listing+" AND id IN(SELECT f FROM groupset WHERE r=1 AND engine=? AND g=?) ORDER BY id",('קטלוג','0'),1)
    print(json.dumps(result))
print('SQLite',sqlite3.sqlite_version)
for n in [100,1000,10000,20000,50000]:
    with tempfile.TemporaryDirectory() as d:
        db=sqlite3.connect(d+'/test.db')
        run(db,n)
        db.close()
print('cpu_seconds',round(time.process_time(),3),'peak_rss_kib',resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
```
