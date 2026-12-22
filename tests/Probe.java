package com.musicupdater.app;
import java.util.*;
public final class Probe {
 public static void main(String[] args){
  List<Song> songs=new ArrayList<>();
  for(String title:new String[]{"אור חדש","חדש אור","אור חדש לייב","אור חדש 2024","אור חדש 2025","אור חדש","אור חדש",""}){
   Song s=new Song(); s.source="local"; s.id="local:"+songs.size(); s.title=title;
   s.artist=songs.size()==5?"אהרון רזאל":songs.size()==6?"Aharon Razel":"אהרן רזאל";
   s.durationMs=180000+songs.size()*1000; s.fileName=title+".mp3";
   songs.add(s);
   var p=CatalogAnalysis.profile(s);
   System.out.println(s.id+" "+title+" "+s.artist+" "+s.durationMs+" "+new TreeSet<>(CatalogDuplicateMatch.artistKeys(s,p))+" "+new TreeSet<>(CatalogDuplicateMatch.titleKeys(s,p)));
   for(Song b:songs)if(s!=b){
    var q=CatalogAnalysis.profile(b);
    System.out.println(s.id+" "+b.id+" "+MusicIdentity.compare(p,q)+" "+CatalogDuplicateMatch.compatible(s,p,b,q)+" "+CatalogDuplicateMatch.priority(s,b));
   }
  }
  for(var m:BuildDuplicateIndex.compile(songs))System.out.println(m.song.id+" smart="+m.smart+" exact="+m.exact);
 }
}
