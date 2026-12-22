package com.musicupdater.app;

import java.util.*;

public class Measure {
  public static void main(String[] args) {
    for (String arg : args) {
      int n = Integer.parseInt(arg);
      List<Song> input = new ArrayList<>();
      Random rand = new Random(19);
      for (int i = 0; i < n; i++) {
        Song s = new Song();
        s.source = "local";
        s.id = "test:" + i;
        StringBuilder title = new StringBuilder(), artist = new StringBuilder();
        for (int k = 0; k < 15; k++) {
          title.append((char) ('א' + rand.nextInt(22)));
          artist.append((char) ('א' + rand.nextInt(22)));
          if (k == 6) {
            title.append(' ');
            artist.append(' ');
          }
        }
        s.title = title.toString();
        s.artist = artist.toString();
        s.durationMs = 30000 + rand.nextInt(300000);
        if (i % 10 == 9) {
          Song prev = input.get(i - 1);
          s.title = prev.title;
          s.artist = prev.artist;
          s.durationMs = prev.durationMs;
        }
        input.add(s);
      }
      long t = System.nanoTime();
      var result = BuildDuplicateIndex.compile(input);
      long elapsed = (System.nanoTime() - t) / 1000000;
      Set<Integer> groups = new HashSet<>();
      for (var m : result) groups.add(m.smart);
      Runtime rt = Runtime.getRuntime();
      System.out.printf(
          "rows=%d smart=%d elapsed_ms=%d heap_at_end_MiB=%d%n",
          n, groups.size(), elapsed, (rt.totalMemory() - rt.freeMemory()) / 1048576);
    }
  }
}
