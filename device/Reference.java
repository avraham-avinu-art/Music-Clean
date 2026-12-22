package com.musicupdater.app;
import android.app.Instrumentation;
import java.util.*;
import java.io.*;
import android.net.Uri;
import org.junit.runner.JUnitCore;

public final class Reference {
    static Instrumentation instrumentation;
    public static String run(Instrumentation runner) throws Exception {
        instrumentation=runner;
        var tests=JUnitCore.runClasses(AcousticFingerprintInstrumentedTest.class,AudioContentInstrumentedTest.class,DuplicateDetectorInstrumentedTest.class);
        if(!tests.wasSuccessful())throw new AssertionError(tests.getFailures().get(0).getTrace());
        if(tests.getRunCount()!=9)throw new AssertionError("unexpected test count "+tests.getRunCount());
        StringBuilder trace=new StringBuilder("tests="+tests.getRunCount());
        try(StoreTestFixture fixture=new StoreTestFixture("trace")){
            Store store=fixture.open();
            AppSettings settings=new AppSettings();
            settings.duplicateMode="smart";
            android.content.Context context=new android.content.ContextWrapper(fixture.context){
              @Override public File getFilesDir(){return fixture.directory;}
              @Override public File getExternalFilesDir(String type){return null;}
            };
            File dir=ManagedMusicDirectory.create(context);
            settings.treeUri=Uri.fromFile(dir).toString();
            Storage storage=new Storage(context,store,settings);
            DuplicateDetector detector=new DuplicateDetector(store,storage,settings,()->false);
            File file=AcousticFingerprintInstrumentedTest.wave(dir,"reference.wav",36,t->AcousticFingerprintInstrumentedTest.sound(t,1));
            var h=AudioHasher.hash(file,()->false);
            String u=Uri.fromFile(file).toString();
            AudioMetadata.Value tags=new AudioMetadata.Value("אור חדש","אהרן רזאל","",36000);
            store.recordFile(u,settings.treeUri,file.getName(),h.size,file.lastModified(),h);
            store.recordMetadata(u,tags);
            var fp=AcousticFingerprint.read(file,()->false);
            if(!fp.usable)throw new AssertionError(fp.reason);
            store.recordFingerprint(u,fp);
            trace.append(h.fullSha256).append(fp.signature);
            List<Song> songs=new ArrayList<>();
            for(String name:new String[]{"אור חדש","חדש אור","אור חדש לייב","אור חדש 2020","אור חדש 2024","שיר אחר","אור חדש",""}){
                Song s=new Song();s.id="local:"+songs.size();s.source="local";s.title=name;
                s.artist=songs.size()==6?"Aharon Razel":"אהרן רזאל";s.durationMs=36000;s.fileName=name+".wav";
                songs.add(s);
                var profiles=MusicIdentity.evidenceProfiles(s.title,s.artist,s.album,"","","",s.identityFilename());
                var titles=MusicIdentity.evidenceTitleKeys(profiles);CatalogDuplicateMatch.addDurationHints(titles,s.durationMs);
                var artists=MusicIdentity.evidenceArtistKeys(profiles);
                var refs=store.duplicateRefs(titles,artists,()->false);
                var acoustic=detector.acousticCandidates(s,AudioMetadata.empty());
                trace.append(s.id).append(name).append(s.artist).append(s.durationMs).append(new TreeSet<>(titles)).append(new TreeSet<>(artists)).append(refs.toString().replace(u,"file")).append(acoustic.toString().replace(u,"file"));
                for(var match:new DuplicateDetector.Match[]{detector.beforeDownload(s),detector.metadataMatch(s,AudioMetadata.empty()),detector.acousticMatch(acoustic,fp)})
                    trace.append(match.uri.replace(u,"file")).append(match.kind).append(match.reason);
                for(Song b:songs){
                    var aProfile=CatalogAnalysis.profile(s);var bProfile=CatalogAnalysis.profile(b);
                    trace.append(MusicIdentity.compare(aProfile,bProfile)).append(CatalogDuplicateMatch.compatible(s,aProfile,b,bProfile));
                }
            }
            for(var m:BuildDuplicateIndex.compile(songs))trace.append(m.song.id).append('/').append(m.smart).append('/').append(m.exact);
            if(!store.duplicateUri(h).equals(u))throw new AssertionError("exact hash retrieval");
        }
        return trace.toString();
    }
}
