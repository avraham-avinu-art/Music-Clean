package com.musicupdater.app;

import java.util.*;

public class Orders {
  public static void main(String[] args) {
    var titles =
        List.of(
            "אור חדש",
            "אור חדש",
            "חדש אור",
            "אור חדש לייב",
            "אור חדש 2024",
            "אור חדש 2025",
            "אור חדש",
            "אור חדש",
            "שיר אחר",
            "",
            "אור חדש - גרסה אקוסטית",
            "אור חדש");
    var observed = new HashSet<String>();
    for (int seed = 0; seed < 24; seed++) {
      var songs = new ArrayList<Song>();
      for (String title : titles) {
        int k = songs.size();
        Song s = new Song();
        s.id = "local:" + k;
        s.source = "local";
        s.fileName = title + ".mp3";
        s.title = title;
        s.artist =
            k == 6
                ? "Aharon Razel"
                : k == 7 ? "אהרון רזאל" : k == 11 ? "אהרן רזאל ואברהם פריד" : "אהרן רזאל";
        s.durationMs = k == 9 ? 0 : 180000 + k * 1000;
        if (k < 2) s.md5 = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        songs.add(s);
      }
      Collections.shuffle(songs, new Random(seed));
      var members = BuildDuplicateIndex.compile(songs);
      TreeSet<String> pairs = new TreeSet<>();
      for (var m : members)
        for (var n : members)
          if (m.song.id.compareTo(n.song.id) < 0) {
            String key = m.song.id + "~" + n.song.id;
            if (m.smart == n.smart) pairs.add("smart " + key);
            if (m.exact == n.exact) pairs.add("exact " + key);
          }
      observed.add(pairs.toString());
      System.out.println(seed + " " + pairs);
    }
    System.out.println("distinct pair assignments=" + observed.size());
  }
}
