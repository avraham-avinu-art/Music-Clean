package com.musicupdater.app;

import java.util.*;
import java.util.function.*;

/**
 * Scope-local, unprepared songs only. Partition by a superset of the original candidate graph. No
 * rule is reimplemented here. Large components are refined using the original predicate. Equivalent
 * input keys always land in the same bucket. Collisions may grow components but cannot hide
 * candidates. Actual decisions stay in upstream.
 */
final class Partitions {
  private final int[] parent, mark;
  private int count;
  private Posting artists, titles, exact;
  private static final int BATCH = 128;

  private static final class Posting {
    final int[] head;
    int[] row, next;
    long[] hash;
    int used;

    Posting(int n) {
      head = new int[Integer.highestOneBit(Math.max(16, n)) * 2];
      row = new int[Math.max(16, n)];
      next = new int[row.length];
      hash = new long[row.length];
    }

    void matchThenIndex(String key, int index, IntConsumer hit) {
      long h = PreparedDuplicates.keyHash(key);
      int slot = ((int) (h ^ (h >>> 32))) & (head.length - 1);
      for (int pos = head[slot]; pos != 0; pos = next[pos])
        if (hash[pos] == h && row[pos] != index) hit.accept(row[pos]);
      if (++used == row.length) {
        int length = used + used / 2;
        row = Arrays.copyOf(row, length);
        next = Arrays.copyOf(next, length);
        hash = Arrays.copyOf(hash, length);
      }
      row[used] = index;
      hash[used] = h;
      next[used] = head[slot];
      head[slot] = used;
    }
  }

  Partitions(int n) {
    parent = new int[n];
    mark = new int[n];
    artists = new Posting(n * 12);
    titles = new Posting(n * 12);
    exact = new Posting(n);
  }

  private int root(int i) {
    while (parent[i] >= 0) {
      int p = parent[i];
      if (parent[p] >= 0) parent[i] = parent[p];
      i = p;
    }
    return i;
  }

  private void join(int a, int b) {
    a = root(a);
    b = root(b);
    if (a == b) return;
    if (parent[a] > parent[b]) {
      int t = a;
      a = b;
      b = t;
    }
    parent[a] += parent[b];
    parent[b] = a;
  }

  void add(Song song) {
    add(song, null);
  }

  private void add(Song song, IntFunction<Song> previous) {
    int i = count++;
    parent[i] = -1;
    for (String k : UpdateQueue.exactKeys(song)) exact.matchThenIndex(k, i, j -> join(i, j));
    MusicIdentity.Profile p = CatalogAnalysis.profile(song);
    for (String k : CatalogDuplicateMatch.artistKeys(song, p))
      artists.matchThenIndex(k, i, j -> mark[j] = i + 1);
    for (String k : CatalogDuplicateMatch.titleKeys(song, p))
      titles.matchThenIndex(
          k,
          i,
          j -> {
            if (mark[j] != i + 1) return;
            mark[j] = 0;
            if (root(i) == root(j)) return;
            if (previous == null) {
              join(i, j);
              return;
            }
            // RecordingGroups orders by id, then source, keeping original order for ties.
            // Its compatible call always has the later member on the left.
            PageRead.checkpoint();
            Song other = previous.apply(j);
            int order = song.id.compareTo(other.id);
            if (order == 0) order = song.source.compareTo(other.source);
            var q = CatalogAnalysis.profile(other);
            boolean accepted =
                order >= 0
                    ? CatalogDuplicateMatch.compatible(song, p, other, q)
                    : CatalogDuplicateMatch.compatible(other, q, song, p);
            if (accepted) join(i, j);
          });
  }

  interface Sink {
    void accept(int index, int smart, int exact);
  }

  int largest;

  int refined, largestAfter;

  void compile(IntFunction<Song> load, Sink sink) {
    compile(load, sink, 1024);
  }

  void compile(IntFunction<Song> load, Sink sink, int limit) {
    if (count != parent.length) throw new IllegalStateException("incomplete input");
    artists = titles = exact = null;
    int[] heads = new int[count];
    for (int i = count - 1; i >= 0; i--) {
      int r = root(i);
      mark[i] = heads[r];
      heads[r] = i + 1;
    }
    List<Integer> batch = new ArrayList<>();
    for (int i = 0; i < count; i++)
      if (heads[i] != 0) {
        PageRead.checkpoint();
        largest = Math.max(largest, -parent[i]);
        if (!batch.isEmpty() && batch.size() - parent[i] > BATCH) flush(batch, load, sink, limit);
        for (int j = heads[i]; j != 0; j = mark[j - 1]) batch.add(j - 1);
      }
    if (!batch.isEmpty()) flush(batch, load, sink, limit);
  }

  private void flush(List<Integer> batch, IntFunction<Song> load, Sink sink, int limit) {
    Collections.sort(batch);
    // Only independent components may be separated. Every exact link is kept,
    // including checksums spanning unrelated names. No ready stamps or anchors
    // occur in this local path. Rejected candidate edges can never be ranked.
    if (batch.size() > limit) {
      refined++;
      Partitions small = new Partitions(batch.size());
      Map<Integer, Song> cache =
          new LinkedHashMap<Integer, Song>(128, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            protected boolean removeEldestEntry(Map.Entry<Integer, Song> e) {
              return size() > 128;
            }
          };
      IntFunction<Song> get = i -> cache.computeIfAbsent(i, j -> load.apply(batch.get(j)));
      for (int k = 0; k < batch.size(); k++) {
        PageRead.checkpoint();
        small.add(get.apply(k), get);
      }
      small.compile(
          get,
          (k, smart, exact) ->
              sink.accept(batch.get(k), 1 + batch.get(smart - 1), 1 + batch.get(exact - 1)),
          Integer.MAX_VALUE);
      largestAfter = Math.max(largestAfter, small.largestAfter);
      batch.clear();
      return;
    }
    largestAfter = Math.max(largestAfter, batch.size());
    List<Song> input = new ArrayList<>(batch.size());
    for (int i : batch) input.add(load.apply(i));
    int i = 0;
    for (var m : BuildDuplicateIndex.compile(input)) {
      sink.accept(batch.get(i++), 1 + batch.get(m.smart - 1), 1 + batch.get(m.exact - 1));
    }
    batch.clear();
  }
}
