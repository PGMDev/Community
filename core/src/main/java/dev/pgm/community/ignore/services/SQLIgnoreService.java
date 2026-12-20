package dev.pgm.community.ignore.services;

import dev.pgm.community.database.DatabaseExecutor;
import dev.pgm.community.feature.SQLFeatureBase;
import dev.pgm.community.ignore.IgnoredPlayer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class SQLIgnoreService extends SQLFeatureBase<IgnoredPlayer, String> implements IgnoreQuery {

  private final Map<UUID, List<IgnoredPlayer>> cache = new ConcurrentHashMap<>();

  public SQLIgnoreService() {
    super(TABLE_NAME, TABLE_FIELDS);
    getTableReady()
        .thenRun(
            () -> DatabaseExecutor.createIndexAsync(TABLE_NAME, "idx_ignore_player", "player"));
  }

  @Override
  public void save(IgnoredPlayer ignore) {
    saveAsync(ignore);
  }

  public CompletableFuture<Integer> saveAsync(IgnoredPlayer ignore) {
    List<IgnoredPlayer> cached = cache.get(ignore.playerId());
    if (cached != null) cached.add(ignore);

    return DatabaseExecutor.executeUpdateAsync(
        INSERT_IGNORE_QUERY,
        ignore.id().toString(),
        ignore.playerId().toString(),
        ignore.targetId().toString(),
        ignore.nick(),
        ignore.date().toEpochMilli());
  }

  public CompletableFuture<Integer> delete(IgnoredPlayer ignore) {
    List<IgnoredPlayer> cached = cache.get(ignore.playerId());
    if (cached != null) cached.remove(ignore);

    return DatabaseExecutor.executeUpdateAsync(DELETE_IGNORE_QUERY, ignore.id().toString());
  }

  @Override
  public CompletableFuture<List<IgnoredPlayer>> queryList(String target) {
    UUID playerId = UUID.fromString(target);
    List<IgnoredPlayer> cached = cache.get(playerId);
    if (cached != null) return CompletableFuture.completedFuture(List.copyOf(cached));

    return DatabaseExecutor.queryAsync(
            SELECT_IGNORES_QUERY,
            row -> new IgnoredPlayer(
                UUID.fromString(row.getString("id")),
                UUID.fromString(row.getString("player")),
                UUID.fromString(row.getString("target")),
                row.getString("nick"),
                Instant.ofEpochMilli(row.getLong("ignoreDate"))),
            target)
        .thenApply(results -> {
          List<IgnoredPlayer> loaded = new CopyOnWriteArrayList<>(results);
          cache.put(playerId, loaded);
          return List.copyOf(loaded);
        });
  }

  @Override
  public CompletableFuture<IgnoredPlayer> query(String target) {
    return null; // Use queryList
  }

  /** Ignored players of an online player, empty if not loaded */
  public List<IgnoredPlayer> getCached(UUID playerId) {
    return cache.getOrDefault(playerId, List.of());
  }

  public void invalidate(UUID playerId) {
    cache.remove(playerId);
  }
}
