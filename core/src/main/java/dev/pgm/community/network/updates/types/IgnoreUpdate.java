package dev.pgm.community.network.updates.types;

import dev.pgm.community.network.Channels;
import dev.pgm.community.network.updates.NetworkUpdate;
import java.util.UUID;

/** IgnoreUpdate - Sent when a player's ignored players change */
public class IgnoreUpdate implements NetworkUpdate {

  private final UUID playerId;

  public IgnoreUpdate(UUID playerId) {
    this.playerId = playerId;
  }

  @Override
  public String getChannel() {
    return Channels.IGNORE_UPDATE;
  }

  @Override
  public String getData() {
    return playerId.toString();
  }
}
