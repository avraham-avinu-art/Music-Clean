"""Synthetic 50k catalog, run after scripts/test.sh. No personal files."""
import pathlib, tempfile, subprocess, time, resource, sys, hashlib
mode = 'direct' if 'direct' in sys.argv else 'compact'
target = pathlib.Path('build/original.path' if mode=='direct' else 'build/clean.path').read_text().strip()
compact = 'false' if mode=='direct' else 'true'
with tempfile.TemporaryDirectory(dir='build') as out:
    subprocess.run(['java','-jar','build/ecj.jar','-17','-proc:none','-cp',target,'-d',out,
                    'bench/Measure.java','src/Partitions.java'],check=True)
    start=time.monotonic()
    proc=subprocess.Popen(['java','-XX:ActiveProcessorCount=2','-Xmx'+('4g' if mode=='direct' else '128m'),'-Ddir='+out,
                '-Dcompact='+compact,'-cp',out+':'+target+':resources:build/deps/*:build/android.jar',
                'com.musicupdater.app.Measure','50000'])
    code=proc.wait()
    stats=resource.getrusage(resource.RUSAGE_CHILDREN)
    print('exit',code,'elapsed_s',round(time.monotonic()-start,3),'combined_compile_and_run_cpu_s',
          round(stats.ru_utime+stats.ru_stime,3),'max_child_rss_kib',stats.ru_maxrss)
    if code: raise SystemExit(code)
    result=pathlib.Path(out,compact+'-50000').read_bytes()
    assert len(result)==400000
    print('ordered_vector_sha256',hashlib.sha256(result).hexdigest())
