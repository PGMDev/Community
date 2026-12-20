package dev.pgm.community.ignore.store;

import dev.pgm.community.ignore.IgnoredPlayer;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface IgnoreStore {

  CompletableFuture<Integer> save(IgnoredPlayer ignore);

  CompletableFuture<Integer> delete(IgnoredPlayer ignore);

  CompletableFuture<List<IgnoredPlayer>> queryList(UUID playerId);

  List<IgnoredPlayer> getCached(UUID playerId);

  void invalidate(UUID playerId);
}
