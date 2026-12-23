package dev.pgm.community.squads;

import com.google.common.collect.Iterables;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.SequencedMap;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.NonNull;
import tc.oc.pgm.api.PGM;
import tc.oc.pgm.api.player.MatchPlayer;
import tc.oc.pgm.util.Audience;

public class Squad implements Audience {
  private UUID leader;
  private final Audience audience;
  private final SequencedMap<UUID, Boolean> players;
  private final Set<UUID> invites;

  public Squad(UUID leader) {
    this.leader = leader;
    this.players = new LinkedHashMap<>();
    this.invites = new HashSet<>();
    this.players.put(leader, true);
    this.audience =
        Audience.get((Iterable<MatchPlayer>) () -> this.getMatchPlayers().iterator());
  }

  public UUID getLeader() {
    return leader;
  }

  public Set<UUID> getPlayers() {
    // This is READ-ONLY. To modify members use the appropriate methods
    return Collections.unmodifiableSet(players.keySet());
  }

  @Override
  public net.kyori.adventure.audience.@NonNull Audience audience() {
    return audience;
  }

  public Stream<MatchPlayer> getMatchPlayers() {
    var mm = PGM.get().getMatchManager();
    return players.keySet().stream().map(mm::getPlayer).filter(Objects::nonNull);
  }

  public boolean autojoin(UUID player) {
    return players.getOrDefault(player, false);
  }

  public boolean toggleAutojoin(UUID player) {
    return Boolean.TRUE.equals(players.computeIfPresent(player, (_, v) -> !v));
  }

  public Set<UUID> getInvites() {
    return Collections.unmodifiableSet(invites);
  }

  public Iterable<UUID> getAllPlayers() {
    // This is READ-ONLY. To modify members use the appropriate methods
    return Iterables.concat(getPlayers(), getInvites());
  }

  public boolean removePlayer(UUID player) {
    boolean result = players.remove(player);
    if (result && Objects.equals(leader, player) && !players.isEmpty()) {
      leader = players.sequencedKeySet().getFirst();
    }
    return result;
  }

  public boolean addPlayer(UUID player) {
    if (leader == null) leader = player;
    return players.put(player, true) == null;
  }

  public boolean containsPlayer(UUID player) {
    return players.containsKey(player);
  }

  public boolean containsInvite(UUID player) {
    return invites.contains(player);
  }

  public boolean addInvite(UUID player) {
    return !players.containsKey(player) && invites.add(player);
  }

  public boolean acceptInvite(UUID player) {
    return invites.remove(player) && addPlayer(player);
  }

  public boolean expireInvite(UUID player) {
    return invites.remove(player);
  }

  public int size() {
    return players.size();
  }

  public int totalSize() {
    return players.size() + invites.size();
  }

  public boolean isEmpty() {
    return players.isEmpty();
  }

  @Override
  public String toString() {
    return "Squad{" + "leader=" + leader + ", players=" + players + '}';
  }
}
