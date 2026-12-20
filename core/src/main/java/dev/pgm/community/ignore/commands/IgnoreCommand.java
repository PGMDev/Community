package dev.pgm.community.ignore.commands;

import static net.kyori.adventure.text.Component.space;
import static net.kyori.adventure.text.Component.text;

import dev.pgm.community.Community;
import dev.pgm.community.CommunityCommand;
import dev.pgm.community.CommunityPermissions;
import dev.pgm.community.commands.player.TargetPlayer;
import dev.pgm.community.ignore.IgnoredPlayer;
import dev.pgm.community.ignore.feature.IgnoreFeature;
import dev.pgm.community.ignore.feature.IgnoreFeature.IgnoreResult;
import dev.pgm.community.nick.feature.NickFeature;
import dev.pgm.community.users.feature.UsersFeature;
import dev.pgm.community.utils.CommandAudience;
import dev.pgm.community.utils.PaginatedComponentResults;
import dev.pgm.community.utils.VisibilityUtils;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Argument;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Command;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.CommandDescription;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Default;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Permission;
import tc.oc.pgm.util.Players;
import tc.oc.pgm.util.named.NameStyle;
import tc.oc.pgm.util.player.PlayerComponent;
import tc.oc.pgm.util.text.TextFormatter;

public class IgnoreCommand extends CommunityCommand {

  private final IgnoreFeature ignores;
  private final UsersFeature users;
  private final NickFeature nicks;

  public IgnoreCommand() {
    this.ignores = Community.get().getFeatures().getIgnores();
    this.users = Community.get().getFeatures().getUsers();
    this.nicks = Community.get().getFeatures().getNick();
  }

  @Command("ignore list [page]")
  @CommandDescription("View a list of players you are ignoring")
  @Permission(CommunityPermissions.IGNORE)
  public void list(
      CommandAudience sender, Player player, @Argument("page") @Default("1") int page) {
    if (isDisabled(sender)) return;
    ignores
        .getIgnored(player.getUniqueId())
        .thenAcceptAsync(ignored -> sendIgnoreList(sender, ignored, page));
  }

  @Command("ignore <player>")
  @CommandDescription("Hide chat and private messages from a player")
  @Permission(CommunityPermissions.IGNORE)
  public void ignore(
      CommandAudience sender, Player player, @Argument("player") TargetPlayer target) {
    if (isDisabled(sender)) return;
    String identifier = target.getIdentifier();

    // Players who can't see through a nick ignore the nick itself
    Player nicked = Players.getPlayer(sender.getSender(), identifier);
    if (nicked != null
        && !VisibilityUtils.shouldRevealDisguise(sender.getSender(), nicked)
        && Players.getVisibleName(sender.getSender(), nicked).equalsIgnoreCase(identifier)) {
      Component name = PlayerComponent.player(nicked, NameStyle.FANCY);
      ignores
          .ignore(
              player.getUniqueId(), nicked.getUniqueId(), nicks.getOnlineNick(nicked.getUniqueId()))
          .thenAcceptAsync(result -> sendResult(sender, result, name));
      return;
    }

    getTarget(identifier, users).thenAcceptAsync(storedId -> {
      if (storedId.isEmpty()) {
        sender.sendWarning(formatNotFoundComponent(identifier));
        return;
      }

      if (storedId.get().equals(player.getUniqueId())) {
        sender.sendWarning(text("You may not ignore yourself"));
        return;
      }

      // Only checked while online and undisguised, to not reveal disguised players
      Player online = Bukkit.getPlayer(storedId.get());
      if (online != null
          && !VisibilityUtils.isDisguised(online)
          && online.hasPermission(CommunityPermissions.IGNORE_BYPASS)) {
        sender.sendWarning(text("You can't ignore staff members"));
        return;
      }

      ignores
          .ignore(player.getUniqueId(), storedId.get(), null)
          .thenAcceptAsync(result -> users
              .renderUsername(storedId, NameStyle.FANCY)
              .thenAcceptAsync(name -> sendResult(sender, result, name)));
    });
  }

  @Command("unignore <player>")
  @CommandDescription("Stop ignoring a player")
  @Permission(CommunityPermissions.IGNORE)
  public void unignore(
      CommandAudience sender, Player player, @Argument("player") TargetPlayer target) {
    if (isDisabled(sender)) return;
    String identifier = target.getIdentifier();
    if (identifier == null) return;

    ignores.getIgnored(player.getUniqueId()).thenAcceptAsync(ignored -> {
      for (IgnoredPlayer ignore : ignored) {
        String nick = ignore.nick();
        if (nick != null && nick.equalsIgnoreCase(identifier)) {
          ignores
              .unignore(ignore)
              .thenRun(() -> sendUnignored(sender, text(nick, NamedTextColor.DARK_AQUA)));
          return;
        }
      }

      Optional<UUID> storedId = getTarget(identifier, users).join();
      Optional<IgnoredPlayer> byId = storedId.flatMap(
          id -> ignored.stream().filter(ignore -> ignore.matches(id, null)).findFirst());
      if (byId.isEmpty()) {
        sender.sendWarning(
            text("You are not ignoring ").append(text(identifier, NamedTextColor.DARK_AQUA)));
        return;
      }

      ignores
          .unignore(byId.get())
          .thenCompose(ignore -> users.renderUsername(storedId, NameStyle.FANCY))
          .thenAccept(name -> sendUnignored(sender, name));
    });
  }

  private boolean isDisabled(CommandAudience sender) {
    if (ignores.isEnabled()) return false;
    sender.sendWarning(text("Ignoring players is currently unavailable"));
    return true;
  }

  private void sendResult(CommandAudience sender, IgnoreResult result, Component name) {
    switch (result) {
      case IGNORED ->
        sender.sendMessage(text("You are now ignoring ", NamedTextColor.GRAY).append(name));
      case ALREADY_IGNORED ->
        sender.sendWarning(text("You are already ignoring ").append(name));
      case LIMIT_REACHED ->
        sender.sendWarning(
            text("You can't ignore more than " + ignores.getMaxEntries() + " players"));
    }
  }

  private void sendUnignored(CommandAudience sender, Component name) {
    sender.sendMessage(text("You are no longer ignoring ", NamedTextColor.GRAY).append(name));
  }

  private void sendIgnoreList(CommandAudience sender, List<IgnoredPlayer> ignored, int page) {
    int perPage = 8;
    int pages = (ignored.size() + perPage - 1) / perPage;

    Component paginated = TextFormatter.paginate(
        text("Ignored Players"), page, pages, NamedTextColor.DARK_AQUA, NamedTextColor.AQUA, true);
    Component formattedTitle = TextFormatter.horizontalLineHeading(
        sender.getSender(), paginated, NamedTextColor.DARK_PURPLE, 250);

    new PaginatedComponentResults<IgnoredPlayer>(formattedTitle, perPage) {
      @Override
      public Component format(IgnoredPlayer data, int index) {
        Component name = data.nick() != null
            ? text(data.nick(), NamedTextColor.DARK_AQUA)
            : users.renderUsername(data.targetId(), NameStyle.FANCY).join();
        String target = data.nick() != null ? data.nick() : data.targetId().toString();

        Component unignoreButton = text()
            .append(text("["))
            .append(text("✕", NamedTextColor.RED))
            .append(text("]"))
            .hoverEvent(HoverEvent.showText(text("Click to unignore", NamedTextColor.RED)))
            .clickEvent(ClickEvent.runCommand("/unignore " + target))
            .build();

        return text()
            .append(text((index + 1) + ". "))
            .append(name)
            .append(space())
            .append(unignoreButton)
            .color(NamedTextColor.GRAY)
            .build();
      }

      @Override
      public Component formatEmpty() {
        return text("You are not ignoring anyone", NamedTextColor.RED);
      }
    }.display(sender.getAudience(), ignored, page);
  }
}
