package dev.pgm.community.ignore.feature;

import dev.pgm.community.feature.Feature;
import dev.pgm.community.ignore.IgnoredPlayer;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

public interface IgnoreFeature extends Feature {

  CompletableFuture<List<IgnoredPlayer>> getIgnored(UUID playerId);

  CompletableFuture<IgnoreResult> ignore(UUID playerId, UUID targetId, @Nullable String nick);

  CompletableFuture<Void> unignore(IgnoredPlayer ignore);

  boolean isIgnoring(Player viewer, Player sender);

  int getMaxEntries();

  void receiveNetworkInvalidation(UUID playerId);

  enum IgnoreResult {
    IGNORED,
    ALREADY_IGNORED,
    LIMIT_REACHED
  }
}
