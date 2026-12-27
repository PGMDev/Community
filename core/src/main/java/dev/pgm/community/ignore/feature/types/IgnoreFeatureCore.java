package dev.pgm.community.ignore.feature.types;

import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.translatable;

import dev.pgm.community.CommunityPermissions;
import dev.pgm.community.feature.FeatureBase;
import dev.pgm.community.ignore.IgnoreConfig;
import dev.pgm.community.ignore.IgnoredPlayer;
import dev.pgm.community.ignore.feature.IgnoreFeature;
import dev.pgm.community.ignore.store.IgnoreStore;
import dev.pgm.community.network.feature.NetworkFeature;
import dev.pgm.community.network.subs.types.IgnoreSubscriber;
import dev.pgm.community.network.updates.types.IgnoreUpdate;
import dev.pgm.community.utils.PGMUtils;
import dev.pgm.community.utils.VisibilityUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.configuration.Configuration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jspecify.annotations.Nullable;
import tc.oc.pgm.api.event.ChannelMessageEvent;
import tc.oc.pgm.api.integration.Integration;
import tc.oc.pgm.api.player.MatchPlayer;
import tc.oc.pgm.channels.AdminChannel;
import tc.oc.pgm.channels.PrivateMessageChannel;

public class IgnoreFeatureCore extends FeatureBase implements IgnoreFeature {

  private static final Component IGNORED_MESSAGE =
      text("[Message ignored]", NamedTextColor.GRAY, TextDecoration.ITALIC);

  private final IgnoreStore store;
  private final NetworkFeature network;

  public IgnoreFeatureCore(
      Configuration config, Logger logger, IgnoreStore store, NetworkFeature network) {
    super(new IgnoreConfig(config), logger, "Ignore (PGM)");
    this.store = store;
    this.network = network;

    if (getConfig().isEnabled() && PGMUtils.isPGMEnabled()) {
      enable();
      network.registerSubscriber(new IgnoreSubscriber(this, network.getNetworkId(), logger));
    }
  }

  public IgnoreConfig getIgnoreConfig() {
    return (IgnoreConfig) getConfig();
  }

  @Override
  public int getMaxEntries() {
    return getIgnoreConfig().getMaxEntries();
  }

  @Override
  public CompletableFuture<List<IgnoredPlayer>> getIgnored(UUID playerId) {
    return store.queryList(playerId);
  }

  @Override
  public CompletableFuture<IgnoreResult> ignore(
      UUID playerId, UUID targetId, @Nullable String nick) {
    return getIgnored(playerId).thenComposeAsync(ignored -> {
      if (ignored.stream().anyMatch(ignore -> ignore.matches(targetId, nick))) {
        return CompletableFuture.completedFuture(IgnoreResult.ALREADY_IGNORED);
      }

      if (ignored.size() >= getMaxEntries()) {
        return CompletableFuture.completedFuture(IgnoreResult.LIMIT_REACHED);
      }

      return store.save(new IgnoredPlayer(playerId, targetId, nick)).thenApply(saved -> {
        broadcastInvalidation(playerId);
        return IgnoreResult.IGNORED;
      });
    });
  }

  @Override
  public CompletableFuture<Void> unignore(IgnoredPlayer ignore) {
    return store.delete(ignore).thenAccept(deleted -> broadcastInvalidation(ignore.playerId()));
  }

  @Override
  public boolean isIgnoring(Player viewer, Player sender) {
    if (viewer.equals(sender)) return false;

    List<IgnoredPlayer> ignored = store.getCached(viewer.getUniqueId());
    if (ignored.isEmpty()) return false;

    String nick = Integration.getNick(sender);
    for (IgnoredPlayer ignore : ignored) {
      if (!ignore.targetId().equals(sender.getUniqueId())) continue;

      // An ignored nick only applies while in use, and an ignored name only while it's visible,
      // so ignores never reveal who is behind a nick
      boolean applies = ignore.nick() != null
          ? ignore.nick().equalsIgnoreCase(nick)
          : VisibilityUtils.shouldRevealDisguise(viewer, sender);
      if (applies) return true;
    }
    return false;
  }

  private boolean canBypass(Player sender) {
    // Nicked players can't bypass, as it would reveal they are staff
    return sender.hasPermission(CommunityPermissions.IGNORE_BYPASS)
        && Integration.getNick(sender) == null;
  }

  @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void onPrivateMessage(ChannelMessageEvent<?> event) {
    if (!isEnabled()) return;
    if (!(event.getChannel() instanceof PrivateMessageChannel)
        || !(event.getTarget() instanceof MatchPlayer target)) return;

    MatchPlayer sender = event.getSender();
    if (sender == null) return;

    if (isIgnoring(sender.getBukkit(), target.getBukkit()) && !canBypass(target.getBukkit())) {
      event.setCancelled(text("You have ignored ").append(target.getName()));
    } else if (isIgnoring(target.getBukkit(), sender.getBukkit())
        && !canBypass(sender.getBukkit())) {
      event.setCancelled(translatable("command.message.blocked", target.getName()));
    }
  }

  @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onChat(ChannelMessageEvent<?> event) {
    if (!isEnabled()) return;
    if (event.getChannel() instanceof PrivateMessageChannel
        || event.getChannel() instanceof AdminChannel) return;

    MatchPlayer sender = event.getSender();
    if (sender == null || canBypass(sender.getBukkit())) return;

    List<MatchPlayer> ignoring = event.getViewers().stream()
        .filter(viewer -> isIgnoring(viewer.getBukkit(), sender.getBukkit()))
        .toList();
    if (ignoring.isEmpty()) return;

    List<MatchPlayer> viewers = new ArrayList<>(event.getViewers());
    viewers.removeAll(ignoring);
    event.setViewers(viewers);

    Component message =
        formatMessage(event, IGNORED_MESSAGE.hoverEvent(HoverEvent.showText(event.getComponent())));
    ignoring.forEach(viewer -> viewer.sendMessage(message));
  }

  private static <T> Component formatMessage(ChannelMessageEvent<T> event, Component message) {
    return event.getChannel().formatMessage(event.getTarget(), event.getSender(), message);
  }

  @EventHandler
  public void onPreLogin(AsyncPlayerPreLoginEvent event) {
    getIgnored(event.getUniqueId());
  }

  @EventHandler
  public void onJoin(PlayerJoinEvent event) {
    getIgnored(event.getPlayer().getUniqueId());
  }

  @EventHandler
  public void onQuit(PlayerQuitEvent event) {
    store.invalidate(event.getPlayer().getUniqueId());
  }

  private void broadcastInvalidation(UUID playerId) {
    network.sendUpdate(new IgnoreUpdate(playerId));
  }

  @Override
  public void receiveNetworkInvalidation(UUID playerId) {
    store.invalidate(playerId);
    if (Bukkit.getPlayer(playerId) != null) getIgnored(playerId);
  }
}
