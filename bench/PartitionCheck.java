package com.musicupdater.app;

import java.util.*;

public class PartitionCheck {
  public static void main(String[] args) {
    for (int seed = 0; seed < 6; seed++) {
      List<Song> songs = new ArrayList<>();
      String[] titles = {
        "אור חדש",
        "אור חדש 2024",
        "חדש אור",
        "אור חדש 2025",
        "אור חדש לייב",
        "שיר אחר",
        "A new light",
        ""
      };
      String[] artists = {"אהרן רזאל", "אהרון רזאל", "אהרן רזאל ואברהם פריד", "Aharon Razel", ""};
      Random rand = new Random(seed);
      for (int i = 0; i < 305; i++) {
        Song s = new Song();
        s.source = "local";
        s.id = "local:" + i;
        s.fileName = "Music" + i + ".mp3";
        s.title =
            i % 4 == 0
                ? titles[rand.nextInt(titles.length)]
                : "test " + i + " " + UUID.nameUUIDFromBytes(s.id.getBytes());
        s.artist = i % 4 == 0 ? artists[rand.nextInt(artists.length)] : "person " + i;
        s.durationMs = i % 3 == 0 ? 0 : 60000 + rand.nextInt(180000);
        if (i % 7 == 0) s.md5 = "verified" + (i % 21);
        if (i % 17 == 0) s.driveId = "shared" + (i % 51);
        s.size = 100000 + rand.nextInt(100000);
        songs.add(s);
      }
      Collections.shuffle(songs, rand);
      var original = BuildDuplicateIndex.compile(songs);
      Partitions plan = new Partitions(songs.size());
      songs.forEach(plan::add);
      BitSet visited = new BitSet();
      plan.compile(
          songs::get,
          (i, smart, exact) -> {
            var m = original.get(i);
            if (visited.get(i) || m.smart != smart || m.exact != exact)
              throw new AssertionError("changed at " + i);
            visited.set(i);
          },
          256);
      if (plan.refined == 0) throw new AssertionError("refinement path not covered");
      if (visited.cardinality() != songs.size()) throw new AssertionError("missing members");
      System.out.println(
          "ordered exact + smart parity seed="
              + seed
              + " rows="
              + songs.size()
              + " largest="
              + plan.largest);
    }
  }
}
