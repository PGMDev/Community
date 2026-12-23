package dev.pgm.community.users.commands;

import static net.kyori.adventure.text.Component.empty;
import static net.kyori.adventure.text.Component.newline;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.translatable;
import static net.kyori.adventure.text.JoinConfiguration.separator;
import static tc.oc.pgm.util.player.PlayerComponent.player;
import static tc.oc.pgm.util.text.TemporalComponent.duration;
import static tc.oc.pgm.util.text.TemporalComponent.relativePastApproximate;

import com.google.common.collect.Lists;
import dev.pgm.community.Community;
import dev.pgm.community.CommunityCommand;
import dev.pgm.community.CommunityPermissions;
import dev.pgm.community.alts.AltRiskLevel;
import dev.pgm.community.alts.AltRiskLinkedAccount;
import dev.pgm.community.alts.AltRiskSignal;
import dev.pgm.community.alts.AltRiskSummary;
import dev.pgm.community.alts.feature.AltRiskFeature;
import dev.pgm.community.commands.player.TargetPlayer;
import dev.pgm.community.friends.feature.FriendshipFeature;
import dev.pgm.community.moderation.feature.ModerationFeature;
import dev.pgm.community.moderation.punishments.Punishment;
import dev.pgm.community.sessions.Session;
import dev.pgm.community.users.UserProfile;
import dev.pgm.community.users.feature.UsersFeature;
import dev.pgm.community.utils.BroadcastUtils;
import dev.pgm.community.utils.CommandAudience;
import dev.pgm.community.utils.MessageUtils;
import dev.pgm.community.utils.PaginatedComponentResults;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Argument;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Command;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.CommandDescription;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Default;
import tc.oc.pgm.lib.org.incendo.cloud.annotations.Permission;
import tc.oc.pgm.util.named.NameStyle;
import tc.oc.pgm.util.text.TemporalComponent;
import tc.oc.pgm.util.text.TextFormatter;

public class UserInfoCommands extends CommunityCommand {

  private static final int MAX_ALTS_PER_MESSAGE = 12;

  private final UsersFeature users;
  private final ModerationFeature moderation;
  private final FriendshipFeature friends;
  private final AltRiskFeature altRisk;

  public UserInfoCommands() {
    this.users = Community.get().getFeatures().getUsers();
    this.moderation = Community.get().getFeatures().getModeration();
    this.friends = Community.get().getFeatures().getFriendships();
    this.altRisk = Community.get().getFeatures().getAltRisk();
  }

  @Command("seen|lastseen|find <target>")
  @CommandDescription("View when a player was last online")
  @Permission(CommunityPermissions.FIND)
  public void seenPlayer(CommandAudience audience, @Argument("target") TargetPlayer target) {
    boolean staff = audience.hasPermission(CommunityPermissions.STAFF);
    boolean findAnyone = audience.hasPermission(CommunityPermissions.FIND_ANYONE);

    users.findUserWithSession(target.getIdentifier(), !staff, (profile, session) -> {
      if (profile == null || session == null) {
        audience.sendWarning(
            findAnyone
                ? MessageUtils.formatUnseen(target.getIdentifier())
                : MessageUtils.formatNotFriend(target.getIdentifier()));
        return;
      }

      if (audience.isPlayer()
          && !friends.isFriend(audience.getPlayer().getUniqueId(), profile.getId())
          && !findAnyone) {
        audience.sendWarning(text("You are not friends with ")
            .append(text(profile.getUsername(), NamedTextColor.DARK_AQUA)));
        return;
      }

      boolean online = !session.hasEnded();
      boolean disguised = session.isDisguised();
      boolean visible = online && (!disguised || staff);

      Component lastSeenMsg = text()
          .append(player(profile.getId(), NameStyle.FANCY))
          .append(text(visible ? " has been online for " : " was last seen ")) // TODO: translate
          .append((visible
                  ? duration(Duration.between(session.getLatestUpdateDate(), Instant.now()))
                  : TemporalComponent.relativePastApproximate(session.getLatestUpdateDate()))
              .color(online ? NamedTextColor.GREEN : NamedTextColor.DARK_GREEN))
          .append(text(session.isOnThisServer() ? "" : " on "))
          .append(text(session.isOnThisServer() ? "" : session.getServerName())
              .color(online ? NamedTextColor.GREEN : NamedTextColor.DARK_GREEN))
          .color(NamedTextColor.GRAY)
          .build();
      audience.sendMessage(lastSeenMsg);
    });
  }

  @Command("alts|alternateaccounts [target]")
  @CommandDescription("View a list of alternate accounts of a player")
  @Permission(CommunityPermissions.LOOKUP_OTHERS)
  public void viewAlts(CommandAudience audience, @Argument("target") TargetPlayer target) {
    if (target == null) {
      showOnlineAlts(audience, 1);
      showBannedAlts(audience, 1);
      return;
    }

    users.getStoredProfile(target.getIdentifier()).thenAcceptAsync(profile -> {
      if (profile == null) {
        audience.sendWarning(MessageUtils.formatUnseen(target.getIdentifier()));
        return;
      }

      Set<UUID> alts = users.getAlternateAccounts(profile.getId()).join();

      Component targetPlayer =
          users.renderUsername(profile.getId(), NameStyle.COLOR).join();
      if (alts.isEmpty()) {
        audience.sendWarning(
            translatable("moderation.alts.noAlts", NamedTextColor.GRAY, targetPlayer));
        return;
      }

      List<Component> altNames = alts.stream()
          .map(altId -> {
            Component name = users.renderUsername(altId, NameStyle.COLOR).join();

            return text()
                .append(name)
                .clickEvent(ClickEvent.runCommand("/l " + altId.toString()))
                .hoverEvent(HoverEvent.showText(
                    text("Click to view punishment history of ", NamedTextColor.GRAY)
                        .append(name)))
                .build();
          })
          .collect(Collectors.toList());

      List<Component> altsWithBans = alts.stream()
          .filter(altId -> moderation.isBanned(altId.toString()).join())
          .map(altId -> {
            Component name = users.renderUsername(altId, NameStyle.FANCY).join();

            return text()
                .append(name)
                .clickEvent(ClickEvent.runCommand("/l " + altId))
                .hoverEvent(HoverEvent.showText(
                    text("Click to view punishment history of ", NamedTextColor.GRAY)
                        .append(name)))
                .build();
          })
          .collect(Collectors.toList());

      sendTargetAltList(audience, targetPlayer, altNames, alts.size());
      if (!altsWithBans.isEmpty()) {
        sendTargetBannedAltList(audience, altsWithBans);
      }
    });
  }

  private void sendTargetAltList(
      CommandAudience audience, Component targetPlayer, List<Component> altNames, int totalAlts) {
    List<List<Component>> chunks = Lists.partition(altNames, MAX_ALTS_PER_MESSAGE);

    Component numberOfAlts = text(totalAlts, NamedTextColor.YELLOW, TextDecoration.BOLD);
    audience.sendMessage(text()
        .append(targetPlayer)
        .append(text(" has "))
        .append(numberOfAlts)
        .append(text(" known alternate account"))
        .append(text(totalAlts != 1 ? "s" : ""))
        .append(text(":"))
        .color(NamedTextColor.GRAY)
        .build());

    for (List<Component> chunk : chunks) {
      audience.sendMessage(text()
          .append(TextFormatter.list(chunk, NamedTextColor.GRAY))
          .color(NamedTextColor.GRAY)
          .build());
    }
  }

  private void sendTargetBannedAltList(CommandAudience audience, List<Component> altsWithBans) {
    List<List<Component>> chunks = Lists.partition(altsWithBans, MAX_ALTS_PER_MESSAGE);

    Component numberOfBannedAlts =
        text(altsWithBans.size(), NamedTextColor.YELLOW, TextDecoration.BOLD);
    audience.sendMessage(text()
        .append(numberOfBannedAlts)
        .append(text(" of these accounts are currently banned:"))
        .color(NamedTextColor.GRAY)
        .build());

    for (List<Component> chunk : chunks) {
      audience.sendMessage(text()
          .append(TextFormatter.list(chunk, NamedTextColor.GRAY))
          .color(NamedTextColor.GRAY)
          .build());
    }
  }

  @Command("altscore|altrisk <target> [allSignals] [allAccounts]")
  @CommandDescription("Analyze alt-evasion risk for a player")
  @Permission(CommunityPermissions.LOOKUP_OTHERS)
  public void viewAltScore(
      CommandAudience audience,
      @Argument("target") TargetPlayer target,
      @Argument("allSignals") @Default("false") boolean allSignals,
      @Argument("allAccounts") @Default("false") boolean allAccounts) {
    if (!altRisk.isEnabled()) {
      audience.sendWarning(text("Alt risk analysis is not enabled", NamedTextColor.RED));
      return;
    }

    users.getStoredProfile(target.getIdentifier()).thenAcceptAsync(profile -> {
      if (profile == null) {
        audience.sendWarning(MessageUtils.formatUnseen(target.getIdentifier()));
        return;
      }

      altRisk.analyze(profile.getId()).thenAcceptAsync(summary -> {
        Component header = text("Alt Risk", NamedTextColor.RED)
            .append(text(" - ", NamedTextColor.GRAY))
            .append(player(profile.getId(), NameStyle.FANCY))
            .append(text(" (", NamedTextColor.GRAY))
            .append(text(summary.score(), summary.effectiveColor()))
            .append(text(")", NamedTextColor.GRAY));

        audience.sendMessage(TextFormatter.horizontalLineHeading(
            audience.getSender(), header, NamedTextColor.DARK_GRAY));
        audience.sendMessage(formatInfoField(
            "Risk Level",
            text(summary.level().name(), summary.effectiveColor())
                .hoverEvent(HoverEvent.showText(
                    text(riskLevelDescription(summary), NamedTextColor.GRAY)))));
        audience.sendMessage(formatInfoField("Assessment", formatAssessment(summary)));
        audience.sendMessage(
            formatInfoField("Signals", text(summary.signals().size(), NamedTextColor.YELLOW)));
        audience.sendMessage(formatInfoField(
            "Linked Accounts", text(summary.linkedAccounts().size(), NamedTextColor.YELLOW)));

        int signalLimit = 3;
        audience.sendMessage(formatInfoField(allSignals ? "All Signals" : "Top Signals", empty()));
        sendListItems(
            audience,
            summary.signals().stream()
                .limit(allSignals ? Long.MAX_VALUE : signalLimit)
                .map(this::formatSignal)
                .collect(Collectors.toList()));
        if (!allSignals && summary.signals().size() > signalLimit) {
          audience.sendMessage(text()
              .append(text("     "))
              .append(text("[", NamedTextColor.GRAY))
              .append(
                  text("View all " + summary.signals().size() + " signals", NamedTextColor.YELLOW))
              .append(text("]", NamedTextColor.GRAY))
              .clickEvent(
                  ClickEvent.runCommand("/altscore " + target.getIdentifier() + " true false"))
              .hoverEvent(
                  HoverEvent.showText(text("Click to view all signals", NamedTextColor.GRAY)))
              .build());
        }

        if (!summary.linkedAccounts().isEmpty()) {
          int accountLimit = 3;
          audience.sendMessage(formatInfoField(
              allAccounts ? "All Linked Accounts" : "Likely Linked Accounts", empty()));
          sendListItems(
              audience,
              summary.linkedAccounts().stream()
                  .limit(allAccounts ? Long.MAX_VALUE : accountLimit)
                  .map(account -> formatLinkedAccount(
                      account,
                      summary.signals().stream()
                          .filter(s -> s.linkedAccountId().equals(account.accountId()))
                          .collect(Collectors.toList())))
                  .collect(Collectors.toList()));
          if (!allAccounts && summary.linkedAccounts().size() > accountLimit) {
            audience.sendMessage(text()
                .append(text("     "))
                .append(text("[", NamedTextColor.GRAY))
                .append(text(
                    "View all " + summary.linkedAccounts().size() + " accounts",
                    NamedTextColor.YELLOW))
                .append(text("]", NamedTextColor.GRAY))
                .clickEvent(
                    ClickEvent.runCommand("/altscore " + target.getIdentifier() + " false true"))
                .hoverEvent(HoverEvent.showText(
                    text("Click to view all linked accounts", NamedTextColor.GRAY)))
                .build());
          }
        }
      });
    });
  }

  @Command("profile|user <target> [all] [analyze]")
  @CommandDescription("View account info for a player")
  @Permission(CommunityPermissions.LOOKUP_OTHERS)
  public void viewUserProfile(
      CommandAudience audience,
      @Argument("target") TargetPlayer target,
      @Argument("all") @Default("false") boolean viewAll,
      @Argument("analyze") @Default("false") boolean analyze) {
    users.findUserWithSession(target.getIdentifier(), false, (profile, session) -> {
      if (profile == null || session == null) {
        audience.sendWarning(MessageUtils.formatUnseen(target.getIdentifier()));
        return;
      }

      if (analyze && altRisk.isEnabled()) {
        altRisk
            .analyze(profile.getId())
            .thenAcceptAsync(
                ignored -> displayProfile(audience, target, profile, session, viewAll));
      } else {
        displayProfile(audience, target, profile, session, viewAll);
      }
    });
  }

  private void displayProfile(
      CommandAudience audience,
      TargetPlayer target,
      UserProfile profile,
      Session session,
      boolean viewAll) {
    Component header = text("Account Info", NamedTextColor.RED)
        .append(text(" - ", NamedTextColor.GRAY))
        .append(player(profile.getId(), NameStyle.FANCY));

    Component uuid =
        formatInfoField("UUID", text(profile.getId().toString(), NamedTextColor.YELLOW));
    Component firstLogin =
        formatInfoField("First Login", formatDateWithHover(profile.getFirstLogin()));
    Component lastLogin =
        formatInfoField("Last Login", formatDateWithHover(session.getLatestUpdateDate()));
    Component joinCount =
        formatInfoField("Join Count", text(profile.getJoinCount(), NamedTextColor.LIGHT_PURPLE));
    Component lastServer =
        formatInfoField("Last Server", text(session.getServerName(), NamedTextColor.AQUA));
    Component knownIPs = formatInfoField("Known IPs", empty());

    audience.sendMessage(TextFormatter.horizontalLineHeading(
        audience.getSender(), header, NamedTextColor.DARK_GRAY));

    audience.sendMessage(uuid);
    audience.sendMessage(firstLogin);
    audience.sendMessage(lastLogin);
    audience.sendMessage(joinCount);
    audience.sendMessage(lastServer);

    if (altRisk.isEnabled()) {
      audience.sendMessage(formatInfoField("Alt Risk", formatAltRiskField(target, profile)));
    }

    if (audience.getSender().hasPermission(CommunityPermissions.RESTRICTED)) {
      users.getLatestAddress(profile.getId()).thenAcceptAsync(latest -> {
        final String lastIpFieldName = "Latest IP";

        if (latest == null) {
          audience.sendMessage(formatInfoField(
              lastIpFieldName,
              text("Unavailable", NamedTextColor.RED)
                  .hoverEvent(HoverEvent.showText(text(
                      "No IP info found (user has not logged in recently)", NamedTextColor.RED)))));
        } else {
          audience.sendMessage(formatInfoField(
              lastIpFieldName,
              text()
                  .append(text(latest.getAddress(), NamedTextColor.AQUA))
                  .append(text(" ("))
                  .append(relativePastApproximate(latest.getDate()))
                  .append(text(")"))
                  .color(NamedTextColor.GRAY)
                  .build()));
        }
      });

      users.getKnownIPs(profile.getId()).thenAcceptAsync(ips -> {
        if (ips.size() > 1) {
          final int MAX_VIEWABLE = 6;
          List<String> viewableIps = Lists.newArrayList(ips);
          if (!viewAll) {
            viewableIps = viewableIps.subList(0, Math.min(ips.size(), MAX_VIEWABLE));
          }
          audience.sendMessage(knownIPs.append(text("(" + ips.size() + ")", NamedTextColor.GRAY)));
          sendListItems(
              audience,
              viewableIps.stream()
                  .map(ip -> text()
                      .append(text("     - ", NamedTextColor.YELLOW))
                      .append(text(ip, NamedTextColor.DARK_AQUA))
                      .build())
                  .collect(Collectors.toList()));
          if (ips.size() > MAX_VIEWABLE && !viewAll) {
            audience.sendMessage(text()
                .append(text(ips.size() - MAX_VIEWABLE, NamedTextColor.YELLOW, TextDecoration.BOLD))
                .append(text(" Additional IPs found! ", NamedTextColor.DARK_AQUA))
                .append(text("[", NamedTextColor.GRAY))
                .append(text("View All", NamedTextColor.BLUE))
                .append(text("]", NamedTextColor.GRAY))
                .clickEvent(ClickEvent.runCommand("/profile " + target.getIdentifier() + " true"))
                .hoverEvent(HoverEvent.showText(text("Click to view all ips", NamedTextColor.GRAY)))
                .build());
          }
        }
      });
    }
  }

  private String riskLevelDescription(AltRiskSummary summary) {
    if (!summary.requiresReview()) {
      return switch (summary.level()) {
        case HIGH ->
          "Strong signs of multiple likely alts, but no recent ban-evasion signal found.";
        case MEDIUM -> "Some signs of likely alts, but no recent ban-evasion signal found.";
        case LOW -> "Minimal signs of likely alts. No ban-evasion signal found.";
      };
    }
    return switch (summary.level()) {
      case HIGH -> "This looks like ban evasion.";
      case MEDIUM -> "This may be ban evasion.";
      case LOW -> "This is probably not ban evasion.";
    };
  }

  private Component formatAssessment(AltRiskSummary summary) {
    if (!summary.requiresReview()) {
      return switch (summary.level()) {
        case HIGH ->
          text(
              "Multiple alts detected, but not currently suspected of ban evasion.",
              NamedTextColor.YELLOW);
        case MEDIUM ->
          text(
              "Some alt activity detected, but not currently suspected of ban evasion.",
              NamedTextColor.GREEN);
        case LOW -> text("No indication of ban evasion.", NamedTextColor.GREEN);
      };
    }

    return switch (summary.level()) {
      case HIGH -> text("Likely ban evasion.", NamedTextColor.RED);
      case MEDIUM -> text("Possible ban evasion.", NamedTextColor.YELLOW);
      case LOW -> text("Probably not ban evasion.", NamedTextColor.GOLD);
    };
  }

  private Component formatAltRiskField(TargetPlayer target, UserProfile profile) {
    AltRiskSummary cached = altRisk.getCachedSummary(profile.getId());

    if (cached != null && cached.level() != AltRiskLevel.LOW) {
      return text()
          .append(text(cached.level().name(), cached.effectiveColor()))
          .append(text(" (", NamedTextColor.GRAY))
          .append(text(cached.score(), cached.effectiveColor()))
          .append(text(")", NamedTextColor.GRAY))
          .clickEvent(ClickEvent.runCommand("/altscore " + profile.getUsername()))
          .hoverEvent(
              HoverEvent.showText(text("Click to view full alt risk report", NamedTextColor.GRAY)))
          .build();
    }

    return text()
        .append(text("[", NamedTextColor.GRAY))
        .append(text("Analyze", NamedTextColor.GREEN))
        .append(text("]", NamedTextColor.GRAY))
        .clickEvent(ClickEvent.runCommand("/profile " + target.getIdentifier() + " false true"))
        .hoverEvent(
            HoverEvent.showText(text("Click to run alt risk analysis", NamedTextColor.GRAY)))
        .build();
  }

  private Component formatDateWithHover(Instant pastDate) {
    DateTimeFormatter timeFormat = DateTimeFormatter.ISO_INSTANT;
    return text()
        .append(
            TemporalComponent.relativePastApproximate(pastDate).color(NamedTextColor.DARK_GREEN))
        .hoverEvent(HoverEvent.showText(text(timeFormat.format(pastDate), NamedTextColor.AQUA)))
        .build();
  }

  private void sendListItems(CommandAudience audience, Collection<Component> components) {
    components.forEach(audience::sendMessage);
  }

  private Component formatInfoField(String field, Component value) {
    return text()
        .append(BroadcastUtils.BROADCAST_DIV)
        .append(text(field, NamedTextColor.GOLD, TextDecoration.BOLD))
        .append(text(": ", NamedTextColor.WHITE))
        .append(value)
        .build();
  }

  private Component formatSignal(AltRiskSignal signal) {
    TextComponent.Builder builder = text()
        .append(text("     +" + signal.weight(), NamedTextColor.GOLD))
        .append(text(" " + signal.message(), NamedTextColor.GRAY));

    if (signal.evidenceTime() != null) {
      builder.hoverEvent(HoverEvent.showText(text("Evidence: ", NamedTextColor.GRAY)
          .append(relativePastApproximate(signal.evidenceTime()).color(NamedTextColor.YELLOW))));
    }

    return builder.build();
  }

  private Component formatLinkedAccount(
      AltRiskLinkedAccount linkedAccount, List<AltRiskSignal> signals) {
    Component name =
        users.renderUsername(linkedAccount.accountId(), NameStyle.FANCY).join();

    TextComponent.Builder scoreBreakdown =
        text().append(text("Score Breakdown", NamedTextColor.GOLD, TextDecoration.BOLD));
    for (AltRiskSignal signal : signals) {
      scoreBreakdown
          .append(newline())
          .append(text("  +" + signal.weight() + " ", NamedTextColor.GOLD))
          .append(text(signal.message(), NamedTextColor.GRAY));
    }

    Component score = text()
        .append(text("(", NamedTextColor.GRAY))
        .append(text(linkedAccount.scoreContribution(), NamedTextColor.GOLD))
        .append(text(")", NamedTextColor.GRAY))
        .hoverEvent(HoverEvent.showText(scoreBreakdown.build()))
        .build();

    TextComponent.Builder details = text()
        .append(text("     - ", NamedTextColor.YELLOW))
        .append(name.clickEvent(ClickEvent.runCommand("/l " + linkedAccount.accountId()))
            .hoverEvent(HoverEvent.showText(
                text("Click to view punishment history of ", NamedTextColor.GRAY)
                    .append(name))))
        .append(text(" "))
        .append(score);

    if (linkedAccount.currentSharedIp()) {
      details.append(text(" shared latest IP", NamedTextColor.GRAY));
    } else if (linkedAccount.sharedIpsCount() > 0) {
      details
          .append(text(" shared IPs: ", NamedTextColor.GRAY))
          .append(text(linkedAccount.sharedIpsCount(), NamedTextColor.AQUA));
    }

    if (linkedAccount.activeBan()) {
      details.append(text(" active ban", NamedTextColor.RED));
    } else if (linkedAccount.joinedAfterPunishment()) {
      details.append(text(" post-ban join", NamedTextColor.GOLD));
    }

    return details.build();
  }

  private void showOnlineAlts(CommandAudience audience, int page) {
    Set<Component> altAccounts = new HashSet<>();
    Set<UUID> accountedFor = new HashSet<>();

    for (Player player : Bukkit.getOnlinePlayers()) {
      Set<UUID> alts = getOnlineAltAccounts(player);

      if (!alts.isEmpty() && !accountedFor.contains(player.getUniqueId())) {
        altAccounts.add(formatAltAccountList(player, alts));
        accountedFor.add(player.getUniqueId());
        accountedFor.addAll(alts);
      }
    }

    sendAltList(audience, page, altAccounts, false);
  }

  private void showBannedAlts(CommandAudience audience, int page) {
    CompletableFuture.runAsync(() -> {
      Set<Component> altAccounts = new HashSet<>();
      Set<UUID> accountedFor = new HashSet<>();

      for (Player player : Bukkit.getOnlinePlayers()) {
        Set<UUID> alts = users.getAlternateAccounts(player.getUniqueId()).join();
        Map<UUID, Punishment> punishmentMap = new HashMap<>();
        for (UUID alt : alts) {
          Optional<Punishment> punishment =
              moderation.getActiveBan(alt.toString()).join();
          punishment.ifPresent(value -> punishmentMap.put(alt, value));
        }

        if (!punishmentMap.isEmpty() && !accountedFor.contains(player.getUniqueId())) {
          altAccounts.add(formatAltAccountList(player, punishmentMap));
          accountedFor.add(player.getUniqueId());
          accountedFor.addAll(punishmentMap.keySet());
        }
      }

      sendAltList(audience, page, altAccounts, true);
    });
  }

  private void sendAltList(
      CommandAudience audience, int page, Set<Component> altAccounts, boolean banned) {
    int perPage = Math.max(15, altAccounts.size());
    int pages = (altAccounts.size() + perPage - 1) / perPage;

    Component pageHeader = translatable(
        "command.pageHeader",
        NamedTextColor.GRAY,
        text(Integer.toString(page), NamedTextColor.DARK_AQUA),
        text(Integer.toString(pages), NamedTextColor.DARK_AQUA));

    Component headerText = translatable(
        banned ? "Banned Alt-Accounts" : "moderation.alts.header", NamedTextColor.DARK_AQUA);

    Component header = text()
        .append(headerText)
        .append(text(" (", NamedTextColor.GRAY))
        .append(text(Integer.toString(altAccounts.size()), NamedTextColor.DARK_AQUA))
        .append(text(")", NamedTextColor.GRAY))
        .append(text(" » ", NamedTextColor.GOLD))
        .append(pageHeader)
        .build();

    Component formattedHeader =
        TextFormatter.horizontalLineHeading(audience.getSender(), header, NamedTextColor.BLUE);

    new PaginatedComponentResults<Component>(formattedHeader, perPage) {
      @Override
      public Component format(Component data, int index) {
        return data;
      }

      @Override
      public Component formatEmpty() {
        // TODO: Translate
        return text(
            "No" + (banned ? " banned" : "") + " alternate accounts found", NamedTextColor.RED);
      }
    }.display(audience.getAudience(), altAccounts, page);
  }

  private Component formatAltAccountList(Player target, Set<UUID> alts) {
    Component names = Component.join(
        separator(text(", ", NamedTextColor.GRAY)),
        alts.stream()
            .map(pl -> users.renderUsername(pl, NameStyle.FANCY).join())
            .collect(Collectors.toSet()));
    Component size = text(Integer.toString(alts.size()), NamedTextColor.YELLOW);

    return text("[", NamedTextColor.GOLD)
        .append(player(target, NameStyle.FANCY))
        .append(text("] ", NamedTextColor.GOLD))
        .append(text("(", NamedTextColor.GRAY))
        .append(size)
        .append(text("): ", NamedTextColor.GRAY))
        .append(names);
  }

  private Component formatAltAccountList(Player target, Map<UUID, Punishment> alts) {
    Component names = Component.join(
        separator(text(", ", NamedTextColor.GRAY)),
        alts.entrySet().stream()
            .map(pl -> {
              Punishment punishment = pl.getValue();
              List<Component> components = new ArrayList<>();
              components.add(TemporalComponent.relativePastApproximate(punishment.getTimeIssued())
                  .color(NamedTextColor.YELLOW));
              components.add(punishment.formatTimeComponent());
              components.add(text(punishment.getReason()).color(NamedTextColor.RED));

              return users
                  .renderUsername(pl.getKey(), NameStyle.FANCY)
                  .join()
                  .hoverEvent(HoverEvent.showText(
                      Component.join(separator(BroadcastUtils.BROADCAST_DIV), components)));
            })
            .collect(Collectors.toSet()));
    Component size = text(Integer.toString(alts.size()), NamedTextColor.YELLOW);

    return text("[", NamedTextColor.GOLD)
        .append(player(target, NameStyle.FANCY))
        .append(text("] ", NamedTextColor.GOLD))
        .append(text("(", NamedTextColor.GRAY))
        .append(size)
        .append(text("): ", NamedTextColor.GRAY))
        .append(names);
  }

  private Set<UUID> getOnlineAltAccounts(Player target) {
    Set<UUID> sameIPs = new HashSet<>();
    String address = target.getAddress().getAddress().getHostAddress();

    for (Player other : Bukkit.getOnlinePlayers()) {
      if (other.getAddress().getAddress().getHostAddress().equals(address)
          && !other.equals(target)) {
        sameIPs.add(other.getUniqueId());
      }
    }

    return sameIPs;
  }
}
