package dev.pgm.community.ignore.store;

import dev.pgm.community.ignore.IgnoredPlayer;
import dev.pgm.community.ignore.services.SQLIgnoreService;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class SQLIgnoreStore implements IgnoreStore {

  private final SQLIgnoreService service;

  public SQLIgnoreStore() {
    this.service = new SQLIgnoreService();
  }

  @Override
  public CompletableFuture<Integer> save(IgnoredPlayer ignore) {
    return service.saveAsync(ignore);
  }

  @Override
  public CompletableFuture<Integer> delete(IgnoredPlayer ignore) {
    return service.delete(ignore);
  }

  @Override
  public CompletableFuture<List<IgnoredPlayer>> queryList(UUID playerId) {
    return service.queryList(playerId.toString());
  }

  @Override
  public List<IgnoredPlayer> getCached(UUID playerId) {
    return service.getCached(playerId);
  }

  @Override
  public void invalidate(UUID playerId) {
    service.invalidate(playerId);
  }
}
