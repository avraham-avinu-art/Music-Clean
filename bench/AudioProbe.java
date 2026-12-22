package com.musicupdater.app;

import java.io.File;

public class AudioProbe {
  public static void main(String[] args) throws Exception {
    for (String name : args) {
      try {
        var h = AudioHasher.hash(new File(name), () -> false);
        System.out.println(
            new File(name).getName() + " " + h.size + " " + h.fullSha256 + " " + h.audioSha256);
      } catch (Exception e) {
        System.out.println(new File(name).getName() + " rejected " + e.getClass().getName());
      }
    }
  }
}
