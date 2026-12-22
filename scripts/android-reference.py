"""Prepare the same instrumentation tests twice without editing the vendored originals."""
from pathlib import Path
import sys, subprocess
out=Path(sys.argv[1])
up=Path(sys.argv[2]) if len(sys.argv)>2 else None
package='com.musicupdater.app'
prefix=Path('app/src')
j=Path('java/com/musicupdater/app')
if up:
    assert subprocess.check_output(['git','-C',up,'rev-parse','HEAD'],text=True).strip()=='b452aef85b022317f2082258eaa88ed3f61d177e'
    subprocess.run(['python3',up/'app/src/main/text/generate.py','--web-output',out/'web','--java-output',out/'gen'],check=True)
for name in [package,'org.musicclean.oracle']:
    target=out/'sources'/name
    target.mkdir(parents=True)
    def emit(path,source):
        text=source.replace('package '+package+';', 'package '+name+';')
        (target/path.name).write_text(text)
    if name!=package:
        for p in [*Path('engine').glob('*.java'),Path('src/UpdatePause.java')]:
            original=p
            if up and p.parent.name=='engine':
                original=up/prefix/('test' if p.stem=='BuildDuplicateIndex' else 'main')/j/p.name
                if p.stem=='AppText':original=out/'gen/com/musicupdater/app'/p.name
            assert p.read_bytes()==original.read_bytes(),p
            emit(p,original.read_text())
    for p in Path('device/upstream').glob('*.java'):
        if up:assert p.read_bytes()==(up/prefix/'androidTest'/j/p.name).read_bytes(),p
        lines=p.read_text().splitlines()
        raw='\n'.join(line for line in lines if not line.startswith(('import androidx.test.', 'import org.junit.runner.RunWith;', '@RunWith(')))
        emit(p,raw.replace('InstrumentationRegistry.getInstrumentation()', 'Reference.instrumentation'))
    emit(Path('Reference.java'),Path('device/Reference.java').read_text())
