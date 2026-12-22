"""Generate descriptor-only adapters from the pinned readers. Never edit upstream files."""
import pathlib,sys
out=pathlib.Path(sys.argv[1])
s=pathlib.Path('engine/AudioContent.java').read_text()
assert s.count('extractor.setDataSource(file.getAbsolutePath());')==1
s=s.replace('AudioContent','DescriptorContent').replace('validate(File file)','validate(java.io.FileDescriptor file)').replace('extractor.setDataSource(file.getAbsolutePath());','extractor.setDataSource(file);')
(out/'DescriptorContent.java').write_text(s)
m=pathlib.Path('engine/AudioMetadata.java').read_text()
extract=m[m.index('    private static void check('):m.index('    public static Value read(')]
extract=extract.replace('private static','static').replace('Value extract(', 'AudioMetadata.Value extract(').replace('new Value(', 'new AudioMetadata.Value(')
(out/'DescriptorTags.java').write_text('''package com.musicupdater.app;
import java.util.function.BooleanSupplier;
import android.media.MediaMetadataRetriever;
final class DescriptorTags {
'''+extract+'}\n')
# Keep the original class intact. This separate pass continues past a hit in
# the same ordered candidate loops and emits the same accepted Match objects.
import re
d=pathlib.Path("engine/DuplicateDetector.java").read_text().replace("DuplicateDetector","DescriptorMatches")
d=d.replace("public final class DescriptorMatches {","""final class DescriptorMatches {
    java.util.function.Consumer<Match> emit;
    java.util.function.Consumer<String> examinedRef;
""")
d,n=re.subn(r'return new Match\(ref,([^;]+)\);',r'emit.accept(new Match(ref,\1));',d)
assert n==2
d=d.replace(" Evidence c"," DuplicateDetector.Evidence c").replace("valid(Evidence candidate)","valid(DuplicateDetector.Evidence candidate)")
d=d.replace('if (!examined.add(ref)) continue;', 'if (!examined.add(ref)) continue; examinedRef.accept(ref);')
(out/'DescriptorMatches.java').write_text(d)
