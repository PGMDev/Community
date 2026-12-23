package dev.pgm.community.friends.feature;

import dev.pgm.community.Community;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import tc.oc.pgm.api.event.NameDecorationChangeEvent;
import tc.oc.pgm.api.integration.FriendIntegration;
import tc.oc.pgm.api.integration.Integration;

public class PGMFriendIntegration implements FriendIntegration {

  private final Map<UUID, Set<UUID>> friends;

  public PGMFriendIntegration() {
    this.friends = new HashMap<>();
    enable();
  }

  public void enable() {
    Integration.setFriendIntegration(this);
  }

  public void setFriends(UUID playerId, Set<UUID> friends) {
    this.friends.put(playerId, friends);
  }

  @Override
  public boolean isFriend(Player a, Player b) {
    return isFriend(a.getUniqueId(), b.getUniqueId());
  }

  public boolean isFriend(UUID playerId, UUID friendId) {
    return friends.getOrDefault(playerId, new HashSet<>()).contains(friendId);
  }

  public void callUpdateEvents(UUID playerId, Set<UUID> friendIds) {
    callUpdateEvent(playerId);
    friendIds.forEach(this::callUpdateEvent);
  }

  private void callUpdateEvent(UUID playerId) {
    Player online = Bukkit.getPlayer(playerId);
    if (online != null) {
      Community.get()
          .getServer()
          .getPluginManager()
          .callEvent(new NameDecorationChangeEvent(playerId));
    }
  }
}
