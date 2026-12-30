package dev.pgm.community.ignore;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record IgnoredPlayer(
    UUID id, UUID playerId, UUID targetId, @Nullable String nick, Instant date) {

  public IgnoredPlayer(UUID playerId, UUID targetId, @Nullable String nick) {
    this(UUID.randomUUID(), playerId, targetId, nick, Instant.now());
  }

  public boolean matches(UUID targetId, @Nullable String nick) {
    return this.targetId.equals(targetId)
        && (nick == null ? this.nick == null : nick.equalsIgnoreCase(this.nick));
  }
}
